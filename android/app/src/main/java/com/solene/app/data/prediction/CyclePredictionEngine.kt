package com.solene.app.data.prediction

import android.content.Context
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.fertility.FertilityRules
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class PredictionSource {
    /** Confirmed by a symptothermal shift in the current cycle. */
    MEASURED,
    /** A positive LH test in the current cycle, with no temperature shift yet. */
    LH_TEST,
    /** On-device XGBoost model, used while the user has one or two completed cycles. */
    MODEL,
    /** The user's own average or prior cycle lengths or measured ovulation days. */
    USER_AVERAGE,
    /** A typical ovulation day or luteal length the user entered. */
    USER_ENTERED,
    /** Typical 14-day luteal phase counted back from the next period. */
    LUTEAL_ESTIMATE,
}

/** Which cycle-length source to trust. AUTO is the model for 1-2 cycles, then the personal median. */
enum class PredictionPolicy { AUTO, PREFER_MODEL, PREFER_MEAN }

data class CyclePrediction(
    val predictedCycleLength: Int,
    val predictedOvulationDay: Int,
    val predictedNextPeriod: LocalDate,
    val lengthSource: PredictionSource,
    val ovulationSource: PredictionSource,
    /** True when a measured late ovulation this cycle pushed [predictedNextPeriod] past the usual length. */
    val movedByOvulation: Boolean = false,
) {
    val usedOnDeviceModel: Boolean
        get() = lengthSource == PredictionSource.MODEL
}

/** Read-only view of how the current prediction was made, for Developer options. */
data class PredictionInternals(
    val policy: PredictionPolicy,
    val completedCycles: Int,
    val prediction: CyclePrediction,
    /** What the model says for this cycle, or null when it did not load or there is no completed cycle. */
    val modelLength: Double?,
    val recentMedian: Int?,
    /** Every buildFeatures input; null means missing and takes each tree's learned missing branch. */
    val features: Map<String, Double?>,
    /** Out-of-fold scores from cycle_length_meta.json. */
    val heldOut: ModelMetrics?,
    val backtest: PredictionBacktest?,
) {
    val lengthReason: String
        get() = when {
            prediction.lengthSource == PredictionSource.MODEL && policy == PredictionPolicy.PREFER_MODEL ->
                "Backtest picked the model: it was closer on your own cycles"
            prediction.lengthSource == PredictionSource.MODEL ->
                "Auto: the model covers 1 or 2 completed cycles, you have $completedCycles"
            completedCycles == 0 -> "No completed cycle yet, so your stated average is used"
            (recentMedian ?: 0) > CyclePredictionEngine.MODEL_MAX_CYCLE_LENGTH ->
                "Your cycles are longer than the ${CyclePredictionEngine.MODEL_MAX_CYCLE_LENGTH} days the model knows, so your recent median is used"
            policy == PredictionPolicy.PREFER_MEAN ->
                "Backtest picked your recent median: it was closer on your own cycles"
            policy == PredictionPolicy.AUTO && completedCycles >= CyclePredictionEngine.MIN_CYCLES_FOR_PERSONAL_MEAN ->
                "Auto: recent median from ${CyclePredictionEngine.MIN_CYCLES_FOR_PERSONAL_MEAN} completed cycles, you have $completedCycles"
            else -> "The model did not load, so your recent median is used"
        }
}

/**
 * On-device personalized cycle prediction backbone.
 *
 * Person-grouped cross-validation (export_ondevice_models.py) shows the
 * cycle-length model beats recentMedian while the user has one or two
 * completed cycles; from MIN_CYCLES_FOR_PERSONAL_MEAN on, recentMedian wins.
 * With no completed cycle the stated average is used. The model only knows cycles up
 * to MODEL_MAX_CYCLE_LENGTH days, so longer ones always go by the user's own lengths.
 */
