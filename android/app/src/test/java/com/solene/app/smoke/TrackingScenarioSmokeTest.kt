package com.solene.app.smoke

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.CyclePrediction
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.CycleStats
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.MucusQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runners.MethodSorters
import java.io.File
import java.time.LocalDate

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class TrackingScenarioSmokeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today: LocalDate = LocalDate.now()

    private data class ScenarioObservation(
        val id: String,
        val title: String,
        val inputSummary: String,
        val currentCycleDay: Int?,
        val currentCycleLength: Int,
        val cycleProgress: Float,
        val fertility: FertilityStatus,
        val predictedBleedingDays: List<LocalDate>,
        val prediction: CyclePrediction?,
        val stats: CycleStats?,
        val expected: String,
        val verdict: String,
        val notes: String = "",
    )

    private fun runScenario(
        id: String,
        title: String,
        inputSummary: String,
        profile: UserProfile,
        onboardingDays: List<CycleDay> = emptyList(),
        daysToLog: List<CycleDay> = emptyList(),
        hasValidSensiplanData: Boolean = false,
        expected: String,
        verdict: (ScenarioObservation) -> Pair<String, String> = { "CHECK" to "" },
    ): ScenarioObservation = runBlocking {
        val dir = tempFolder.newFolder(id.replace(Regex("[^a-zA-Z0-9_-]"), "_"))
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)
            val initialDays = (onboardingDays + daysToLog)
                .associateBy { it.date }
                .values
                .filter { it.hasData() }
                .map { it.copy(cycleDayNumber = null) }
                .sortedBy { it.date }
            if (onboardingDays.isNotEmpty() || daysToLog.isNotEmpty()) {
                prefs.saveLoggedCycleDays(initialDays)
            }
            if (profile.onboardingCompleted) {
                prefs.completeOnboarding(
                    lastPeriodDate = requireNotNull(profile.lastPeriodDate),
                    avgCycleLength = profile.averageCycleLength,
                    avgPeriodLength = profile.averagePeriodLength,
                    birthDate = profile.birthDate,
                    heightCm = profile.heightCm,
                    weightKg = profile.weightKg,
                    lastPeriodDailyScores = profile.lastPeriodDailyScores,
                    priorCycleLengths = profile.priorCycleLengths,
                    typicalOvulationDay = profile.typicalOvulationDay,
                    typicalLutealLength = profile.typicalLutealLength,
                    reproductiveCategory = profile.reproductiveCategory,
                    numberOfPregnancies = profile.numberOfPregnancies,
                    livingChildren = profile.livingChildren,
                    breastfeeding = profile.breastfeeding,
                    tracksPeakDays = profile.tracksPeakDays,
                )
            }
            if (profile.nfpMethod != "Symptothermal") {
                prefs.updateNfpMethod(profile.nfpMethod)
            }

            val repo = UserCycleRepository(prefs, engine)
            repo.updates.first()

            val storedProfile = prefs.userProfile.first()
            val currentCycleDay = repo.getCurrentCycleDayNumber()
            val currentCycleLength = repo.getCurrentCycleLength()
            val progress = repo.getCycleProgress()
            val fertility = repo.getFertilityStatus()
            val predictedBleeding = repo.getPredictedBleedingDays()
            val logged = repo.getLoggedDays()
            val stats = repo.getCycleStats()

            // Mirror UserCycleRepository.buildSnapshot (UserCycleRepository.kt:73-90) because
            // CycleRepository hides predictedOvulationDay, ovulationSource, and lengthSource.
            val starts = CycleHistory.periodStarts(logged, storedProfile.lastPeriodDate, today)
            val cycles = CycleHistory.completedCycles(starts, storedProfile.priorCycleLengths, storedProfile.lastPeriodDate)
            val prediction = engine.predict(
                profile = storedProfile,
                loggedDays = logged,
                cycleStart = starts.lastOrNull(),
                today = today,
                history = cycles.map { it.length },
                periodStarts = starts,
            )

            // Hard sanity invariants
            if (currentCycleDay != null) {
                assertTrue("$id: cycle day must be >= 1, was $currentCycleDay", currentCycleDay >= 1)
            }
            logged.forEach { day ->
                day.cycleDayNumber?.let {
                    assertTrue("$id: logged day ${day.date} had cycleDayNumber=$it", it >= 1)
                }
            }
            val nextPeriod = fertility.predictedNextPeriod
            if (nextPeriod != null && nextPeriod.isBefore(today)) {
                assertTrue(
                    "$id: predictedNextPeriod ($nextPeriod) is before today ($today) without negative daysUntilNextPeriod (${fertility.daysUntilNextPeriod})",
                    (fertility.daysUntilNextPeriod ?: 0) < 0,
                )
            }
            if (!hasValidSensiplanData) {
                assertNotEquals(
                    "$id: must never mark INFERTILE from calendar maths alone",
                    FertilityLevel.INFERTILE,
                    fertility.status,
                )
            }

            val draft = ScenarioObservation(
                id = id,
                title = title,
                inputSummary = inputSummary,
                currentCycleDay = currentCycleDay,
                currentCycleLength = currentCycleLength,
                cycleProgress = progress,
                fertility = fertility,
                predictedBleedingDays = predictedBleeding,
                prediction = prediction,
                stats = stats,
                expected = expected,
                verdict = "",
            )
            val (v, notes) = verdict(draft)
            draft.copy(verdict = v, notes = notes).also { observations += it }
        } finally {
            dataStoreScope.cancel()
        }
    }

    private fun periodDays(start: LocalDate, length: Int = 5): List<CycleDay> =
        (0 until length).map { offset ->
            val intensity = when {
                offset == 0 -> BleedingIntensity.MEDIUM
                offset == 1 -> BleedingIntensity.HEAVY
                offset < length - 2 -> BleedingIntensity.MEDIUM
                offset == length - 2 -> BleedingIntensity.LIGHT
                else -> BleedingIntensity.SPOTTING
            }
            CycleDay(date = start.plusDays(offset.toLong()), bleeding = intensity)
        }

    private fun periodsFromLengths(
        firstStart: LocalDate,
        completedLengths: List<Int>,
        periodLength: Int = 5,
        includeCurrentPeriod: Boolean = true,
    ): List<CycleDay> {
        val starts = mutableListOf(firstStart)
        var cur = firstStart
        for (len in completedLengths) {
            cur = cur.plusDays(len.toLong())
            starts += cur
        }
        val toLog = if (includeCurrentPeriod) starts else starts.dropLast(1)
        return toLog.flatMap { periodDays(it, periodLength) }
    }

    private fun symptoCycleDays(
        start: LocalDate,
        totalDays: Int,
        ovulationDay: Int,
        periodLength: Int = 5,
        flatTemps: Boolean = false,
        excludedSpikeDay: Int? = null,
        noisy: Boolean = false,
    ): List<CycleDay> {
        val lowJitter = listOf(36.42, 36.35, 36.45, 36.38, 36.44, 36.32, 36.40, 36.43, 36.39)
        return (1..totalDays).map { day ->
            val date = start.plusDays(day - 1L)
            val bleeding = if (day <= periodLength) periodDays(start, periodLength)[day - 1].bleeding else null
            val temp = when {
                day <= periodLength -> null
                flatTemps -> 36.40
                excludedSpikeDay != null && day == excludedSpikeDay -> 37.90
                day <= ovulationDay -> if (noisy) lowJitter[(day - periodLength - 1) % lowJitter.size] else 36.40
                else -> 36.75 + ((day - ovulationDay - 1) % 3) * 0.05
            }
            val mucus = when {
                day <= periodLength -> null
                flatTemps && day in 12..14 -> MucusQuality.MOIST
                flatTemps -> MucusQuality.DRY
                day in (ovulationDay - 1)..ovulationDay -> MucusQuality.EGG_WHITE
                day == ovulationDay - 2 -> MucusQuality.CREAMY
                day == ovulationDay - 3 -> MucusQuality.MOIST
                else -> MucusQuality.DRY
            }
            CycleDay(
                date = date,
                bleeding = bleeding,
                temperature = temp,
                temperatureExcluded = excludedSpikeDay != null && day == excludedSpikeDay,
                mucus = mucus,
            )
        }
    }

    @Test
    fun scenario01_regular28DayCycles() {
        val firstStart = today.minusDays(181) // 6 * 28 = 168; current start = today - 13 -> CD 14
        val days = periodsFromLengths(firstStart, List(6) { 28 }, periodLength = 5)
        runScenario(
            id = "01",
            title = "Regular 28d cycles, 5d periods, 6 cycles logged",
            inputSummary = "6 completed 28d cycles, 5d periods, today = CD 14 of cycle 7",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = firstStart,
                averageCycleLength = 28,
                averagePeriodLength = 5,
                lastPeriodDailyScores = listOf(3, 4, 3, 2, 1),
            ),
            daysToLog = days,
            expected = "CD 14/28, next period in 15d (CD 29), ov ~day 14, fertile/unknown without signs, stats avg 28.0 (6 cycles, period 5.0)",
        ) { obs ->
            val ok = obs.currentCycleDay == 14 &&
                obs.currentCycleLength == 28 &&
                obs.prediction?.predictedOvulationDay == 14 &&
                obs.stats?.averageCycleLength == 28.0 &&
                obs.stats.numberOfCycles == 6
            (if (ok) "PASS" else "WRONG") to "Stats period=${obs.stats?.averagePeriodLength}"
        }
    }

    @Test
    fun scenario02_regular32DayCyclesOnboarding28() {
        // 2a: after 2 completed 32d cycles (XGBoost phase)
        val first2 = today.minusDays(73) // 32 + 32 = 64; today = CD 10
        runScenario(
            id = "02a",
            title = "Regular 32d cycles (onboarding 28) - 2 cycles logged (model)",
            inputSummary = "Onboarding avg=28; 2 completed 32d cycles, today = CD 10 of cycle 3",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first2,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = periodsFromLengths(first2, listOf(32, 32), 5),
            expected = "CD 10/32, next period in 23d (cycle 32d), ov ~day 18, stats avg 32.0 (2 cycles)",
        ) { obs ->
            val verdict = if (obs.currentCycleLength in 31..33) "PASS" else "QUESTIONABLE"
            verdict to "Model predicts ${obs.currentCycleLength}d (source=${obs.prediction?.lengthSource}), ov=${obs.prediction?.predictedOvulationDay} (${obs.prediction?.ovulationSource})"
        }

        // 2b: after 4 completed 32d cycles (personal mean phase)
        val first4 = today.minusDays(137) // 4 * 32 = 128; today = CD 10
        runScenario(
            id = "02b",
            title = "Regular 32d cycles (onboarding 28) - 4 cycles logged (mean)",
            inputSummary = "Onboarding avg=28; 4 completed 32d cycles, today = CD 10 of cycle 5",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first4,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = periodsFromLengths(first4, listOf(32, 32, 32, 32), 5),
            expected = "CD 10/32, next period in 23d, ov ~day 18, stats avg 32.0 (4 cycles)",
        ) { obs ->
            val ok = obs.currentCycleLength == 32 && obs.prediction?.predictedOvulationDay == 18
            (if (ok) "PASS" else "WRONG") to "Overrides onboarding 28 once >=3 logged cycles exist"
        }
    }

    @Test
    fun scenario03_shortCycles22To24Days() {
        val first2 = today.minusDays(54) // 23 + 22 = 45; CD 10
        runScenario(
            id = "03a",
            title = "Short cycles (23, 22) - 2 cycles logged (model)",
            inputSummary = "Onboarding avg=23; 2 completed cycles [23, 22], 4d periods, today = CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first2,
                averageCycleLength = 23,
                averagePeriodLength = 4,
            ),
            daysToLog = periodsFromLengths(first2, listOf(23, 22), 4),
            expected = "CD 10/~23, next period in ~14d, ov ~day 9",
        ) { obs ->
            val verdict = if (obs.currentCycleLength in 21..25) "PASS" else "WRONG"
            verdict to "Model predicts ${obs.currentCycleLength}d (ov=${obs.prediction?.predictedOvulationDay}) vs actual 22-23d"
        }

        val lengths = listOf(23, 22, 24, 23, 22) // sum = 114; CD 10
        val first5 = today.minusDays(123)
        runScenario(
            id = "03b",
            title = "Short cycles 22-24d - 5 cycles logged (mean)",
            inputSummary = "Onboarding avg=23; 5 completed cycles [23,22,24,23,22], 4d periods, today = CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first5,
                averageCycleLength = 23,
                averagePeriodLength = 4,
            ),
            daysToLog = periodsFromLengths(first5, lengths, 4),
            expected = "CD 10/23, next period in 14d, ov ~day 9, stats avg 22.8, min 22, max 24",
        ) { obs ->
            val ok = obs.currentCycleLength == 23 && obs.prediction?.predictedOvulationDay == 9
            (if (ok) "PASS" else "WRONG") to "Mean=${obs.stats?.averageCycleLength}, SD=${obs.stats?.standardDeviation}"
        }
    }

    @Test
    fun scenario04_irregularPcosLike() {
        val lengths = listOf(31, 45, 38, 60, 35) // sum = 209; CD 20
        val first = today.minusDays(228)
        runScenario(
            id = "04",
            title = "Irregular PCOS-like cycles (31, 45, 38, 60, 35)",
            inputSummary = "5 completed cycles [31,45,38,60,35], 5d periods, today = CD 20 of cycle 6",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 40,
                averagePeriodLength = 5,
            ),
            daysToLog = periodsFromLengths(first, lengths, 5),
            expected = "CD 20/~42 with wide uncertainty/range (31-60d), no false precision, stats SD ~11.4",
        ) { obs ->
            "QUESTIONABLE" to "Point prediction ${obs.currentCycleLength}d (ov=${obs.prediction?.predictedOvulationDay}) shown with no uncertainty range despite SD=${obs.stats?.standardDeviation}d"
        }
    }

    @Test
    fun scenario05_brandNewUserOnboardingOnly() {
        val lastPeriod = today.minusDays(9) // CD 10
        val onboardingBleeding = periodDays(lastPeriod, 5)
        runScenario(
            id = "05a",
            title = "Brand-new user (OnboardingViewModel flow, nothing else logged)",
            inputSummary = "Onboarded with lastPeriod=today-9, avgCycle=28, scores=[3,4,3,2,1], no subsequent logs",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = lastPeriod,
                averageCycleLength = 28,
                averagePeriodLength = 5,
                lastPeriodDailyScores = listOf(3, 4, 3, 2, 1),
            ),
            onboardingDays = onboardingBleeding,
            expected = "CD 10/28, next period in 19d, 5 predicted days, ov day 14 (LUTEAL_ESTIMATE), Phase 2 fertile, stats null",
        ) { obs ->
            val ok = obs.currentCycleDay == 10 &&
                obs.currentCycleLength == 28 &&
                obs.fertility.daysUntilNextPeriod == 19 &&
                obs.predictedBleedingDays.size == 5 &&
                obs.stats == null
            (if (ok) "PASS" else "WRONG") to "Clean baseline from onboarding; stats=null as expected"
        }

        runScenario(
            id = "05b",
            title = "Brand-new user (only completeOnboarding, no loggedCycleDays)",
            inputSummary = "Only UserProfile set (lastPeriod=today-9, avgCycle=28, avgPeriod=5), loggedCycleDays=null",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = lastPeriod,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            expected = "CD 10/28, next period in 19d, 5 predicted days, stats null",
        ) { obs ->
            val ok = obs.currentCycleDay == 10 &&
                obs.currentCycleLength == 28 &&
                obs.fertility.daysUntilNextPeriod == 19 &&
                obs.predictedBleedingDays.size == 5
            (if (ok) "PASS" else "WRONG") to "Fallback buildOnboardingBleedingDays populated 5 MEDIUM days"
        }
    }

    @Test
    fun scenario06_wrongOnboardingThenThreeDisagreeingCycles() {
        val first = today.minusDays(114) // 35 + 36 + 34 = 105; CD 10
        val realLengths = listOf(35, 36, 34)
        val realDays = periodsFromLengths(first, realLengths, periodLength = 3)

        // 6a: wrong avgCycleLength, avgPeriodLength, and typicalOvulationDay (no priorCycleLengths)
        runScenario(
            id = "06a",
            title = "Onboarding avg/ovulation wrong, then 3 real cycles [35, 36, 34]",
            inputSummary = "Onboarding avgCycle=28, avgPeriod=7, typicalOvDay=14; then 3 logged 3d-period cycles [35,36,34], today=CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 7,
                typicalOvulationDay = 14,
            ),
            daysToLog = realDays,
            expected = "Cycle length ~35d, period length 3d, ov ~day 21 (35-14), onboarding 28/7/14 overridden",
        ) { obs ->
            val verdict = if (obs.prediction?.predictedOvulationDay != 21) "WRONG" else "PASS"
            verdict to "Length=${obs.currentCycleLength}d, predPeriod=${obs.predictedBleedingDays.size}d, BUT ov=${obs.prediction?.predictedOvulationDay} (${obs.prediction?.ovulationSource}) stays pinned to wrong onboarding typicalOvulationDay=14"
        }

        // 6b: wrong priorCycleLengths [28, 28] entered at onboarding too
        runScenario(
            id = "06b",
            title = "Onboarding priorCycleLengths=[28,28] wrong, then 3 real cycles [35,36,34]",
            inputSummary = "Onboarding avgCycle=28, prior=[28,28], avgPeriod=7; then 3 logged cycles [35,36,34], today=CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 7,
                priorCycleLengths = listOf(28, 28),
            ),
            daysToLog = realDays,
            expected = "Weight or down-rank setup priorCycleLengths once 3 real cycles exist (or allow editing them)",
        ) { obs ->
            val verdict = if (obs.currentCycleLength != 35) "QUESTIONABLE" else "PASS"
            verdict to "Predicted=${obs.currentCycleLength}d, stats avg=${obs.stats?.averageCycleLength} across ${obs.stats?.numberOfCycles} cycles (2 uneditable enteredAtSetup 28d cycles never expire or down-weight)"
        }
    }

    @Test
    fun scenario07_forgotToLogOnePeriod() {
        val first = today.minusDays(177) // 28+28+56+28+28 = 168; CD 10
        val days = periodsFromLengths(first, listOf(28, 28, 56, 28, 28), 5)
        runScenario(
            id = "07",
            title = "Forgot to log one period (56d gap in middle)",
            inputSummary = "Cycles [28, 28, 56, 28, 28] where 56d is one missed log, today = CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = days,
            expected = "Recognize 56d (~2x28) as likely missed log or robustly predict ~28d; not shift all future predictions to 34d",
        ) { obs ->
            val verdict = if (obs.currentCycleLength >= 32) "WRONG" else "PASS"
            verdict to "56d cycle drags mean to ${obs.stats?.averageCycleLength}d -> predicts ${obs.currentCycleLength}d (+6d late!), ov=${obs.prediction?.predictedOvulationDay}, SD=${obs.stats?.standardDeviation}"
        }
    }

    @Test
    fun scenario08_singleSpottingDayMidCycle() {
        val first = today.minusDays(102) // 3*28=84; current start = today-18 -> CD 19
        val baseDays = periodsFromLengths(first, listOf(28, 28, 28), 5)
        val midCycleDate = today.minusDays(5) // CD 14

        runScenario(
            id = "08a",
            title = "Single SPOTTING day mid-cycle (CD 14)",
            inputSummary = "3x28d baseline, CD 19 today, BleedingIntensity.SPOTTING logged on CD 14",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = baseDays + CycleDay(date = midCycleDate, bleeding = BleedingIntensity.SPOTTING),
            expected = "Stay on CD 19 of 28d cycle; spotting does not start a new cycle",
        ) { obs ->
            val ok = obs.currentCycleDay == 19 && obs.stats?.numberOfCycles == 3
            (if (ok) "PASS" else "WRONG") to "SPOTTING ignored for period starts; CD=${obs.currentCycleDay}, cycles=${obs.stats?.numberOfCycles}"
        }

        runScenario(
            id = "08b",
            title = "Single LIGHT bleeding day mid-cycle (CD 14)",
            inputSummary = "3x28d baseline, CD 19 today, BleedingIntensity.LIGHT logged on CD 14",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = baseDays + CycleDay(date = midCycleDate, bleeding = BleedingIntensity.LIGHT),
            expected = "Single light day mid-cycle should not create a 13d cycle and reset CD to 6",
        ) { obs ->
            val verdict = if (obs.currentCycleDay != 19) "WRONG" else "PASS"
            verdict to "LIGHT day on CD 14 starts a new cycle! CD=${obs.currentCycleDay}, stats=${obs.stats?.cycleLengths}, predicts ${obs.currentCycleLength}d"
        }
    }

    @Test
    fun scenario09_dryDaysInPeriod() {
        val first = today.minusDays(93) // 3*28=84; current start = today-9 -> CD 10
        val currentStart = today.minusDays(9)
        val basePast = periodsFromLengths(first, listOf(28, 28, 28), 5, includeCurrentPeriod = false)

        val oneDryDay = listOf(0L, 1L, 3L, 4L).map {
            CycleDay(date = currentStart.plusDays(it), bleeding = BleedingIntensity.MEDIUM)
        }
        runScenario(
            id = "09a",
            title = "Period with 1 dry day in middle (days 1,2,_,4,5)",
            inputSummary = "3x28d baseline, current period on days 1,2,4,5 (day 3 dry), today = CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = basePast + oneDryDay,
            expected = "Stay one period starting CD 1 (today=CD 10), 3 completed cycles",
        ) { obs ->
            val ok = obs.currentCycleDay == 10 && obs.stats?.numberOfCycles == 3
            (if (ok) "PASS" else "WRONG") to "One dry day bridged properly; CD=${obs.currentCycleDay}, avgPeriod=${obs.stats?.averagePeriodLength}"
        }

        val twoDryDays = listOf(0L, 1L, 4L, 5L).map {
            CycleDay(date = currentStart.plusDays(it), bleeding = BleedingIntensity.MEDIUM)
        }
        runScenario(
            id = "09b",
            title = "Period with 2 dry days in middle (days 1,2,_,_,5,6)",
            inputSummary = "3x28d baseline, current bleeding on days 1,2,5,6 (days 3-4 dry), today = CD 10",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = basePast + twoDryDays,
            expected = "At least guard against impossible 4-day completed cycles when splitting a period",
        ) { obs ->
            val hasFourDayCycle = obs.stats?.cycleLengths?.contains(4) == true
            val verdict = if (hasFourDayCycle) "QUESTIONABLE" else "PASS"
            verdict to "Split into 2 periods -> CD=${obs.currentCycleDay}, fabricated 4d cycle in stats=${obs.stats?.cycleLengths}, next pred=${obs.currentCycleLength}d"
        }
    }

    @Test
    fun scenario10_periodIsLate() {
        val first5 = today.minusDays(117) // 3*28=84; lastStart = today-33 -> CD 34 (+5d past 28)
        runScenario(
            id = "10a",
            title = "Period is 5 days late (CD 34 of 28d cycle)",
            inputSummary = "3x28d baseline, last period 33d ago, no bleeding logged, today = 5d past predicted date",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first5,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = periodsFromLengths(first5, listOf(28, 28, 28), 5),
            expected = "Home shows 5 days late; calendar should not highlight past non-bleeding days as predicted future period",
        ) { obs ->
            val pastCalendarDays = obs.predictedBleedingDays.count { it.isBefore(today) }
            val verdict = if (pastCalendarDays == obs.predictedBleedingDays.size) "WRONG" else "PASS"
            verdict to "Home says ${-(obs.fertility.daysUntilNextPeriod ?: 0)}d late, BUT all $pastCalendarDays/${obs.predictedBleedingDays.size} calendar predictedBleedingDays (${obs.predictedBleedingDays.firstOrNull()}..${obs.predictedBleedingDays.lastOrNull()}) are in the past"
        }

        val first12 = today.minusDays(124) // 3*28=84; lastStart = today-40 -> CD 41 (+12d past 28)
        runScenario(
            id = "10b",
            title = "Period is 12 days late (CD 41 of 28d cycle)",
            inputSummary = "3x28d baseline, last period 40d ago, no bleeding logged, today = 12d past predicted date",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first12,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = periodsFromLengths(first12, listOf(28, 28, 28), 5),
            expected = "Home shows 12 days late; calendar predicted days should shift or hide rather than sitting 2 weeks in the past",
        ) { obs ->
            val pastCalendarDays = obs.predictedBleedingDays.count { it.isBefore(today) }
            val verdict = if (pastCalendarDays == obs.predictedBleedingDays.size) "WRONG" else "PASS"
            verdict to "Home says ${-(obs.fertility.daysUntilNextPeriod ?: 0)}d late, progress=${obs.cycleProgress}; all $pastCalendarDays calendar predicted days sit in the past"
        }
    }

    @Test
    fun scenario11_loggingPeriodLateRetroactively() {
        val first = today.minusDays(115) // 3*28=84; prevStart = today-31; new period started today-3
        val pastPeriods = periodsFromLengths(first, listOf(28, 28, 28), 5)
        val retro4Days = periodDays(today.minusDays(3), 4)

        runScenario(
            id = "11a",
            title = "Retroactive 4d period logged (started 3 days back)",
            inputSummary = "3x28d baseline, prevStart=today-31, user logs bleeding for today-3..today",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = pastPeriods + retro4Days,
            expected = "CD 4, prev cycle closes at 28d (4 cycles in stats), next period = (today-3)+28 = today+25",
        ) { obs ->
            val ok = obs.currentCycleDay == 4 &&
                obs.stats?.numberOfCycles == 4 &&
                obs.fertility.predictedNextPeriod == today.plusDays(25)
            (if (ok) "PASS" else "WRONG") to "Recovers cleanly: CD=${obs.currentCycleDay}, cycles=${obs.stats?.numberOfCycles}, next=${obs.fertility.predictedNextPeriod}"
        }

        runScenario(
            id = "11b",
            title = "Retroactive start day only (today-3 only logged)",
            inputSummary = "3x28d baseline, prevStart=today-31, user logs only bleeding start on today-3",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = pastPeriods + CycleDay(date = today.minusDays(3), bleeding = BleedingIntensity.MEDIUM),
            expected = "CD 4, prev cycle closes at 28d; 1-day period should not drag avgPeriodLength down prematurely",
        ) { obs ->
            val verdict = if ((obs.stats?.averagePeriodLength ?: 5.0) < 4.5) "QUESTIONABLE" else "PASS"
            verdict to "CD=${obs.currentCycleDay}, next=${obs.fertility.predictedNextPeriod}, avgPeriodLength drops to ${obs.stats?.averagePeriodLength} (treats 1d log 3d ago as finished 1d period)"
        }
    }

    @Test
    fun scenario12_temperaturesAndMucusSensiplan() {
        // 12a: Clear Sensiplan shift (Cycle 1 = 28d shifted, Cycle 2 = CD 19, shifted on day 15, complete day 17)
        val first12a = today.minusDays(46) // Cycle 2 start = today-18 -> CD 19
        val days12a = symptoCycleDays(first12a, 28, ovulationDay = 14) +
            symptoCycleDays(first12a.plusDays(28), 19, ovulationDay = 14)
        runScenario(
            id = "12a",
            title = "Clear Sensiplan temp + mucus shift (CD 19)",
            inputSummary = "Cycle 1 (28d, ov=14) + Cycle 2 CD 1..19 (ov=14, high temps 36.75..36.85 days 15-19, EWCM day 13-14 then DRY)",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first12a,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = days12a,
            hasValidSensiplanData = true,
            expected = "Ov day 14 (MEASURED), Phase 3 INFERTILE (regular temp + mucus rule)",
        ) { obs ->
            val ok = obs.fertility.phase == 3 &&
                obs.fertility.status == FertilityLevel.INFERTILE &&
                obs.prediction?.predictedOvulationDay == 14 &&
                obs.prediction.ovulationSource.name == "MEASURED"
            (if (ok) "PASS" else "WRONG") to "Phase ${obs.fertility.phase} ${obs.fertility.status}, engine ov=${obs.prediction?.predictedOvulationDay} (${obs.prediction?.ovulationSource}) [not exposed to UI]"
        }

        // 12b: Flat temps (anovulatory)
        val first12b = today.minusDays(52) // Cycle 2 start = today-24 -> CD 25
        val days12b = symptoCycleDays(first12b, 28, ovulationDay = 14) +
            symptoCycleDays(first12b.plusDays(28), 25, ovulationDay = 14, flatTemps = true)
        runScenario(
            id = "12b",
            title = "Flat temperatures (anovulatory cycle, CD 25)",
            inputSummary = "Cycle 1 (28d, ov=14) + Cycle 2 CD 1..25 with flat 36.40C temps and patchy mucus",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first12b,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = days12b,
            hasValidSensiplanData = false,
            expected = "Phase 2 FERTILE (no shift detected); no post-ovulatory infertility",
        ) { obs ->
            val ok = obs.fertility.phase == 2 && obs.fertility.status == FertilityLevel.FERTILE
            (if (ok) "PASS" else "WRONG") to "Fertility=${obs.fertility.status} (correct), while prediction still estimates ov=${obs.prediction?.predictedOvulationDay} (${obs.prediction?.ovulationSource})"
        }

        // 12c: Noisy temps with one excluded fever spike on day 12
        val days12c = symptoCycleDays(first12a, 28, ovulationDay = 14) +
            symptoCycleDays(first12a.plusDays(28), 19, ovulationDay = 14, excludedSpikeDay = 12, noisy = true)
        runScenario(
            id = "12c",
            title = "Noisy temps with 1 excluded spike (37.9C on CD 12, CD 19)",
            inputSummary = "Cycle 1 (28d, ov=14) + Cycle 2 CD 1..19 noisy low temps + excluded 37.9C on CD 12 + shift day 15",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first12a,
                averageCycleLength = 28,
                averagePeriodLength = 5,
            ),
            daysToLog = days12c,
            hasValidSensiplanData = true,
            expected = "Excluded spike ignored; shift still detected -> ov day 14 (MEASURED), Phase 3 INFERTILE",
        ) { obs ->
            val ok = obs.fertility.phase == 3 &&
                obs.fertility.status == FertilityLevel.INFERTILE &&
                obs.prediction?.predictedOvulationDay == 14 &&
                obs.prediction.ovulationSource.name == "MEASURED"
            (if (ok) "PASS" else "WRONG") to "Phase ${obs.fertility.phase} ${obs.fertility.status}, ov=${obs.prediction?.predictedOvulationDay} (${obs.prediction?.ovulationSource})"
        }
    }

    @Test
    fun scenario13_postpartumLongGapThenResumption() {
        // 13a: During 120-day gap (day 119 after prior 28d cycles)
        val first13a = today.minusDays(175) // 28+28=56; lastStart = today-119 -> CD 120
        runScenario(
            id = "13a",
            title = "Postpartum/breastfeeding during 120d amenorrhea (CD 120)",
            inputSummary = "breastfeeding=true, prior [28,28], then 119d with no bleeding, today = CD 120",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first13a,
                averageCycleLength = 28,
                averagePeriodLength = 5,
                reproductiveCategory = 1,
                numberOfPregnancies = 1,
                livingChildren = 1,
                breastfeeding = true,
            ),
            daysToLog = periodsFromLengths(first13a, listOf(28, 28), 5),
            expected = "Should handle amenorrhea/breastfeeding gracefully without marking 90+ days late",
        ) { obs ->
            "QUESTIONABLE" to "Home shows ${-(obs.fertility.daysUntilNextPeriod ?: 0)} days late (CD 120 of ${obs.currentCycleLength}), calendar predicted days sit 3 months in the past"
        }

        // 13b: Cycles resume - 1 completed cycle (29d) after 120d gap (history=[120, 29])
        val first13b = today.minusDays(158) // 120 + 29 = 149; CD 10
        runScenario(
            id = "13b",
            title = "Postpartum 120d gap then 1 resumed 29d cycle (history=[120,29])",
            inputSummary = "breastfeeding=true, cycles [120, 29], today = CD 10 of resumed cycle 2",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first13b,
                averageCycleLength = 28,
                averagePeriodLength = 5,
                reproductiveCategory = 1,
                numberOfPregnancies = 1,
                livingChildren = 1,
                breastfeeding = true,
            ),
            daysToLog = periodsFromLengths(first13b, listOf(120, 29), 5),
            expected = "Prediction should reflect resumed ~29d cycle, not 120d amenorrhea gap",
        ) { obs ->
            val verdict = if (obs.currentCycleLength > 35) "WRONG" else "QUESTIONABLE"
            verdict to "Model predicts ${obs.currentCycleLength}d (source=${obs.prediction?.lengthSource}); stats avg=${obs.stats?.averageCycleLength}, SD=${obs.stats?.standardDeviation}"
        }

        // 13c: Cycles resume - 2 resumed cycles (29d, 28d) after 120d gap (history=[120, 29, 28])
        val first13c = today.minusDays(186) // 120 + 29 + 28 = 177; CD 10
        runScenario(
            id = "13c",
            title = "Postpartum 120d gap then 2 resumed cycles [120, 29, 28]",
            inputSummary = "breastfeeding=true, cycles [120, 29, 28], today = CD 10 of resumed cycle 3",
            profile = UserProfile(
                onboardingCompleted = true,
                lastPeriodDate = first13c,
                averageCycleLength = 28,
                averagePeriodLength = 5,
                reproductiveCategory = 1,
                numberOfPregnancies = 1,
                livingChildren = 1,
                breastfeeding = true,
            ),
            daysToLog = periodsFromLengths(first13c, listOf(120, 29, 28), 5),
            expected = "Prediction should track resumed 28-29d cycles (~29d), not average in the 120d gap",
        ) { obs ->
            val verdict = if (obs.currentCycleLength >= 40) "WRONG" else "PASS"
            verdict to "Personal mean (120+29+28)/3 = ${obs.stats?.averageCycleLength}d -> predicts ${obs.currentCycleLength}d, ov=${obs.prediction?.predictedOvulationDay}!"
        }
    }

    companion object {
        private val engine = TestModels.engine()
        private val observations = mutableListOf<ScenarioObservation>()

        @JvmStatic
        @AfterClass
        fun writeReport() {
            val buildDir = if (File("src/main").exists()) File("build") else File("android/app/build")
            val outFile = File(buildDir, "smoke/tracking-scenarios.md")
            outFile.parentFile?.mkdirs()

            val report = buildString {
                appendLine("# Solene Tracking Scenario Smoke Report")
                appendLine()
                appendLine("Generated on: ${LocalDate.now()}")
                appendLine()
                appendLine("| ID | Scenario | App Shows | Expected | Verdict |")
                appendLine("|---|---|---|---|---|")
                observations.sortedBy { it.id }.forEach { o ->
                    val statsText = o.stats?.let {
                        "n=${it.numberOfCycles}, avg=${it.averageCycleLength}, range=${it.minimumCycleLength}-${it.maximumCycleLength}, sd=${it.standardDeviation}, per=${it.averagePeriodLength}"
                    } ?: "none"
                    val calRange = if (o.predictedBleedingDays.isEmpty()) "none" else "${o.predictedBleedingDays.first()}..${o.predictedBleedingDays.last()} (${o.predictedBleedingDays.size}d)"
                    val ovText = o.prediction?.let { "CD ${it.predictedOvulationDay} (${it.ovulationSource})" } ?: "none"
                    val shows = "CD ${o.currentCycleDay}/${o.currentCycleLength}; next=${o.fertility.predictedNextPeriod} (d=${o.fertility.daysUntilNextPeriod}); cal=$calRange; ov=$ovText; P${o.fertility.phase} ${o.fertility.status}; stats=[$statsText]"
                    appendLine("| ${o.id} | ${o.title} | $shows | ${o.expected} | **${o.verdict}** |")
                }
                appendLine()
                appendLine("## Detailed Observations")
                appendLine()
                observations.sortedBy { it.id }.forEach { o ->
                    appendLine("### ${o.id}. ${o.title} [${o.verdict}]")
                    appendLine("- **Input**: ${o.inputSummary}")
                    appendLine("- **Current Cycle Day / Length**: ${o.currentCycleDay} / ${o.currentCycleLength} (progress=${o.cycleProgress})")
                    appendLine("- **Next Period**: ${o.fertility.predictedNextPeriod} (daysUntil=${o.fertility.daysUntilNextPeriod}, usedModel=${o.fertility.usedOnDeviceModel})")
                    appendLine("- **Calendar Predicted Bleeding Days**: ${o.predictedBleedingDays}")
                    appendLine("- **Prediction Engine (mirrored)**: cycleLength=${o.prediction?.predictedCycleLength} (${o.prediction?.lengthSource}), ovulationDay=${o.prediction?.predictedOvulationDay} (${o.prediction?.ovulationSource})")
                    appendLine("- **Fertility**: Phase ${o.fertility.phase}, ${o.fertility.status}, tracked=${o.fertility.fertilityTracked}, text=\"${o.fertility.statusText}\"")
                    appendLine("- **Stats**: ${o.stats}")
                    appendLine("- **Expected**: ${o.expected}")
                    if (o.notes.isNotBlank()) appendLine("- **Notes**: ${o.notes}")
                    appendLine()
                }
            }

            outFile.writeText(report)
            println(report)
            assertFalse("Smoke report must not be empty", report.isBlank())
        }
    }
}
