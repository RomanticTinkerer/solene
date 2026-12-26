package com.solene.app.data.repository

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.fertility.DayFertility
import com.solene.app.data.fertility.FertilityRules
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.fertility.NfpChartCycle
import com.solene.app.data.fertility.NfpChartData
import com.solene.app.data.fertility.SecondarySymptom
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.insights.FERTILE_DAYS_BEFORE_OVULATION
import com.solene.app.data.healthconnect.planMenstruationWriteBack
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.CyclePrediction
import com.solene.app.data.prediction.CyclePredictionEngine
import com.solene.app.data.prediction.PredictionBacktest
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.time.SoleneClock
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.CycleStats
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.mergeCycleDaySymptom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cycle repository backed by the user's onboarding + logged days.
 *
 * Replaces the old mock stock-data repository: no invented historical cycles,
 * no fabricated mucus/temperature/mood. Predictions come from the on-device
 * XGBoost engine using the user's onboarding and logged days only.
 */
@Singleton
class UserCycleRepository @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val predictionEngine: CyclePredictionEngine,
    private val clock: SoleneClock,
    private val healthConnect: HealthConnectRepository? = null,
) : CycleRepository {

    private data class Snapshot(
        val profile: UserProfile,
        val loggedDays: List<CycleDay>,
        val periodStarts: List<LocalDate>,
        val cycleStart: LocalDate?,
        val cycles: List<CompletedCycle>,
        val prediction: CyclePrediction?,
        val backtest: PredictionBacktest,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val snapshot = MutableStateFlow<Snapshot?>(null)
    private val writeLock = Mutex()

    override val updates: Flow<Unit> = snapshot.filterNotNull().map { }

    init {
        scope.launch {
            combine(userPrefs.userProfile, userPrefs.loggedCycleDays) { _, _ -> }
                .collect {
                    writeLock.withLock {
                        val (profile, days) = readPersisted()
                        snapshot.value = buildSnapshot(profile, days)
                    }
                }
        }
    }

    private suspend fun readPersisted(): Pair<UserProfile, List<CycleDay>> {
        val profile = userPrefs.userProfile.first()
        // Installs from before onboarding saved its period have nothing stored yet.
        val days = userPrefs.loggedCycleDays.first() ?: buildOnboardingBleedingDays(profile)
        return profile to days
    }

    private fun buildSnapshot(profile: UserProfile, days: List<CycleDay>): Snapshot {
        // Every screen reads after this snapshot, so syncing the clock here covers them all.
        clock.simulatedDate = profile.simulatedDate
        val today = LocalDate.now(clock)
        val starts = periodStarts(profile, days, today)
        val activePregnancy = profile.activePregnancy
        val latestEndedPregnancy = profile.pregnancyRecords
            .mapNotNull { PregnancyDates.parseDate(it.endedDate) }
            .maxOrNull()
        val cycleStart = when {
            activePregnancy != null -> null
            latestEndedPregnancy != null -> starts.lastOrNull { it.isAfter(latestEndedPregnancy) }
            else -> starts.lastOrNull()
        }
        val cycles = CycleHistory.completedCycles(
            starts = starts,
            setupLengths = profile.priorCycleLengths,
            setupStart = profile.lastPeriodDate,
            pregnancies = profile.pregnancyRecords,
        )
        val prediction = if (activePregnancy != null || cycleStart == null) {
            null
        } else {
            predictionEngine.predict(
                profile = profile,
                loggedDays = days,
                cycleStart = cycleStart,
                today = today,
                history = cycles.map { it.length },
                periodStarts = starts,
                gaps = CycleHistory.gapStarts(starts, profile.pregnancyRecords, today),
            )
        }
        // A write here re-runs buildSnapshot through the collector, which then finds nothing to change.
        PredictionBacktest.pickPolicy(cycles, profile, days, predictionEngine)
            ?.takeIf { it != profile.predictionPolicy }
            ?.let { scope.launch { userPrefs.updatePredictionPolicy(it) } }
        return Snapshot(
            profile = profile,
            loggedDays = days,
            periodStarts = starts,
            cycleStart = cycleStart,
            cycles = cycles,
            prediction = prediction,
            backtest = PredictionBacktest.run(cycles, profile, days, predictionEngine),
        )
    }

    private fun periodStarts(profile: UserProfile, days: List<CycleDay>, today: LocalDate): List<LocalDate> {
        // The date from setup only counts while that day still has bleeding. When she deleted it, or an import
        // took its place, it would stay behind as a period nobody had.
        val setupStart = profile.lastPeriodDate?.takeIf { start ->
            days.any { it.date == start && it.bleeding != null && !it.bleedingExcluded }
        }
        return CycleHistory.periodStarts(days, setupStart, today, profile.pregnancyRecords)
    }

    private fun profile(): UserProfile = snapshot.value?.profile ?: UserProfile()

    private fun loggedDays(): List<CycleDay> = snapshot.value?.loggedDays.orEmpty()

    override fun getPeriodStarts(): List<LocalDate> = snapshot.value?.periodStarts.orEmpty()

    private fun cycleStart(): LocalDate? = snapshot.value?.cycleStart

    /**
     * The period starts that don't open a real cycle, see [CycleHistory.gapStarts]. Not in the snapshot,
     * because the running cycle gets too long at midnight and the app can stay open past that.
     */
    private fun gaps(): Set<LocalDate> =
        CycleHistory.gapStarts(getPeriodStarts(), profile().pregnancyRecords, LocalDate.now(clock))

    /** True once the running cycle is too long to be one, so there's nothing to predict from. */
    private fun inLongGap(): Boolean = cycleStart()?.let { it in gaps() } == true

    private fun currentPrediction(): CyclePrediction? = snapshot.value?.prediction?.takeUnless { inLongGap() }

    private fun cycleDayNumber(date: LocalDate): Int? {
        val start = getPeriodStarts().lastOrNull { !it.isAfter(date) } ?: return null
        val suppressedByPregnancy = profile().pregnancyRecords.any { record ->
            val pregStart = PregnancyDates.parseDate(record.lastPeriodDate) ?: return@any false
            val pregEnd = PregnancyDates.parseDate(record.endedDate)
            val afterPregStart = date.isAfter(pregStart) || (date.isAfter(start) && !date.isBefore(pregStart))
            val inOrAwaitingEnd = pregEnd == null || !date.isAfter(pregEnd) || !start.isAfter(pregEnd)
            afterPregStart && inOrAwaitingEnd
        }
        if (suppressedByPregnancy) return null
        return ChronoUnit.DAYS.between(start, date).toInt() + 1
    }

    /** Mean length of finished logged periods, else what the user entered, else a common one. */
    private fun typicalPeriodLength(): Int {
        val logged = CycleHistory.periodLengths(loggedDays(), getPeriodStarts(), LocalDate.now(clock)).values
        return logged.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            ?: profile().averagePeriodLength.takeIf { it > 0 }
            ?: CycleHistory.DEFAULT_PERIOD_LENGTH
    }

    override fun getCurrentCycleDayNumber(): Int? {
        val start = cycleStart() ?: return null
        val days = ChronoUnit.DAYS.between(start, LocalDate.now(clock)).toInt() + 1
        return days.takeIf { it > 0 }
    }

    override fun getCurrentCycleLength(): Int {
        if (cycleStart() == null || inLongGap()) return 0
        val prediction = currentPrediction()
        return prediction?.predictedCycleLength
            ?: profile().averageCycleLength.takeIf { it > 0 }
            ?: 0
    }

    override fun getCycleProgress(): Float {
        val day = getCurrentCycleDayNumber() ?: return 0f
        val length = getCurrentCycleLength().takeIf { it > 0 } ?: return 0f
        return (day.toFloat() / length).coerceIn(0f, 1f)
    }

    override fun getTodayCycleDay(): CycleDay? {
        return getCycleDay(LocalDate.now(clock))
    }

    override fun getCycleDay(date: LocalDate): CycleDay? {
        val number = cycleDayNumber(date)
        val logged = loggedDays().find { it.date == date }
        return when {
            logged != null -> logged.copy(cycleDayNumber = number)
            number != null -> CycleDay(date = date, cycleDayNumber = number)
            else -> null
        }
    }

    override fun getFertilityStatus(): FertilityStatus {
        val today = LocalDate.now(clock)
        if (profile().activePregnancy != null) {
            return FertilityStatus(
                phase = 0,
                status = FertilityLevel.UNKNOWN,
                statusText = com.solene.app.text.text(com.solene.app.R.string.preg_predictions_paused),
                predictedNextPeriod = null,
                daysUntilNextPeriod = null,
                fertilityTracked = false,
            )
        }
        if (cycleStart() == null && profile().pregnancyRecords.isNotEmpty()) {
            return FertilityStatus(
                phase = 0,
                status = FertilityLevel.UNKNOWN,
                statusText = com.solene.app.text.text(com.solene.app.R.string.preg_log_next_period),
                predictedNextPeriod = null,
                daysUntilNextPeriod = null,
                fertilityTracked = false,
            )
        }
        if (inLongGap()) {
            return FertilityStatus(
                phase = 0,
                status = FertilityLevel.UNKNOWN,
                statusText = com.solene.app.text.text(com.solene.app.R.string.preg_long_gap, CycleHistory.MAX_CYCLE_LENGTH),
                fertilityTracked = false,
                pausedForBirthControl = profile().hormonalBirthControl,
                longGap = true,
            )
        }
        val prediction = currentPrediction()
        val unknown = FertilityStatus(
            phase = 0,
            status = FertilityLevel.UNKNOWN,
            statusText = com.solene.app.text.text(com.solene.app.R.string.preg_add_last_period),
            predictedNextPeriod = prediction?.predictedNextPeriod,
            daysUntilNextPeriod = prediction?.let { ChronoUnit.DAYS.between(today, it.predictedNextPeriod).toInt() },
            usedOnDeviceModel = prediction?.usedOnDeviceModel == true,
            movedByOvulation = prediction?.movedByOvulation == true,
        )
        val secondary = fertilitySigns()
            ?: return unknown.copy(fertilityTracked = false, pausedForBirthControl = profile().hormonalBirthControl)
        val rules = FertilityRules.forDay(today, loggedDays(), getPeriodStarts(), secondary, gaps()) ?: return unknown
        val day = withEstimatedFertileDays(today, rules)
        return unknown.copy(phase = day.phase, status = day.level, statusText = day.text)
    }

    /**
     * The estimated fertile days in the running cycle: the five before the expected ovulation and that day.
     * They can come from ovulation tests, which the temperature rules don't know about.
     */
    private fun estimatedFertileDays(): ClosedRange<LocalDate>? {
        val start = cycleStart() ?: return null
        val ovulationDay = currentPrediction()?.predictedOvulationDay ?: return null
        val ovulation = start.plusDays(ovulationDay - 1L)
        return ovulation.minusDays(FERTILE_DAYS_BEFORE_OVULATION)..ovulation
    }

    /**
     * The careful answer wins: a day the rules call not fertile (phase 1) that's one of the estimated
     * fertile days counts as possibly fertile (phase 2). The other phase 1 days don't name a fertile day as
     * the last safe one. After a confirmed ovulation (phase 3) nothing changes.
     */
    private fun withEstimatedFertileDays(date: LocalDate, day: DayFertility): DayFertility {
        if (day.phase != 1) return day
        val start = cycleStart()?.takeIf { !date.isBefore(it) } ?: return day
        val fertile = estimatedFertileDays() ?: return day
        if (date in fertile) {
            return DayFertility(2, FertilityLevel.FERTILE, com.solene.app.text.text(com.solene.app.R.string.fertility_no_shift))
        }
        val lastSafe = ChronoUnit.DAYS.between(start, fertile.start).toInt()
        val through = day.infertileThrough ?: return day
        if (through <= lastSafe) return day
        return day.copy(
            text = com.solene.app.text.text(com.solene.app.R.string.fertility_infertile_until, lastSafe),
            infertileThrough = lastSafe,
        )
    }

    /** The one gate for fertility estimates: null when signs are off or the birth control method hides them. */
    private fun fertilitySigns() =
        if (profile().hormonalBirthControl) null else FertilitySigns.fromSetting(profile().nfpMethod).secondary

    override fun getCycleStats(since: LocalDate?): CycleStats? {
        val current = snapshot.value ?: return null
        val cycles = current.cycles.filter { since == null || !it.start.isBefore(since) }
        if (cycles.isEmpty()) return null

        val lengths = cycles.map { it.length }
        val periodLengths = CycleHistory
            .periodLengths(current.loggedDays, current.periodStarts, LocalDate.now(clock))
            .filterKeys { since == null || !it.isBefore(since) }
        return CycleStats(
            averageCycleLength = lengths.average().roundTo(1),
            minimumCycleLength = lengths.min(),
            maximumCycleLength = lengths.max(),
            standardDeviation = CyclePredictionEngine.sampleStandardDeviation(lengths).roundTo(2),
            numberOfCycles = lengths.size,
            cycleLengths = lengths,
            cycles = cycles,
            averagePeriodLength = periodLengths.values.takeIf { it.isNotEmpty() }?.average()?.roundTo(1),
            lastPeriodLength = periodLengths.maxByOrNull { it.key }?.value,
        )
    }

    override fun getPredictionBacktest(): PredictionBacktest? = snapshot.value?.backtest

    override fun getPredictionInternals(): PredictionInternals? {
        val current = snapshot.value?.takeIf { currentPrediction() != null } ?: return null
        return predictionEngine.internals(
            profile = current.profile,
            loggedDays = current.loggedDays,
            cycleStart = current.cycleStart ?: return null,
            today = LocalDate.now(clock),
            history = current.cycles.map { it.length },
            periodStarts = current.periodStarts,
            backtest = current.backtest,
            gaps = gaps(),
        )
    }

    override fun getCycleDaysForMonth(year: Int, month: Int): List<CycleDay> {
        val firstDay = LocalDate.of(year, month, 1)
        val lastDay = firstDay.plusMonths(1).minusDays(1)
        return generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastDay) }
            .mapNotNull { getCycleDay(it) }
            .toList()
    }

    override fun getBleedingDays(): List<LocalDate> {
        return loggedDays()
            .filter { it.bleeding != null }
            .map { it.date }
            .sorted()
    }

    override fun getPeriodDays(): Set<LocalDate> = CycleHistory.periodDays(loggedDays(), getPeriodStarts())

    override fun getFertilityPhasesForMonth(year: Int, month: Int): Map<LocalDate, Int> {
        val secondary = fertilitySigns() ?: return emptyMap()
        val today = LocalDate.now(clock)
        val start = cycleStart()
        val fertile = estimatedFertileDays()
        val periodDays = getPeriodDays()
        val fertileWindows by lazy { estimatedFertileWindows(secondary) }
        return FertilityRules.phasesForMonth(year, month, loggedDays(), getPeriodStarts(), secondary, gaps())
            .filterKeys { !it.isAfter(today) }
            // Same rule as [withEstimatedFertileDays], for the running cycle.
            .mapValues { (date, phase) ->
                if (phase == 1 && start != null && !date.isBefore(start) && fertile != null && date in fertile) 2 else phase
            }
            // The rules can't rule a period day out, but that alone doesn't make it possibly fertile.
            .filterNot { (date, phase) -> phase == 2 && date in periodDays && fertileWindows.none { date in it } }
    }

    /**
     * The estimated fertile days of every cycle: the five before ovulation and that day. Ovulation comes from the
     * temperature, else an ovulation test, else 14 days before the next period. The running cycle uses the prediction.
     */
    private fun estimatedFertileWindows(secondary: SecondarySymptom): List<ClosedRange<LocalDate>> {
        val starts = getPeriodStarts()
        val measured = FertilityRules.measuredOvulationDays(loggedDays(), starts, secondary, gaps())
        val tested = FertilityRules.lhOvulationDays(loggedDays(), starts, gaps())
        val past = starts.zipWithNext { start, next ->
            val day = measured[start] ?: tested[start]
                ?: (ChronoUnit.DAYS.between(start, next).toInt() - CyclePredictionEngine.TYPICAL_LUTEAL_LENGTH)
            val ovulation = start.plusDays(day - 1L)
            ovulation.minusDays(FERTILE_DAYS_BEFORE_OVULATION)..ovulation
        }
        return past + listOfNotNull(estimatedFertileDays())
    }

    override fun getFertilityCharts(): List<NfpChartCycle> {
        val secondary = fertilitySigns() ?: return emptyList()
        if (profile().activePregnancy != null) return emptyList()
        return NfpChartData.cycles(getLoggedDays(), getPeriodStarts(), LocalDate.now(clock), secondary, gaps())
    }

    override fun getPredictedBleedingDays(): List<LocalDate> {
        val prediction = currentPrediction() ?: return emptyList()
        val today = LocalDate.now(clock)
        // When a period is late, keep predicted days starting from today instead of in the past.
        val start = if (prediction.predictedNextPeriod.isBefore(today)) today else prediction.predictedNextPeriod
        val periodLength = typicalPeriodLength().coerceIn(1, 10)
        return (0 until periodLength).map { start.plusDays(it.toLong()) }
    }

    override fun getLoggedDays(): List<CycleDay> =
        loggedDays().map { it.copy(cycleDayNumber = cycleDayNumber(it.date)) }

    override fun saveCycleDay(day: CycleDay) = changeCycleDay(day.date) { day }

    override fun changeCycleDay(date: LocalDate, change: (CycleDay) -> CycleDay) {
        scope.launch {
            writeLock.withLock {
                val (profile, days) = readPersisted()
                persistCycleDay(profile, days, change(days.find { it.date == date } ?: CycleDay(date = date)))
            }
        }
    }

    override suspend fun mergeTodaySymptom(mood: Mood?, addPain: PainType?, date: LocalDate?) {
        if (mood == null && addPain == null) return
        snapshot.filterNotNull().first()
        writeLock.withLock {
            val (profile, days) = readPersisted()
            clock.simulatedDate = profile.simulatedDate
            val day = date ?: LocalDate.now(clock)
            val existing = days.find { it.date == day }
            val merged = mergeCycleDaySymptom(existing, day, mood = mood, addPain = addPain)
            persistCycleDay(profile, days, merged)
        }
    }

    private suspend fun persistCycleDay(
        profile: UserProfile,
        days: List<CycleDay>,
        day: CycleDay,
    ) {
        val others = days.filterNot { it.date == day.date }
        val updated = if (day.hasData()) {
            (others + day.copy(cycleDayNumber = null)).sortedBy { it.date }
        } else {
            others
        }
        snapshot.value = buildSnapshot(profile, updated)
        // The first save writes the whole list, because onboarding days only exist in memory until then.
        if (userPrefs.loggedCycleDays.first() == null) {
            userPrefs.saveLoggedCycleDays(updated)
        } else if (day.hasData()) {
            userPrefs.upsertLoggedCycleDay(day.copy(cycleDayNumber = null))
        } else {
            userPrefs.deleteLoggedCycleDay(day.date)
        }
        // Runs after the save and never throws, so Health Connect can't break logging.
        planMenstruationWriteBack(profile.healthConnectWritePeriods, days.find { it.date == day.date }, day)
            ?.let { change -> withTimeoutOrNull(5_000) { healthConnect?.writeMenstruationFlow(change) } }
    }

    override suspend fun saveMissingCycleDays(days: List<CycleDay>, replaceSetupGuess: Boolean): Int {
        val candidates = days.filter { it.hasData() }
        if (candidates.isEmpty()) return 0
        return updateLoggedDays { profile, existing ->
            val kept = if (replaceSetupGuess) withoutSetupGuess(profile, existing, candidates) else existing
            val existingDates = kept.filter { it.hasData() }.mapTo(hashSetOf()) { it.date }
            val added = candidates
                .distinctBy { it.date }
                .filter { it.date !in existingDates }
                .map { it.copy(cycleDayNumber = null) }
            if (added.isEmpty() && kept.size == existing.size) null to 0 else (kept + added) to added.size
        }
    }

    override suspend fun restoreCycleDays(days: List<CycleDay>): Int {
        val byDate = days.filter { it.hasData() }.associateBy { it.date }
        if (byDate.isEmpty()) return 0
        return updateLoggedDays { profile, existing ->
            val merged = withoutSetupGuess(profile, existing, byDate.values).filterNot { it.date in byDate } +
                byDate.values.map { it.copy(cycleDayNumber = null) }
            merged to byDate.size
        }
    }

    /**
     * Drops the days setup wrote from what she typed, when [incoming] has its own bleeding within
     * 30 days of them. A day she changed since then no longer looks like setup wrote it, so it stays.
     */
    private fun withoutSetupGuess(profile: UserProfile, existing: List<CycleDay>, incoming: Collection<CycleDay>): List<CycleDay> {
        val bleeding = incoming.filter { it.bleeding != null && !it.bleedingExcluded }.map { it.date }
        if (bleeding.isEmpty()) return existing
        val guess = buildOnboardingBleedingDays(profile).toSet()
        return existing.filterNot { day ->
            day.copy(cycleDayNumber = null) in guess &&
                bleeding.any { abs(ChronoUnit.DAYS.between(it, day.date)) <= SETUP_GUESS_DAYS }
        }
    }

    private suspend fun <T> updateLoggedDays(block: (UserProfile, List<CycleDay>) -> Pair<List<CycleDay>?, T>): T {
        return scope.async {
            writeLock.withLock {
                val (profile, existing) = readPersisted()
                val (updated, result) = block(profile, existing)
                if (updated != null) {
                    val sorted = updated.sortedBy { it.date }
                    snapshot.value = buildSnapshot(profile, sorted)
                    userPrefs.saveLoggedCycleDays(sorted)
                }
                result
            }
        }.await()
    }

    override fun getUnclearBleed(): CycleHistory.UnclearBleed? =
        CycleHistory.unclearBleed(loggedDays(), getPeriodStarts(), LocalDate.now(clock), profile().pregnancyRecords)

    override suspend fun answerUnclearBleed(bleed: CycleHistory.UnclearBleed, earlierWasPeriod: Boolean, laterWasPeriod: Boolean) {
        scope.async {
            writeLock.withLock {
                val (profile, days) = readPersisted()
                val today = LocalDate.now(clock)
                // The question may be gone since she saw it, then there's nothing to answer.
                if (CycleHistory.unclearBleed(days, periodStarts(profile, days, today), today, profile.pregnancyRecords) != bleed) {
                    return@withLock
                }
                val earlier = CycleHistory.bleedAround(days, bleed.earlier).map { it.date }.toSet()
                val later = CycleHistory.bleedAround(days, bleed.later).map { it.date }.toSet()
                val changes = days.mapNotNull { day ->
                    val (wasPeriod, start) = when (day.date) {
                        in earlier -> earlierWasPeriod to bleed.earlier
                        in later -> laterWasPeriod to bleed.later
                        else -> return@mapNotNull null
                    }
                    val answered = when {
                        !wasPeriod -> day.copy(bleedingExcluded = true, periodStarted = false)
                        day.date == start -> day.copy(periodStarted = true)
                        else -> day
                    }
                    (day to answered).takeIf { answered != day }
                }
                if (changes.isEmpty()) return@withLock
                val byDate = changes.associate { (_, answered) -> answered.date to answered }
                val updated = days.map { byDate[it.date] ?: it }
                // The first period after a pregnancy has a date of its own, which moves along with her answer.
                if (!earlierWasPeriod && profile.pregnancyRecords.any { PregnancyDates.parseDate(it.periodBackDate) == bleed.earlier }) {
                    userPrefs.updatePeriodBackDate(bleed.later)
                }
                snapshot.value = buildSnapshot(userPrefs.userProfile.first(), updated)
                userPrefs.saveLoggedCycleDays(updated)
                // Health Connect hears about each day like after the switch in the day log.
                changes.forEach { (before, answered) ->
                    planMenstruationWriteBack(profile.healthConnectWritePeriods, before, answered)
                        ?.let { change -> withTimeoutOrNull(5_000) { healthConnect?.writeMenstruationFlow(change) } }
                }
            }
        }.await()
    }

    override fun getActivePregnancy(): PregnancyRecord? = profile().activePregnancy

    override fun isAwaitingPostPregnancyPeriod(): Boolean =
        profile().activePregnancy == null &&
            cycleStart() == null &&
            profile().pregnancyRecords.any { it.endedDate != null }

    override fun markPeriodBack(date: LocalDate, flow: BleedingIntensity) {
        scope.launch {
            writeLock.withLock {
                userPrefs.updatePeriodBackDate(date)
                val (profile, days) = readPersisted()
                val day = days.find { it.date == date } ?: CycleDay(date = date)
                persistCycleDay(profile, days, day.copy(bleeding = flow, bleedingExcluded = false))
            }
        }
    }

    override fun getPregnancyWeekStartsForMonth(year: Int, month: Int): Map<LocalDate, Int> =
        PregnancyDates.weekStartsInMonth(profile().pregnancyRecords, year, month, LocalDate.now(clock))

    override fun updatePregnancyDueDate(dueDate: LocalDate) {
        scope.launch {
            writeLock.withLock {
                userPrefs.updatePregnancyDueDate(dueDate)
                val (profile, days) = readPersisted()
                snapshot.value = buildSnapshot(profile, days)
            }
        }
    }

    private fun buildOnboardingBleedingDays(profile: UserProfile): List<CycleDay> {
        val start = profile.lastPeriodDate ?: return emptyList()
        val scores = profile.lastPeriodDailyScores
        if (scores.isEmpty()) {
            // Only create days the user explicitly configured via period length.
            val length = profile.averagePeriodLength.takeIf { it > 0 } ?: return emptyList()
            return (0 until length).map { offset ->
                CycleDay(
                    date = start.plusDays(offset.toLong()),
                    bleeding = BleedingIntensity.MEDIUM,
                )
            }
        }
        return scores.mapIndexedNotNull { index, score ->
            val intensity = score.toBleedingIntensity() ?: return@mapIndexedNotNull null
            CycleDay(
                date = start.plusDays(index.toLong()),
                bleeding = intensity,
            )
        }
    }
}

/** How close the file's own bleeding has to be for a setup guess to give way to it. */
private const val SETUP_GUESS_DAYS = 30

private fun Double.roundTo(decimals: Int): Double {
    var factor = 1.0
    repeat(decimals) { factor *= 10 }
    return (this * factor).roundToInt() / factor
}

private fun Int.toBleedingIntensity(): BleedingIntensity? = when (this) {
    1 -> BleedingIntensity.SPOTTING
    2 -> BleedingIntensity.LIGHT
    3 -> BleedingIntensity.MEDIUM
    4 -> BleedingIntensity.HEAVY
    else -> null
}