@Singleton
class CyclePredictionEngine internal constructor(
    loadCycleLengthModel: () -> XgbOnDeviceModel?,
) {
    @Inject constructor(@ApplicationContext context: Context) : this(
        { loadModel(context, "models/cycle_length.json", "models/cycle_length_meta.json") },
    )

    private val cycleLengthModel: XgbOnDeviceModel? by lazy(loadCycleLengthModel)

    /**
     * @param history completed cycle lengths, oldest first: the ones entered at
     *   setup followed by the ones logged since.
     * @param periodStarts first day of every known period, oldest first.
     * @param gaps the ones that don't open a real cycle, see [CycleHistory.gapStarts]. No
     *   prediction when [cycleStart] is one of them.
     */
    fun predict(
        profile: UserProfile,
        loggedDays: List<CycleDay>,
        cycleStart: LocalDate? = profile.lastPeriodDate,
        today: LocalDate,
        history: List<Int> = profile.priorCycleLengths,
        periodStarts: List<LocalDate> = listOfNotNull(cycleStart),
        gaps: Set<LocalDate> = emptySet(),
    ): CyclePrediction? {
        val start = cycleStart?.takeIf { it !in gaps } ?: return null
        val baseLength = recentMedian(history)
            ?: profile.averageCycleLength.takeIf { it > 0 }
            ?: return null
        val features = buildFeatures(profile, loggedDays, start, history, periodStarts)

        val modelLength = cycleLengthModel
            ?.takeIf { usesModel(history, profile.predictionPolicy) }
            ?.predict(features)
            ?.takeIf { it.isFinite() }
            ?.roundToInt()
            ?.coerceIn(MIN_CYCLE_LENGTH, MODEL_MAX_CYCLE_LENGTH)
        val usualLength = modelLength ?: baseLength.coerceIn(MIN_CYCLE_LENGTH, CycleHistory.MAX_CYCLE_LENGTH)
        val lengthSource = if (modelLength != null) PredictionSource.MODEL else PredictionSource.USER_AVERAGE

        val allStarts = (periodStarts + start).distinct().sorted()
        val temperature = FertilitySigns.fromSetting(profile.nfpMethod).secondary?.let { secondary ->
            FertilityRules.measuredOvulationDays(loggedDays, allStarts, secondary, gaps)
        }.orEmpty()
        val lh = FertilityRules.lhOvulationDays(loggedDays, allStarts, gaps)
        // A temperature shift confirms ovulation after the fact, so it wins over LH in the same cycle.
        val measured = lh + temperature
        val currentMeasured = temperature[start]?.let { it to PredictionSource.MEASURED }
            ?: lh[start]?.let { it to PredictionSource.LH_TEST }
        // The period comes about two weeks after ovulation, so a late one that was measured moves it back.
        // The ovulation day itself is part of the count, hence the - 1.
        val cycleLength = currentMeasured?.let { (day, _) -> maxOf(usualLength, day - 1 + TYPICAL_LUTEAL_LENGTH) } ?: usualLength
        val pastMeasuredOvulations = allStarts.filter { it.isBefore(start) }.mapNotNull { measured[it] }

        val (ovulationDay, ovulationSource) = estimateOvulation(
            profile = profile,
            history = history,
            cycleLength = cycleLength,
            currentMeasured = currentMeasured,
            pastMeasuredOvulations = pastMeasuredOvulations,
        )

        return CyclePrediction(
            predictedCycleLength = cycleLength,
            predictedOvulationDay = ovulationDay,
            predictedNextPeriod = start.plusDays(cycleLength.toLong()),
            lengthSource = lengthSource,
            ovulationSource = ovulationSource,
            movedByOvulation = cycleLength > usualLength,
        )
    }

    /** Same inputs as [predict]; recomputes nothing new, only exposes the pieces. */
    fun internals(
        profile: UserProfile,
        loggedDays: List<CycleDay>,
        cycleStart: LocalDate,
        today: LocalDate,
        history: List<Int>,
        periodStarts: List<LocalDate>,
        backtest: PredictionBacktest? = null,
        gaps: Set<LocalDate> = emptySet(),
    ): PredictionInternals? {
        val prediction = predict(profile, loggedDays, cycleStart, today, history, periodStarts, gaps) ?: return null
        val features = buildFeatures(profile, loggedDays, cycleStart, history, periodStarts)
        return PredictionInternals(
            policy = profile.predictionPolicy,
            completedCycles = history.size,
            prediction = prediction,
            modelLength = cycleLengthModel?.takeIf { history.isNotEmpty() }?.predict(features)?.takeIf { it.isFinite() },
            recentMedian = recentMedian(history),
            features = features,
            heldOut = cycleLengthModel?.metrics,
            backtest = backtest,
        )
    }

    private fun estimateOvulation(
        profile: UserProfile,
        history: List<Int>,
        cycleLength: Int,
        currentMeasured: Pair<Int, PredictionSource>?,
        pastMeasuredOvulations: List<Int>,
    ): Pair<Int, PredictionSource> {
        currentMeasured?.let { return it }

        val latest = (cycleLength - 1).coerceAtLeast(MIN_OVULATION_DAY)

        // Robust recent median of measured ovulation days beats every model and static onboarding guess.
        recentMedian(pastMeasuredOvulations)?.let {
            return it.coerceIn(MIN_OVULATION_DAY, latest) to
                PredictionSource.USER_AVERAGE
        }

        // Drop onboarding guesses once enough completed cycles exist to supersede them.
        if (history.size < MIN_CYCLES_FOR_PERSONAL_MEAN) {
            profile.typicalOvulationDay?.let {
                return it.coerceIn(MIN_OVULATION_DAY, latest) to PredictionSource.USER_ENTERED
            }
            profile.typicalLutealLength?.let {
                return (cycleLength - it).coerceIn(MIN_OVULATION_DAY, latest) to
                    PredictionSource.USER_ENTERED
            }
        }

        // Out-of-fold CV shows cycleLength - TYPICAL_LUTEAL_LENGTH beats the ovulation model at 1 and 2 cycles.
        return (cycleLength - TYPICAL_LUTEAL_LENGTH).coerceIn(MIN_OVULATION_DAY, latest) to
            PredictionSource.LUTEAL_ESTIMATE
    }

    private fun usesModel(history: List<Int>, policy: PredictionPolicy) = when {
        (recentMedian(history) ?: 0) > MODEL_MAX_CYCLE_LENGTH -> false
        policy == PredictionPolicy.AUTO -> history.size in 1 until MIN_CYCLES_FOR_PERSONAL_MEAN
        policy == PredictionPolicy.PREFER_MODEL -> history.isNotEmpty()
        else -> false
    }

    fun buildFeatures(
        profile: UserProfile,
        loggedDays: List<CycleDay>,
        cycleStart: LocalDate,
        history: List<Int> = profile.priorCycleLengths,
        periodStarts: List<LocalDate> = listOf(cycleStart),
    ): Map<String, Double?> {
        // Completed periods only: the opening period of cycleStart is still ongoing on day 1.
        val priorPeriods = periodStarts
            .filter { it.isBefore(cycleStart) }
            .map { CycleHistory.mensesRun(loggedDays, it) }
            .filter { it.isNotEmpty() }
        val lastPeriod = priorPeriods.lastOrNull()

        val lengthOfMenses = lastPeriod?.size?.toDouble()
            ?: profile.averagePeriodLength.takeIf { it > 0 }?.toDouble()
        val totalMensesScore = lastPeriod?.let(::totalScore)
        val meanMensesLength = priorPeriods.map { it.size }.takeIf { it.isNotEmpty() }?.average()
            ?: lengthOfMenses
        // The dataset's MeanBleedingIntensity is the mean of per-cycle total scores.
        val meanBleedingIntensity = priorPeriods.mapNotNull(::totalScore)
            .takeIf { it.isNotEmpty() }
            ?.average()

        val statedLength = profile.averageCycleLength.takeIf { it > 0 }?.toDouble()
        val lastLength = history.lastOrNull()?.toDouble() ?: statedLength
        val meanLength = history.takeIf { it.isNotEmpty() }?.average() ?: statedLength

        return mapOf(
            "LengthofCycle" to lastLength,
            "MeanCycleLength" to meanLength,
            "LengthofMenses" to lengthOfMenses,
            "MeanMensesLength" to meanMensesLength,
            "TotalMensesScore" to totalMensesScore,
            "MeanBleedingIntensity" to meanBleedingIntensity,
        )
    }

    companion object {
        const val MIN_CYCLES_FOR_PERSONAL_MEAN = 3
        const val TYPICAL_LUTEAL_LENGTH = 14
        const val MIN_CYCLE_LENGTH = 18
        const val MODEL_MAX_CYCLE_LENGTH = 60
        const val MIN_OVULATION_DAY = 8

        private fun loadModel(context: Context, modelAsset: String, metaAsset: String): XgbOnDeviceModel? {
            return try {
                val modelJson = context.assets.open(modelAsset).bufferedReader().use { it.readText() }
                val metaJson = context.assets.open(metaAsset).bufferedReader().use { it.readText() }
                XgbOnDeviceModel.fromJson(modelJson, metaJson)
            } catch (_: Exception) {
                null
            }
        }

        fun sampleStandardDeviation(values: List<Int>): Double {
            if (values.size < 2) return 0.0
            val mean = values.average()
            val sumOfSquares = values.sumOf { (it - mean) * (it - mean) }
            return sqrt(sumOfSquares / (values.size - 1))
        }
    }
}

