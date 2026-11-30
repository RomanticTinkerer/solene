package com.solene.app.smoke

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.CyclePrediction
import com.solene.app.data.prediction.CyclePredictionEngine
import com.solene.app.data.prediction.PredictionSource
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

class RealDataReplayTest {

    private data class CsvCycle(
        val clientId: String,
        val cycleNumber: Int,
        val lengthOfCycle: Int,
        val estimatedDayOfOvulation: Int?,
        val lengthOfMenses: Int?,
        val mensesScores: List<Int?>,
        val age: Int?,
        val heightInches: Double?,
        val weightLbs: Double?,
        val reproductiveCategory: Int,
        val pregnancies: Int?,
        val livingChildren: Int?,
        val breastfeeding: Boolean,
        val tracksPeakDays: Boolean,
    )

    private data class ReplayRow(
        val clientId: String,
        val cycleIndex: Int,
        val evalDay: Int,
        val priorCount: Int,
        val priorMeanInt: Int?,
        val priorLast: Int?,
        val priorMedian: Int?,
        val priorOvMeanInt: Int?,
        val actualLength: Int,
        val actualOvulation: Int?,
        val predictedLength: Int,
        val predictedOvulation: Int,
        val lengthSource: PredictionSource,
        val ovulationSource: PredictionSource,
        val rawModelLength: Double?,
        val rawModelOvulation: Double?,
        val personSd: Double,
        val recentShift: Double?,
    )

    private val engine = TestModels.engine()
    private val cycleLengthModel = TestModels.load("cycle_length")
    private val ovulationModel = TestModels.load("ovulation_day")
    private val cycleLengthDefaults by lazy { loadFeatureDefaults("cycle_length_meta.json") }
    private val ovulationDefaults by lazy { loadFeatureDefaults("ovulation_day_meta.json") }