private const val RECENT_HISTORY_WINDOW = 6
private const val OUTLIER_MEDIAN_MULTIPLIER = 1.5

private fun recentMedian(values: List<Int>): Int? {
    if (values.isEmpty()) return null
    val recent = values.takeLast(RECENT_HISTORY_WINDOW)
    val cutoff = median(recent) * OUTLIER_MEDIAN_MULTIPLIER
    val filtered = recent.filter { it <= cutoff }.ifEmpty { recent }
    return median(filtered).roundToInt()
}

private fun median(values: List<Int>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) {
        sorted[mid].toDouble()
    } else {
        (sorted[mid - 1].toLong() + sorted[mid].toLong()) / 2.0
    }
}

private fun totalScore(period: List<CycleDay>): Double? =
    period.mapNotNull { it.bleeding.toMensesScore() }.takeIf { it.isNotEmpty() }?.sum()

/** drip's four bleeding levels on the dataset's 1 (light) to 3 (heavy) scale. */
private fun BleedingIntensity?.toMensesScore(): Double? = when (this) {
    BleedingIntensity.SPOTTING -> 1.0
    BleedingIntensity.LIGHT -> 1.0
    BleedingIntensity.MEDIUM -> 2.0
    BleedingIntensity.HEAVY -> 3.0
    null -> null
}