    @Test
    fun realRepositoryMatchesBuildSnapshotReplay() = runBlocking {
        val clients = loadClients()
        val clientId = "nfp8122"
        val personCycles = clients.getValue(clientId)
        val anchor = LocalDate.now()
        val tmpDir = Files.createTempDirectory("solene_smoke_repo").toFile()

        try {
            for (k in listOf(0, 1, 2, 3)) {
                val targetStartOffset = personCycles.take(k).sumOf { it.lengthOfCycle }
                val cycle0Start = anchor.minusDays(targetStartOffset.toLong())
                val allDays = buildLoggedDays(personCycles, cycle0Start)
                val visibleDays = allDays.filter { !it.date.isAfter(anchor) }
                val profile = newUserProfile(cycle0Start)

                val direct = predictLikeBuildSnapshot(engine, profile, visibleDays, anchor)
                assertNotNull("Expected prediction at k=$k", direct)

                val dataStore = PreferenceDataStoreFactory.create(
                    produceFile = { File(tmpDir, "repo_k$k.preferences_pb") },
                )
                val prefs = UserPreferencesRepository(dataStore)
                prefs.saveLoggedCycleDays(visibleDays)
                prefs.completeOnboarding(
                    lastPeriodDate = cycle0Start,
                    avgCycleLength = profile.averageCycleLength,
                    avgPeriodLength = profile.averagePeriodLength,
                )

                val repo = UserCycleRepository(prefs, engine)
                repo.updates.first()
                val status = repo.getFertilityStatus()

                assertEquals("k=$k length", direct!!.predictedCycleLength, repo.getCurrentCycleLength())
                assertEquals("k=$k nextPeriod", direct.predictedNextPeriod, status.predictedNextPeriod)
                assertEquals("k=$k usedModel", direct.usedOnDeviceModel, status.usedOnDeviceModel)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun replayRealDatasetAndReportMetrics() {
        val (clients, rawRowCount, duplicateRowCount, blankMensesCount) = loadDatasetStats()
        val resultsByEvalDay = linkedMapOf<Int, List<ReplayRow>>()
        val crashes = mutableListOf<String>()
        val nullPredictions = mutableListOf<String>()

        for (evalDay in listOf(1, 10)) {
            val rows = mutableListOf<ReplayRow>()
            for ((clientId, cycles) in clients) {
                val start0 = LocalDate.of(2024, 1, 1)
                val cycleStarts = buildCycleStarts(cycles, start0)
                val allLoggedDays = buildLoggedDays(cycles, start0)
                val profile = newUserProfile(start0)
                val personSd = CyclePredictionEngine.sampleStandardDeviation(cycles.map { it.lengthOfCycle })

                val priorLengths = mutableListOf<Int>()
                val priorOvulations = mutableListOf<Int>()

                for (k in cycles.indices) {
                    val cycle = cycles[k]
                    val start = cycleStarts[k]
                    val today = start.plusDays((evalDay - 1).toLong())
                    val visibleDays = allLoggedDays.filter { !it.date.isAfter(today) }

                    val prediction = try {
                        predictLikeBuildSnapshot(engine, profile, visibleDays, today)
                    } catch (e: Exception) {
                        crashes += "$clientId cycle ${cycle.cycleNumber} day $evalDay: ${e.message}"
                        null
                    }

                    if (prediction == null) {
                        nullPredictions += "$clientId cycle ${cycle.cycleNumber} day $evalDay"
                    } else {
                        assertFalseNaN(prediction)
                        assertTrue(
                            "Cycle length out of clamps for $clientId cycle ${cycle.cycleNumber}: ${prediction.predictedCycleLength}",
                            prediction.predictedCycleLength in CyclePredictionEngine.MIN_CYCLE_LENGTH..CyclePredictionEngine.MAX_CYCLE_LENGTH,
                        )
                        assertTrue(
                            "Ovulation day out of clamps for $clientId cycle ${cycle.cycleNumber}: ${prediction.predictedOvulationDay}",
                            prediction.predictedOvulationDay in CyclePredictionEngine.MIN_OVULATION_DAY until prediction.predictedCycleLength,
                        )

                        val starts = CycleHistory.periodStarts(visibleDays, profile.lastPeriodDate, today)
                        val completed = CycleHistory.completedCycles(starts, profile.priorCycleLengths, profile.lastPeriodDate)
                        val history = completed.map { it.length }
                        val features = engine.buildFeatures(profile, visibleDays, start, today, history, starts)

                        val rawCl = if (history.size in 1 until CyclePredictionEngine.MIN_CYCLES_FOR_PERSONAL_MEAN) {
                            cycleLengthModel.rawMargin(applyDefaults(features, cycleLengthDefaults))
                        } else null
                        val rawOv = if (history.size in 1 until CyclePredictionEngine.MIN_CYCLES_FOR_PERSONAL_MEAN) {
                            ovulationModel.rawMargin(applyDefaults(features, ovulationDefaults))
                        } else null

                        val recentShift = if (priorLengths.size >= 5) {
                            priorLengths.takeLast(3).average() - priorLengths.average()
                        } else null

                        rows += ReplayRow(
                            clientId = clientId,
                            cycleIndex = k,
                            evalDay = evalDay,
                            priorCount = history.size,
                            priorMeanInt = priorLengths.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                            priorLast = priorLengths.lastOrNull(),
                            priorMedian = priorLengths.takeIf { it.isNotEmpty() }?.let { medianInt(it) },
                            priorOvMeanInt = priorOvulations.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                            actualLength = cycle.lengthOfCycle,
                            actualOvulation = cycle.estimatedDayOfOvulation,
                            predictedLength = prediction.predictedCycleLength,
                            predictedOvulation = prediction.predictedOvulationDay,
                            lengthSource = prediction.lengthSource,
                            ovulationSource = prediction.ovulationSource,
                            rawModelLength = rawCl,
                            rawModelOvulation = rawOv,
                            personSd = personSd,
                            recentShift = recentShift,
                        )
                    }

                    priorLengths += cycle.lengthOfCycle
                    cycle.estimatedDayOfOvulation?.let { priorOvulations += it }
                }
            }
            resultsByEvalDay[evalDay] = rows
        }

        // Diagnostic check: Day 10 with native XGBoost nulls vs featureDefaults, and with CSV demographics
        val nativeVsDefaultsDiag = runDiagnosticVariants(clients)

        assertTrue("Unexpected crashes during replay: $crashes", crashes.isEmpty())
        assertTrue("Unexpected null predictions during replay: $nullPredictions", nullPredictions.isEmpty())

        val report = buildMarkdownReport(
            clients = clients,
            rawRowCount = rawRowCount,
            duplicateRowCount = duplicateRowCount,
            blankMensesCount = blankMensesCount,
            resultsByEvalDay = resultsByEvalDay,
            nativeVsDefaultsDiag = nativeVsDefaultsDiag,
        )

        println(report)
        val outFile = if (File("src/main/assets/models").exists()) {
            File("build/smoke/real-data-replay.md")
        } else {
            File("android/app/build/smoke/real-data-replay.md")
        }
        outFile.parentFile?.mkdirs()
        outFile.writeText(report)
    }

    /**
     * Mirrors UserCycleRepository.buildSnapshot (UserCycleRepository.kt:73-91).
     * ponytail: Full 3,298-point replay calls CycleHistory + CyclePredictionEngine directly because
     * UserCycleRepository hardcodes LocalDate.now() (line 74) and hides predictedOvulationDay and
     * PredictionSource inside private Snapshot (lines 48-56); parity is verified in
     * realRepositoryMatchesBuildSnapshotReplay above.
     */
    private fun predictLikeBuildSnapshot(
        engine: CyclePredictionEngine,
        profile: UserProfile,
        loggedDays: List<CycleDay>,
        today: LocalDate,
    ): CyclePrediction? {
        val starts = CycleHistory.periodStarts(loggedDays, profile.lastPeriodDate, today)
        val cycles = CycleHistory.completedCycles(starts, profile.priorCycleLengths, profile.lastPeriodDate)
        return engine.predict(
            profile = profile,
            loggedDays = loggedDays,
            cycleStart = starts.lastOrNull(),
            today = today,
            history = cycles.map { it.length },
            periodStarts = starts,
        )
    }

    private fun newUserProfile(lastPeriodDate: LocalDate) = UserProfile(
        onboardingCompleted = true,
        lastPeriodDate = lastPeriodDate,
        averageCycleLength = 28,
    )

    private fun buildCycleStarts(cycles: List<CsvCycle>, start0: LocalDate): List<LocalDate> {
        val starts = ArrayList<LocalDate>(cycles.size)
        var cursor = start0
        for (c in cycles) {
            starts += cursor
            cursor = cursor.plusDays(c.lengthOfCycle.toLong())
        }
        return starts
    }

    private fun buildLoggedDays(cycles: List<CsvCycle>, start0: LocalDate): List<CycleDay> {
        val days = ArrayList<CycleDay>(cycles.size * 5)
        var cursor = start0
        for (c in cycles) {
            val mensesDays = c.lengthOfMenses
                ?: c.mensesScores.indexOfLast { it != null }.let { if (it >= 0) it + 1 else 1 }
            for (offset in 0 until mensesDays) {
                val intensity = when (c.mensesScores.getOrNull(offset)) {
                    1 -> BleedingIntensity.LIGHT
                    2 -> BleedingIntensity.MEDIUM
                    3 -> BleedingIntensity.HEAVY
                    else -> BleedingIntensity.MEDIUM
                }
                days += CycleDay(date = cursor.plusDays(offset.toLong()), bleeding = intensity)
            }
            cursor = cursor.plusDays(c.lengthOfCycle.toLong())
        }
        return days
    }

    private data class DatasetBundle(
        val clients: Map<String, List<CsvCycle>>,
        val rawRowCount: Int,
        val duplicateRowCount: Int,
        val blankMensesCount: Int,
    )

    private fun loadClients(): Map<String, List<CsvCycle>> = loadDatasetStats().clients

    private fun loadDatasetStats(): DatasetBundle {
        val file = listOf(
            File("../../Training Data (headstart)/FedCycleData071012.csv"),
            File("Training Data (headstart)/FedCycleData071012.csv"),
        ).firstOrNull { it.exists() } ?: error("FedCycleData071012.csv not found")

        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        val headers = parseCsvLine(lines.first().removePrefix("\uFEFF")).mapIndexed { idx, name -> name to idx }.toMap()

        fun cell(cols: List<String>, name: String): String? =
            headers[name]?.let { cols.getOrNull(it)?.trim()?.ifEmpty { null } }

        fun intCell(cols: List<String>, name: String): Int? =
            cell(cols, name)?.toDoubleOrNull()?.roundToInt()

        fun doubleCell(cols: List<String>, name: String): Double? =
            cell(cols, name)?.toDoubleOrNull()

        val scoreCols = listOf(
            "MensesScoreDayOne", "MensesScoreDayTwo", "MensesScoreDayThree", "MensesScoreDayFour",
            "MensesScoreDayFive", "MensesScoreDaySix", "MensesScoreDaySeven", "MensesScoreDayEight",
            "MensesScoreDayNine", "MensesScoreDayTen", "MensesScoreDay11", "MensesScoreDay12",
            "MensesScoreDay13", "MensesScoreDay14", "MensesScoreDay15",
        )

        val seen = HashSet<Pair<String, Int>>()
        val grouped = LinkedHashMap<String, MutableList<CsvCycle>>()
        var rawCount = 0
        var dupCount = 0
        var blankMenses = 0

        for (line in lines.drop(1)) {
            rawCount++
            val cols = parseCsvLine(line)
            val clientId = cell(cols, "ClientID") ?: continue
            val cycleNumber = intCell(cols, "CycleNumber") ?: continue
            if (!seen.add(clientId to cycleNumber)) {
                dupCount++
                continue
            }
            val lengthOfCycle = intCell(cols, "LengthofCycle") ?: continue
            val lengthOfMenses = intCell(cols, "LengthofMenses")
            if (lengthOfMenses == null) blankMenses++

            val scores = scoreCols.map { intCell(cols, it) }
            grouped.getOrPut(clientId) { mutableListOf() } += CsvCycle(
                clientId = clientId,
                cycleNumber = cycleNumber,
                lengthOfCycle = lengthOfCycle,
                estimatedDayOfOvulation = intCell(cols, "EstimatedDayofOvulation"),
                lengthOfMenses = lengthOfMenses,
                mensesScores = scores,
                age = intCell(cols, "Age"),
                heightInches = doubleCell(cols, "Height"),
                weightLbs = doubleCell(cols, "Weight"),
                reproductiveCategory = intCell(cols, "ReproductiveCategory") ?: 0,
                pregnancies = intCell(cols, "Numberpreg"),
                livingChildren = intCell(cols, "Livingkids"),
                breastfeeding = (doubleCell(cols, "Breastfeeding") ?: 0.0) > 0.0,
                tracksPeakDays = (intCell(cols, "CycleWithPeakorNot") ?: 1) == 1,
            )
        }

        for (list in grouped.values) {
            list.sortBy { it.cycleNumber }
        }
        return DatasetBundle(grouped, rawCount, dupCount, blankMenses)
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = ArrayList<String>(80)
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out += sb.toString()
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private fun loadFeatureDefaults(metaFileName: String): Map<String, Double?> {
        val metaFile = listOf(
            File("src/main/assets/models/$metaFileName"),
            File("android/app/src/main/assets/models/$metaFileName"),
        ).first { it.exists() }
        return Json.parseToJsonElement(metaFile.readText()).jsonObject
            .getValue("feature_defaults").jsonObject
            .mapValues { it.value.jsonPrimitive.content.toDoubleOrNull() }
    }

    private fun applyDefaults(
        rawFeatures: Map<String, Double?>,
        defaults: Map<String, Double?>,
    ): Map<String, Double?> = defaults.keys.associateWith { name ->
        rawFeatures[name]?.takeUnless { it.isNaN() } ?: defaults[name]
    }

    private data class DiagSummary(
        val label: String,
        val h1LenMae: Double,
        val h2LenMae: Double,
        val h1OvMae: Double,
        val h2OvMae: Double,
    )

    private fun runDiagnosticVariants(clients: Map<String, List<CsvCycle>>): List<DiagSummary> {
        val clMeta = Json.parseToJsonElement(File("src/main/assets/models/cycle_length_meta.json").readText()).jsonObject
        val ovMeta = Json.parseToJsonElement(File("src/main/assets/models/ovulation_day_meta.json").readText()).jsonObject
        val clNames = clMeta.getValue("feature_names").toString()
        assertTrue(clNames.isNotEmpty() && ovMeta.isNotEmpty())

        data class Variant(val label: String, val evalDay: Int, val fillDefaults: Boolean, val useCsvDemographics: Boolean)
        val variants = listOf(
            Variant("App (Day 1, fillDefaults=true, minimal profile)", 1, true, false),
            Variant("App (Day 10, fillDefaults=true, minimal profile)", 10, true, false),
            Variant("Native NaN (Day 10, fillDefaults=false, minimal profile)", 10, false, false),
            Variant("Native NaN + CSV Demographics (Day 10, fillDefaults=false)", 10, false, true),
        )

        return variants.map { v ->
            val lenErrs = mutableMapOf(1 to mutableListOf<Int>(), 2 to mutableListOf())
            val ovErrs = mutableMapOf(1 to mutableListOf<Int>(), 2 to mutableListOf())
            for ((_, cycles) in clients) {
                val start0 = LocalDate.of(2024, 1, 1)
                val starts = buildCycleStarts(cycles, start0)
                val days = buildLoggedDays(cycles, start0)
                val first = cycles.first()
                val profile = if (v.useCsvDemographics) {
                    UserProfile(
                        onboardingCompleted = true,
                        lastPeriodDate = start0,
                        averageCycleLength = 28,
                        birthDate = first.age?.let { start0.minusYears(it.toLong()) },
                        heightCm = first.heightInches?.let { (it / 0.393701).roundToInt() },
                        weightKg = first.weightLbs?.let { (it / 2.20462).toFloat() },
                        reproductiveCategory = first.reproductiveCategory,
                        numberOfPregnancies = first.pregnancies,
                        livingChildren = first.livingChildren,
                        breastfeeding = first.breastfeeding,
                        tracksPeakDays = first.tracksPeakDays,
                    )
                } else {
                    newUserProfile(start0)
                }

                for (k in listOf(1, 2).filter { it < cycles.size }) {
                    val today = starts[k].plusDays((v.evalDay - 1).toLong())
                    val visible = days.filter { !it.date.isAfter(today) }
                    val visStarts = CycleHistory.periodStarts(visible, profile.lastPeriodDate, today)
                    val completed = CycleHistory.completedCycles(visStarts, profile.priorCycleLengths, profile.lastPeriodDate)
                    val history = completed.map { it.length }
                    val feats = engine.buildFeatures(profile, visible, starts[k], today, history, visStarts)

                    val predLenRaw = if (v.fillDefaults) cycleLengthModel.predict(feats) else cycleLengthModel.rawMargin(feats).coerceIn(18.0, 60.0)
                    val predLen = predLenRaw.roundToInt().coerceIn(18, 60)
                    val predOvRaw = if (v.fillDefaults) ovulationModel.predict(feats) else ovulationModel.rawMargin(feats).coerceIn(8.0, 40.0)
                    val predOv = predOvRaw.roundToInt().coerceIn(8, min(40, predLen - 1))

                    lenErrs.getValue(k) += abs(predLen - cycles[k].lengthOfCycle)
                    cycles[k].estimatedDayOfOvulation?.let { actualOv ->
                        ovErrs.getValue(k) += abs(predOv - actualOv)
                    }
                }
            }
            DiagSummary(
                label = v.label,
                h1LenMae = lenErrs.getValue(1).average(),
                h2LenMae = lenErrs.getValue(2).average(),
                h1OvMae = ovErrs.getValue(1).average(),
                h2OvMae = ovErrs.getValue(2).average(),
            )
        }
    }

    private fun buildMarkdownReport(
        clients: Map<String, List<CsvCycle>>,
        rawRowCount: Int,
        duplicateRowCount: Int,
        blankMensesCount: Int,
        resultsByEvalDay: Map<Int, List<ReplayRow>>,
        nativeVsDefaultsDiag: List<DiagSummary>,
    ): String = buildString {
        appendLine("# Real Data Cycle Prediction Replay (`FedCycleData071012.csv`)")
        appendLine()
        appendLine("- Raw CSV rows: $rawRowCount ($duplicateRowCount duplicate `(ClientID, CycleNumber)` rows dropped, keeping first -> ${rawRowCount - duplicateRowCount} cycles across ${clients.size} persons)")
        appendLine("- Blank `LengthofMenses` rows padded to 1 day MEDIUM so `CycleHistory` marks cycle start: $blankMensesCount")
        appendLine("- Note: `export_ondevice_models.py` fits the shipped JSON trees on 100% of the 148 multi-cycle clients (`1,490` transitions). No held-out split exists in the shipped model, so `MODEL` scores below are in-sample.")
        appendLine()

        val metaCl = File("src/main/assets/models/cycle_length_meta.json").readText()
        val metaOv = File("src/main/assets/models/ovulation_day_meta.json").readText()
        appendLine("## Shipped Meta 5-Fold Person-Grouped CV (from `*_meta.json`, full menses + CSV demographics)")
        appendLine()
        appendLine("- `cycle_length_meta.json`: `under_3_cycles` RMSE = ${extractMetric(metaCl, "under_3_cycles")} vs `personal_mean` = ${extractBaselineMetric(metaCl, "personal_mean", "under_3_cycles")}; `3_plus_cycles` = ${extractMetric(metaCl, "3_plus_cycles")} vs `personal_mean` = ${extractBaselineMetric(metaCl, "personal_mean", "3_plus_cycles")}")
        appendLine("- `ovulation_day_meta.json`: `under_3_cycles` RMSE = ${extractMetric(metaOv, "under_3_cycles")} vs `luteal_estimate` = ${extractBaselineMetric(metaOv, "luteal_estimate", "under_3_cycles")}; `3_plus_cycles` = ${extractMetric(metaOv, "3_plus_cycles")} vs `luteal_estimate` = ${extractBaselineMetric(metaOv, "luteal_estimate", "3_plus_cycles")} vs `measured_ovulation_mean` = ${extractBaselineMetric(metaOv, "measured_ovulation_mean", "3_plus_cycles")}")
        appendLine()

        val buckets = listOf(
            "0" to { r: ReplayRow -> r.priorCount == 0 },
            "1" to { r: ReplayRow -> r.priorCount == 1 },
            "2" to { r: ReplayRow -> r.priorCount == 2 },
            "3-5" to { r: ReplayRow -> r.priorCount in 3..5 },
            "6+" to { r: ReplayRow -> r.priorCount >= 6 },
            "1+" to { r: ReplayRow -> r.priorCount >= 1 },
            "All" to { _: ReplayRow -> true },
        )

        for ((evalDay, rows) in resultsByEvalDay) {
            appendLine("## Eval Day $evalDay (`today = cycleStart + ${evalDay - 1}d`)")
            appendLine()
            appendLine("### Cycle Length (MAE / MedAE / ±1d / ±2d / ±3d)")
            appendLine()
            appendLine("| Prior Cycles | N | App Source | App MAE | App MedAE | App ±1/±2/±3d | Always 28 | Last Cycle | Prior Mean | Prior Median |")
            appendLine("|---|---:|---|---:|---:|---|---:|---:|---:|---:|")
            for ((label, pred) in buckets) {
                val subset = rows.filter(pred)
                val sources = subset.groupingBy { it.lengthSource }.eachCount()
                    .entries.joinToString(", ") { "${it.key}:${it.value}" }
                val appStats = scoreStats(subset.map { abs(it.predictedLength - it.actualLength) })
                val b28 = scoreStats(subset.map { abs(28 - it.actualLength) })
                val bLast = scoreStats(subset.mapNotNull { r -> r.priorLast?.let { abs(it - r.actualLength) } })
                val bMean = scoreStats(subset.mapNotNull { r -> r.priorMeanInt?.let { abs(it - r.actualLength) } })
                val bMed = scoreStats(subset.mapNotNull { r -> r.priorMedian?.let { abs(it - r.actualLength) } })
                appendLine(
                    "| $label | ${subset.size} | $sources | ${appStats.mae} | ${appStats.medae} | ${appStats.pcts} | ${b28.short()} | ${bLast.short()} | ${bMean.short()} | ${bMed.short()} |",
                )
            }
            appendLine()

            appendLine("### Ovulation Day (MAE / MedAE / ±1d / ±2d / ±3d)")
            appendLine()
            appendLine("| Prior Cycles | N | App Source | App MAE | App MedAE | App ±1/±2/±3d | BaseLen - 14 | PredLen - 14 | Prior Measured Mean |")
            appendLine("|---|---:|---|---:|---:|---|---:|---:|---:|")
            for ((label, pred) in buckets) {
                val subset = rows.filter(pred).filter { it.actualOvulation != null }
                val sources = subset.groupingBy { it.ovulationSource }.eachCount()
                    .entries.joinToString(", ") { "${it.key}:${it.value}" }
                val appStats = scoreStats(subset.map { abs(it.predictedOvulation - it.actualOvulation!!) })
                val bBaseLuteal = scoreStats(subset.map { r ->
                    val base = r.priorMeanInt ?: 28
                    val est = (base - 14).coerceIn(CyclePredictionEngine.MIN_OVULATION_DAY, base - 1)
                    abs(est - r.actualOvulation!!)
                })
                val bPredLuteal = scoreStats(subset.map { r ->
                    val est = (r.predictedLength - 14).coerceIn(CyclePredictionEngine.MIN_OVULATION_DAY, r.predictedLength - 1)
                    abs(est - r.actualOvulation!!)
                })
                val bMeasMean = scoreStats(subset.mapNotNull { r -> r.priorOvMeanInt?.let { abs(it - r.actualOvulation!!) } })
                appendLine(
                    "| $label | ${subset.size} | $sources | ${appStats.mae} | ${appStats.medae} | ${appStats.pcts} | ${bBaseLuteal.short()} | ${bPredLuteal.short()} | ${bMeasMean.short()} |",
                )
            }
            appendLine()
        }

        // Anomalies section (primarily analyzed on Day 1 where users see initial cycle forecast, plus Day 10 comparison)
        val day1 = resultsByEvalDay.getValue(1)
        val day10 = resultsByEvalDay.getValue(10)
        appendLine("## Anomalies & Diagnostics")
        appendLine()

        val clampedLen = day1.filter {
            it.predictedLength == CyclePredictionEngine.MIN_CYCLE_LENGTH ||
                it.predictedLength == CyclePredictionEngine.MAX_CYCLE_LENGTH ||
                (it.rawModelLength != null && (it.rawModelLength < 18.0 || it.rawModelLength > 60.0))
        }
        val clampedOv = day1.filter {
            it.predictedOvulation == CyclePredictionEngine.MIN_OVULATION_DAY ||
                it.predictedOvulation == CyclePredictionEngine.MAX_OVULATION_DAY ||
                it.predictedOvulation == it.predictedLength - 1 ||
                (it.rawModelOvulation != null && (it.rawModelOvulation < 8.0 || it.rawModelOvulation > 40.0))
        }
        appendLine("- Clamped cycle lengths (Day 1): ${clampedLen.size}; clamped ovulation days (Day 1): ${clampedOv.size}")

        val modelDay1 = day1.filter { it.lengthSource == PredictionSource.MODEL }
        val modelDay10 = day10.filter { it.lengthSource == PredictionSource.MODEL }
        appendLine("- Model output collapse (`h=1..2`): Day 1 length range ${modelDay1.minOf { it.predictedLength }}..${modelDay1.maxOf { it.predictedLength }} (${modelDay1.map { it.predictedLength }.distinct().size} distinct) vs actual ${modelDay1.minOf { it.actualLength }}..${modelDay1.maxOf { it.actualLength }}; Day 10 range ${modelDay10.minOf { it.predictedLength }}..${modelDay10.maxOf { it.predictedLength }} (${modelDay10.map { it.predictedLength }.distinct().size} distinct)")
        appendLine("- Model ovulation output range (`h=1..2`): Day 1 range ${modelDay1.minOf { it.predictedOvulation }}..${modelDay1.maxOf { it.predictedOvulation }} (${modelDay1.map { it.predictedOvulation }.distinct().size} distinct) vs actual ${modelDay1.mapNotNull { it.actualOvulation }.minOrNull()}..${modelDay1.mapNotNull { it.actualOvulation }.maxOrNull()}")

        val extremeLong = modelDay1.filter { (it.priorMeanInt ?: 0) >= 35 }
        val extremeShort = modelDay1.filter { (it.priorMeanInt ?: 99) <= 24 }
        appendLine("- Extreme cycles in `MODEL` window (`h=1..2`, Day 1):")
        appendLine("  - `priorMean >= 35` (n=${extremeLong.size}): App MAE = ${fmt(extremeLong.map { abs(it.predictedLength - it.actualLength) }.average())} vs Prior Mean MAE = ${fmt(extremeLong.map { abs(it.priorMeanInt!! - it.actualLength) }.average())}")
        val consistentLong = modelDay1.filter { it.priorCount == 2 && (it.priorMeanInt ?: 0) >= 35 }
        if (consistentLong.isNotEmpty()) {
            val detail = consistentLong.joinToString("; ") {
                "${it.clientId}: mean=${it.priorMeanInt}, MODEL=${it.predictedLength}, actual=${it.actualLength}"
            }
            appendLine("  - `h=2` with `priorMean >= 35` (n=${consistentLong.size}): $detail")
        }
        appendLine("  - `priorMean <= 24` (n=${extremeShort.size}): App MAE = ${fmt(extremeShort.map { abs(it.predictedLength - it.actualLength) }.average())} vs Prior Mean MAE = ${fmt(extremeShort.map { abs(it.priorMeanInt!! - it.actualLength) }.average())}")

        val shifts = day1.filter { it.recentShift != null && abs(it.recentShift) >= 4.0 }
        if (shifts.isNotEmpty()) {
            val appShiftMae = shifts.map { abs(it.predictedLength - it.actualLength) }.average()
            val lastShiftMae = shifts.map { abs(it.priorLast!! - it.actualLength) }.average()
            val examples = shifts.sortedByDescending { abs(it.predictedLength - it.actualLength) }.take(3).joinToString("; ") {
                "${it.clientId} c${it.cycleIndex + 1}: pred=${it.predictedLength}, last=${it.priorLast}, actual=${it.actualLength}"
            }
            appendLine("- Recent shifts (`|mean(last3) - mean(all)| >= 4.0`, n=${shifts.size}): App (`USER_AVERAGE`) MAE = ${fmt(appShiftMae)} vs Last Cycle MAE = ${fmt(lastShiftMae)} ($examples)")
        }

        // Unpadded blank-menses check: skipping bleeding on 1 cycle merges two cycles into one mega-cycle
        val rawNfp8237 = clients.getValue("nfp8237")
        val unpaddedDays = buildLoggedDays(rawNfp8237, LocalDate.of(2024, 1, 1))
            .filterNot { day ->
                val c18Start = LocalDate.of(2024, 1, 1).plusDays(rawNfp8237.take(17).sumOf { it.lengthOfCycle }.toLong())
                day.date == c18Start
            }
        val unpaddedEnd = LocalDate.of(2024, 1, 1).plusDays(rawNfp8237.sumOf { it.lengthOfCycle }.toLong())
        val unpaddedCycles = CycleHistory.completedCycles(
            CycleHistory.periodStarts(unpaddedDays, LocalDate.of(2024, 1, 1), unpaddedEnd),
            emptyList(),
            LocalDate.of(2024, 1, 1),
        )
        appendLine("- Unlogged bleeding on 1 cycle (`nfp8237` cycle 18): `CycleHistory` merges cycles 17+18 into length ${unpaddedCycles[16].length}d (max recorded cycle length in history = ${unpaddedCycles.maxOf { it.length }}d)")

        val worstLen = day1.sortedByDescending { abs(it.predictedLength - it.actualLength) }.take(3)
            .joinToString("; ") { "${it.clientId} c${it.cycleIndex + 1} (${it.lengthSource}): pred=${it.predictedLength}, actual=${it.actualLength}" }
        val worstOv = day1.filter { it.actualOvulation != null }
            .sortedByDescending { abs(it.predictedOvulation - it.actualOvulation!!) }.take(3)
            .joinToString("; ") { "${it.clientId} c${it.cycleIndex + 1} (${it.ovulationSource}): pred=${it.predictedOvulation}, actual=${it.actualOvulation}" }
        appendLine("- Worst Day 1 length misses: $worstLen")
        appendLine("- Worst Day 1 ovulation misses: $worstOv")

        val irregClients = clients.filter { (_, cs) ->
            cs.size >= 2 && CyclePredictionEngine.sampleStandardDeviation(cs.map { it.lengthOfCycle }) > 7.0
        }
        appendLine("- Irregular persons (`sd > 7.0` days): ${irregClients.size} persons")
        for ((cid, cs) in irregClients) {
            val sd = CyclePredictionEngine.sampleStandardDeviation(cs.map { it.lengthOfCycle })
            val rows = day1.filter { it.clientId == cid }
            val lenMae = rows.map { abs(it.predictedLength - it.actualLength) }.average()
            val ovRows = rows.filter { it.actualOvulation != null }
            val ovMae = ovRows.takeIf { it.isNotEmpty() }?.map { abs(it.predictedOvulation - it.actualOvulation!!) }?.average()
            val maxErr = rows.maxOf { abs(it.predictedLength - it.actualLength) }
            appendLine("  - `$cid` (cycles=${cs.size}, sd=${fmt(sd)}): len MAE=${fmt(lenMae)} (max=${maxErr}d), ov MAE=${ovMae?.let(::fmt) ?: "N/A"}")
        }

        val luteals = clients.values.flatten().mapNotNull { c -> c.estimatedDayOfOvulation?.let { c.lengthOfCycle - it } }
        val non14Clients = clients.count { (_, cs) ->
            val ls = cs.mapNotNull { c -> c.estimatedDayOfOvulation?.let { c.lengthOfCycle - it } }
            ls.size >= 3 && abs(ls.average() - 14.0) >= 2.0
        }
        val clients3PlusOv = clients.count { (_, cs) -> cs.count { it.estimatedDayOfOvulation != null } >= 3 }
        appendLine("- Actual luteal length across dataset: mean=${fmt(luteals.average())}d, median=${medianInt(luteals)}d; $non14Clients / $clients3PlusOv persons with >=3 ovulations have personal mean luteal differing from 14d by >=2.0d")
        appendLine()

        appendLine("### Diagnostic Feature Variants (`h=1` and `h=2`, in-sample)")
        appendLine()
        appendLine("| Variant | h=1 Len MAE | h=2 Len MAE | h=1 Ov MAE | h=2 Ov MAE |")
        appendLine("|---|---:|---:|---:|---:|")
        for (d in nativeVsDefaultsDiag) {
            appendLine("| ${d.label} | ${fmt(d.h1LenMae)} | ${fmt(d.h2LenMae)} | ${fmt(d.h1OvMae)} | ${fmt(d.h2OvMae)} |")
        }
    }

    private data class ScoreSummary(
        val n: Int,
        val mae: String,
        val medae: String,
        val pcts: String,
    ) {
        fun short(): String = if (n == 0) "N/A" else "$mae ($pcts)"
    }

    private fun scoreStats(errors: List<Int>): ScoreSummary {
        if (errors.isEmpty()) return ScoreSummary(0, "N/A", "N/A", "N/A")
        val sorted = errors.sorted()
        val mae = fmt(errors.average())
        val med = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2].toDouble()
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        val p1 = pct(errors.count { it <= 1 }, errors.size)
        val p2 = pct(errors.count { it <= 2 }, errors.size)
        val p3 = pct(errors.count { it <= 3 }, errors.size)
        return ScoreSummary(errors.size, mae, fmt(med), "$p1/$p2/$p3%")
    }

    private fun medianInt(values: List<Int>): Int {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2]
        else ((s[s.size / 2 - 1] + s[s.size / 2]) / 2.0).roundToInt()
    }

    private fun pct(part: Int, total: Int): String =
        String.format(Locale.US, "%.0f", 100.0 * part / total)

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun assertFalseNaN(p: CyclePrediction) {
        assertTrue(p.predictedCycleLength > 0)
        assertTrue(p.predictedOvulationDay > 0)
    }

    private fun extractMetric(metaJson: String, key: String): String {
        val metrics = Json.parseToJsonElement(metaJson).jsonObject.getValue("metrics").jsonObject
        val v = metrics.getValue("by_history").jsonObject.getValue(key).jsonPrimitive.content.toDouble()
        return fmt(v)
    }

    private fun extractBaselineMetric(metaJson: String, baseline: String, key: String): String {
        val metrics = Json.parseToJsonElement(metaJson).jsonObject.getValue("metrics").jsonObject
        val v = metrics.getValue("baselines").jsonObject.getValue(baseline).jsonObject.getValue(key).jsonPrimitive.content.toDouble()
        return fmt(v)
    }
}
