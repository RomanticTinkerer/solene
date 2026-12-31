package com.solene.app.smoke

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.rereadAfterWrites
import com.solene.app.data.insights.cycleChangeNotices
import com.solene.app.data.insights.findSymptomPatterns
import com.solene.app.data.insights.personalPmsLeadDays
import com.solene.app.R
import com.solene.app.data.insights.pmsWindowMessage
import com.solene.app.text.plural
import com.solene.app.text.text
import com.solene.app.data.prediction.PredictionSource
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.data.time.SoleneClock
import com.solene.app.domain.model.*
import com.solene.app.ui.settings.BackupParseResult
import com.solene.app.ui.settings.ReportLine
import com.solene.app.ui.settings.buildDoctorReport
import com.solene.app.ui.settings.pluralPhrase
import com.solene.app.ui.settings.rawPhrase
import com.solene.app.ui.settings.resPhrase
import com.solene.app.ui.settings.buildJsonExport
import com.solene.app.ui.settings.parseJsonBackup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * One user's life driven through the real repository, DataStore and pure logic on a fixed clock:
 * onboarding, four fully logged cycles, backup and restore, birth control, a pregnancy, the doctor report.
 */
class LifeScenarioSmokeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun closeStores() = scopes.forEach { it.cancel() }

    // Onboarding: last period S0, two prior cycles entered at setup. Then four logged cycles and today on CD 15.
    private val s0 = LocalDate.of(2026, 1, 5)
    private val lengths = listOf(28, 30, 27, 29)
    private val starts = lengths.runningFold(s0) { start, len -> start.plusDays(len.toLong()) } // S0..S4
    private val s4 = starts.last() // 2026-04-29, the current cycle
    private val today = s4.plusDays(14)
    private val setupLengths = listOf(29, 27)
    private val allLengths = setupLengths + lengths

    private val life: List<CycleDay> =
        lengths.indices.flatMap { cycleDays(starts[it], lengths[it], extras = it < 2) } +
            cycleDays(s4, 28, loggedUpTo = 15)

    @Test
    fun scenario1_onboardAndLogFourCycles() = runBlocking {
        val prefs = newPrefs("life")
        onboard(prefs)
        val repo = openRepo(prefs, today)
        life.forEach { repo.saveCycleDay(it) }
        awaitUntil("all ${life.size} days stored") { prefs.loggedCycleDays.first() == life }
        awaitUntil("snapshot has every day") { repo.getLoggedDays().map { it.copy(cycleDayNumber = null) } == life }

        // Every field survives the DataStore round trip, and days are numbered within their cycles.
        assertEquals(life, prefs.loggedCycleDays.first())
        val logged = repo.getLoggedDays()
        starts.forEach { assertEquals(1, logged.single { d -> d.date == it }.cycleDayNumber) }
        assertEquals(15, repo.getCurrentCycleDayNumber())
        assertEquals(15, repo.getTodayCycleDay()?.cycleDayNumber)

        val stats = repo.getCycleStats()!!
        assertEquals(allLengths, stats.cycleLengths)
        assertEquals(listOf(true, true, false, false, false, false), stats.cycles.map { it.enteredAtSetup })
        assertEquals(28.3, stats.averageCycleLength, 0.0)
        assertEquals(27, stats.minimumCycleLength)
        assertEquals(30, stats.maximumCycleLength)
        assertEquals(5.0, stats.averagePeriodLength)
        assertEquals(5, stats.lastPeriodLength)

        // Six completed cycles: recent median of 27,27,28,29,29,30 = 28.5, rounded to 29.
        val fertility = repo.getFertilityStatus()
        assertEquals(s4.plusDays(29), fertility.predictedNextPeriod)
        assertEquals(15, fertility.daysUntilNextPeriod)
        assertFalse(fertility.usedOnDeviceModel)
        assertEquals(29, repo.getCurrentCycleLength())
        assertEquals((0L until 5L).map { s4.plusDays(29 + it) }, repo.getPredictedBleedingDays())

        // LH positives on CD 13 and 14, no temperature shift yet: ovulation from the LH test, the day after the surge.
        val prediction = repo.getPredictionInternals()!!.prediction
        assertEquals(PredictionSource.LH_TEST, prediction.ovulationSource)
        assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        assertEquals(14, prediction.predictedOvulationDay)

        // Egg-white mucus, open cervix and no confirmed shift on CD 15: still fertile.
        assertTrue(fertility.fertilityTracked)
        assertEquals(2, fertility.phase)
        assertEquals(FertilityLevel.FERTILE, fertility.status)

        // Calendar: a finished, fully charted cycle runs 1 -> 2 -> 3. The first one has no earlier
        // temperature shift to lean on, so like drip it gets no infertile days before ovulation. Its period
        // days stay unmarked, because they lie outside the estimated fertile days.
        for (i in lengths.indices) {
            val phases = cyclePhases(repo, starts[i], lengths[i])
            val expected = if (i == 0) listOf(null, 2, 3) else listOf(1, 2, 3)
            assertEquals("cycle ${starts[i]} phases $phases", expected, phases.distinct())
            assertEquals("cycle ${starts[i]} ovulation day", 2, phases[lengths[i] - 14 - 1])
        }
        val may = repo.getFertilityPhasesForMonth(2026, 5)
        assertTrue(may.keys.all { !it.isAfter(today) })
        assertEquals(today, may.keys.max())

        // PMS logged on the last 3 days of each logged cycle.
        val lead = personalPmsLeadDays(repo.getLoggedDays(), stats.cycles)
        assertEquals(3, lead)
        val next = fertility.predictedNextPeriod!!
        assertNull(pmsWindowMessage(today, next, lead))
        assertEquals(text(R.string.insight_pms_around, LocalDate.of(next.year, 5, 25)), pmsWindowMessage(next.minusDays(5), next, lead))
        assertEquals(
            plural(R.plurals.insight_pms_lead, 3, 3),
            pmsWindowMessage(next.minusDays(2), next, lead),
        )

        // Insomnia and the CD 8 moods were only logged in 2 of 4 cycles, so they are not patterns.
        assertEquals(
            listOf(
                text(R.string.insight_pattern, "Anxious", text(R.string.insight_day_span_before, 1, 3), 4, 4),
                text(R.string.insight_pattern, "Bloating", text(R.string.insight_day_span_before, 1, 3), 4, 4),
                text(R.string.insight_pattern, "Cramps", text(R.string.insight_during_span, 1, 2), 4, 4),
                text(R.string.insight_pattern, "Irritable", text(R.string.insight_day_span_before, 1, 3), 4, 4),
            ),
            findSymptomPatterns(repo.getLoggedDays(), stats.cycles).map { it.text },
        )

        // Regular cycles and 5-day periods: nothing to flag.
        assertEquals(emptyList<String>(), cycleChangeNotices(stats.cycleLengths, stats.lastPeriodLength, 14))
        assertEquals(listOf("work trip"), repo.getUsedTags())
    }

    @Test
    fun scenario2_exportThenRestoreOnFreshStoreGivesSameData() = runBlocking {
        val prefs = livedPrefs("original")
        prefs.startPregnancy(LocalDate.of(2024, 3, 1), LocalDate.of(2024, 12, 6))
        prefs.endPregnancy(LocalDate.of(2024, 11, 28), hideAfterEnd = false)
        val repo = openRepo(prefs, today)
        val before = observe(repo)
        val pregnancies = prefs.userProfile.first().pregnancyRecords
        assertEquals(1, pregnancies.size)

        val json = buildJsonExport(repo.getLoggedDays(), pregnancies, today, "test")

        // New phone: same onboarding answers, then restore the way SettingsViewModel.confirmBackupRestore does.
        val freshPrefs = newPrefs("restored")
        onboard(freshPrefs)
        val freshRepo = openRepo(freshPrefs, today)
        val backup = parseJsonBackup(json) as BackupParseResult.Success
        freshPrefs.restorePregnancyData(backup.pregnancies, backup.contractionSessions, backup.kickSessions)
        assertEquals(life.size, freshRepo.restoreCycleDays(backup.days))

        assertEquals(prefs.loggedCycleDays.first(), freshPrefs.loggedCycleDays.first())
        assertEquals(life, freshPrefs.loggedCycleDays.first())
        assertEquals(pregnancies, freshPrefs.userProfile.first().pregnancyRecords)
        assertEquals(before, observe(freshRepo))
    }

    @Test
    fun scenario3_hormonalBirthControlOnAndOff() = runBlocking {
        val prefs = livedPrefs("birth_control")
        val repo = openRepo(prefs, today)
        val before = observe(repo)
        assertTrue(before.phases.values.any { it.isNotEmpty() })

        prefs.updateHormonalBirthControl(true)
        awaitUntil("birth control on") { repo.getFertilityStatus().pausedForBirthControl }
        val on = repo.getFertilityStatus()
        assertFalse(on.fertilityTracked)
        assertEquals(0, on.phase)
        assertEquals(FertilityLevel.UNKNOWN, on.status)
        assertEquals(before.fertility.predictedNextPeriod, on.predictedNextPeriod)
        assertEquals(before.fertility.daysUntilNextPeriod, on.daysUntilNextPeriod)
        assertEquals(before.predictedBleeding, repo.getPredictedBleedingDays())
        assertEquals(before.stats, repo.getCycleStats())
        (1..5).forEach { assertEquals(emptyMap<LocalDate, Int>(), repo.getFertilityPhasesForMonth(2026, it)) }

        prefs.updateHormonalBirthControl(false)
        awaitUntil("birth control off") { !repo.getFertilityStatus().pausedForBirthControl }
        assertEquals(before, observe(repo))
    }

    @Test
    fun scenario4_pregnancyPausesThenCyclesResumeWithoutGiantCycle() = runBlocking {
        val prefs = livedPrefs("pregnancy")
        val statsBefore = openRepo(prefs, today).getCycleStats()

        // Positive test 35 days into the current cycle, pregnancy dated from its first day.
        val positiveDay = s4.plusDays(35)
        val pregnant = openRepo(prefs, positiveDay)
        pregnant.saveCycleDay(CycleDay(positiveDay, pregnancyTest = TestResult.POSITIVE))
        prefs.startPregnancy(lastPeriodDate = s4, dueDate = s4.plusDays(280))
        awaitUntil("pregnancy active") { pregnant.getActivePregnancy() != null && pregnant.getCycleDay(positiveDay)?.pregnancyTest != null }

        val paused = pregnant.getFertilityStatus()
        assertEquals(text(R.string.preg_predictions_paused), paused.statusText)
        assertNull(paused.predictedNextPeriod)
        assertNull(paused.daysUntilNextPeriod)
        assertFalse(paused.fertilityTracked)
        assertEquals(emptyList<LocalDate>(), pregnant.getPredictedBleedingDays())
        assertNull(pregnant.getCurrentCycleDayNumber())
        assertNull(pregnant.getPredictionInternals())
        assertNull(pregnant.getCycleDay(positiveDay)?.cycleDayNumber)
        assertEquals(statsBefore, pregnant.getCycleStats())
        // The cycle that became the pregnancy gets no fertility phases; the one before keeps them.
        val april = pregnant.getFertilityPhasesForMonth(2026, 4)
        assertTrue(april.keys.all { it.isBefore(s4) })
        assertTrue(april.containsKey(s4.minusDays(1)))
        assertEquals(emptyMap<LocalDate, Int>(), pregnant.getFertilityPhasesForMonth(2026, 5))
        // Stats and Home hide patterns, cycle changes and the PMS window on getActivePregnancy() alone.
        assertNotNull(pregnant.getActivePregnancy())
        assertNull(pmsWindowMessage(positiveDay, s4.plusDays(29), 3, isPregnant = true))
        assertEquals(emptyList<String>(), cycleChangeNotices(statsBefore!!.cycleLengths, statsBefore.lastPeriodLength, null))

        // Pregnancy ends; until the next period there is nothing to predict.
        val ended = s4.plusDays(63)
        prefs.endPregnancy(ended, hideAfterEnd = false, outcome = "loss")
        val awaiting = openRepo(prefs, ended.plusDays(17))
        assertTrue(awaiting.isAwaitingPostPregnancyPeriod())
        assertEquals(text(R.string.preg_log_next_period), awaiting.getFertilityStatus().statusText)
        assertNull(awaiting.getFertilityStatus().predictedNextPeriod)
        assertEquals(statsBefore, awaiting.getCycleStats())

        // First period after the pregnancy: tracking resumes, and S4 -> this period (95 days) is not a cycle.
        val p = s4.plusDays(95)
        val resumed = openRepo(prefs, p.plusDays(5))
        periodDays(p).forEach { resumed.saveCycleDay(it) }
        awaitUntil("post-pregnancy period") { resumed.getCurrentCycleDayNumber() == 6 && resumed.getLoggedDays().any { it.date == p.plusDays(4) } }
        assertFalse(resumed.isAwaitingPostPregnancyPeriod())
        assertEquals(allLengths, resumed.getCycleStats()?.cycleLengths)
        assertEquals(p.plusDays(29), resumed.getFertilityStatus().predictedNextPeriod)
        assertTrue(resumed.getFertilityStatus().fertilityTracked)
        val resumedStats = resumed.getCycleStats()!!
        assertEquals(emptyList<String>(), cycleChangeNotices(resumedStats.cycleLengths, resumedStats.lastPeriodLength, 5))
        assertNull(resumed.getCycleDay(positiveDay)?.cycleDayNumber)

        // The next period closes a normal 28-day cycle, which joins the history.
        val p2 = p.plusDays(28)
        val later = openRepo(prefs, p2.plusDays(3))
        periodDays(p2).take(3).forEach { later.saveCycleDay(it) }
        awaitUntil("second post-pregnancy cycle") { later.getCycleStats()?.cycleLengths == allLengths + 28 }
        assertEquals(4, later.getCurrentCycleDayNumber())
    }

    @Test
    fun scenario5_doctorReportOverTheLoggedLifeWhenPeriodIsLate() = runBlocking {
        val prefs = livedPrefs("report")
        val lateDay = s4.plusDays(33) // predicted S4 + 29, no new period logged
        val repo = openRepo(prefs, lateDay)
        val fertility = repo.getFertilityStatus()
        assertEquals(-4, fertility.daysUntilNextPeriod)
        val lines = buildDoctorReport(
            days = repo.getLoggedDays(),
            cycles = repo.getCycleStats()?.cycles.orEmpty(),
            from = lateDay.minusMonths(6),
            today = lateDay,
            nextPeriod = fertility.predictedNextPeriod,
            periodStarts = repo.getPeriodStarts(),
        )
        val texts = lines.filterIsInstance<ReportLine.Text>().map { it.text }

        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_cycle)), lines.first())
        assertTrue(texts.contains(resPhrase(R.string.settings_report_range, "Dec 1, 2025", "Jun 1, 2026")))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_finished_cycles, 4)))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_avg_cycle, "28.5", 27, 30)))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_avg_period, "5")))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_last_period, "Apr 29, 2026")))
        assertTrue(texts.contains(pluralPhrase(R.plurals.settings_report_next_late, 4, "May 28, 2026", 4)))

        // Setup cycles (one starts Dec 9, 2025, inside the range) are counted back, not logged, so they are left out.
        val rows = lines.filterIsInstance<ReportLine.Row>()
        fun days(n: Int) = pluralPhrase(R.plurals.settings_day_count, n, n)
        assertEquals(
            listOf(
                listOf(
                    resPhrase(R.string.settings_report_col_start),
                    resPhrase(R.string.settings_report_col_cycle),
                    resPhrase(R.string.settings_report_col_period),
                    resPhrase(R.string.settings_report_col_flow),
                ),
                listOf(rawPhrase("Jan 5, 2026"), days(28), days(5), rawPhrase("Heavy")),
                listOf(rawPhrase("Feb 2, 2026"), days(30), days(5), rawPhrase("Heavy")),
                listOf(rawPhrase("Mar 4, 2026"), days(27), days(5), rawPhrase("Heavy")),
                listOf(rawPhrase("Mar 31, 2026"), days(29), days(5), rawPhrase("Heavy")),
            ),
            rows.map { it.cells },
        )
        assertTrue(rows.first().header)

        assertTrue(texts.contains(pluralPhrase(R.plurals.settings_report_named_days, 10, "Cramps", 10)))
        assertTrue(texts.contains(pluralPhrase(R.plurals.settings_report_named_days, 5, "Pain relief", 5)))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_pregnancy_test, "Mar 30, 2026", "negative")))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_ovulation_test, "May 11, 2026", "positive")))
        assertTrue(texts.contains(resPhrase(R.string.settings_report_note, "Jan 5, 2026", "Heavy start, \"ok\" by noon...")))
    }

    // --- the user's life ---

    private fun periodDays(start: LocalDate) = flow.mapIndexed { i, b -> CycleDay(start.plusDays(i.toLong()), bleeding = b) }

    /** A fully charted cycle; ovulation on CD (length - 14), PMS on its last 3 days when finished. */
    private fun cycleDays(start: LocalDate, length: Int, extras: Boolean = false, loggedUpTo: Int = length): List<CycleDay> {
        val ov = length - 14
        return (1..loggedUpTo).map { cd ->
            val pms = loggedUpTo == length && cd > length - 3
            CycleDay(
                date = start.plusDays(cd - 1L),
                bleeding = flow.getOrNull(cd - 1),
                periodProducts = when (cd) {
                    1, 2 -> listOf(PeriodProduct.PAD, PeriodProduct.TAMPON)
                    3 -> listOf(PeriodProduct.CUP)
                    4, 5 -> listOf(PeriodProduct.LINER)
                    else -> emptyList()
                },
                temperature = when {
                    cd <= 5 -> null
                    cd <= ov -> 36.40 + (cd % 3) * 0.02
                    else -> 36.80 + (cd % 2) * 0.05
                },
                temperatureExcluded = false,
                mucus = when {
                    cd <= 5 -> null
                    cd == ov - 1 || cd == ov -> MucusQuality.EGG_WHITE
                    cd == ov - 2 -> MucusQuality.CREAMY
                    cd == ov - 3 -> MucusQuality.MOIST
                    else -> MucusQuality.DRY
                },
                cervix = when {
                    cd <= 5 -> null
                    cd in ov - 2..ov -> CervixState(CervixOpening.OPEN, CervixFirmness.SOFT, CervixPosition.HIGH)
                    else -> CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM, CervixPosition.LOW)
                },
                moods = when {
                    pms -> listOf(Mood.IRRITABLE, Mood.ANXIOUS)
                    extras && cd == 8 -> listOf(Mood.HAPPY, Mood.ENERGETIC)
                    else -> emptyList()
                },
                pain = when {
                    cd <= 2 -> listOf(PainType.CRAMPS)
                    pms -> listOf(PainType.BLOATING)
                    else -> emptyList()
                },
                symptoms = if (extras && cd == 3) listOf(Symptom.INSOMNIA) else emptyList(),
                medication = if (cd == 1) listOf(Medication.PAIN_RELIEF) else emptyList(),
                exercise = if (cd == 8) listOf(Exercise.RUNNING, Exercise.YOGA) else emptyList(),
                desire = if (cd == ov) DesireLevel.HIGH else null,
                sex = when (cd) {
                    ov - 1 -> SexActivity.UNPROTECTED
                    20 -> SexActivity.PROTECTED
                    else -> null
                },
                ovulationTest = when (cd) {
                    ov - 1, ov -> TestResult.POSITIVE
                    ov - 3 -> TestResult.NEGATIVE
                    else -> null
                },
                pregnancyTest = if (pms && cd == length) TestResult.NEGATIVE else null,
                tags = if (cd == 8) listOf("work trip") else emptyList(),
                note = if (cd == 1) "Heavy start, \"ok\" by noon\nslept badly, ✨ tea helped" else null,
            )
        }
    }

    // --- plumbing ---

    private data class Observed(
        val logged: List<CycleDay>,
        val stats: CycleStats?,
        val fertility: FertilityStatus,
        val predictedBleeding: List<LocalDate>,
        val cycleLength: Int,
        val phases: Map<Int, Map<LocalDate, Int>>,
        val pmsLead: Int?,
        val patterns: List<com.solene.app.text.ResText>,
    )

    private fun observe(repo: UserCycleRepository): Observed {
        val stats = repo.getCycleStats()
        return Observed(
            logged = repo.getLoggedDays(),
            stats = stats,
            fertility = repo.getFertilityStatus(),
            predictedBleeding = repo.getPredictedBleedingDays(),
            cycleLength = repo.getCurrentCycleLength(),
            phases = (1..5).associateWith { repo.getFertilityPhasesForMonth(2026, it) },
            pmsLead = personalPmsLeadDays(repo.getLoggedDays(), stats?.cycles.orEmpty()),
            patterns = findSymptomPatterns(repo.getLoggedDays(), stats?.cycles.orEmpty()).map { it.text },
        )
    }

    private fun cyclePhases(repo: UserCycleRepository, start: LocalDate, length: Int): List<Int?> {
        val months = (0 until length).map { start.plusDays(it.toLong()) }.map { it.year to it.monthValue }.distinct()
        val all = months.map { (y, m) -> repo.getFertilityPhasesForMonth(y, m) }.reduce { a, b -> a + b }
        return (0 until length).map { all[start.plusDays(it.toLong())] }
    }

    private fun newPrefs(name: String): UserPreferencesRepository {
        val dir = tempFolder.newFolder(name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return UserPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "solene_prefs.preferences_pb") }).rereadAfterWrites(),
        )
    }

    /** What OnboardingViewModel.persist writes. */
    private suspend fun onboard(prefs: UserPreferencesRepository) {
        prefs.saveLoggedCycleDays(periodDays(s0).mapIndexed { i, d -> d.copy(cycleDayNumber = i + 1) })
        prefs.completeOnboarding(
            lastPeriodDate = s0,
            avgCycleLength = 28,
            avgPeriodLength = 5,
            lastPeriodDailyScores = listOf(3, 4, 3, 2, 1),
            priorCycleLengths = setupLengths,
        )
    }

    /** Onboarded and the whole life logged in one write. */
    private suspend fun livedPrefs(name: String): UserPreferencesRepository {
        val prefs = newPrefs(name)
        onboard(prefs)
        openRepo(prefs, today).restoreCycleDays(life)
        assertEquals(life, prefs.loggedCycleDays.first())
        return prefs
    }

    private suspend fun openRepo(prefs: UserPreferencesRepository, on: LocalDate): UserCycleRepository {
        val clock = Clock.fixed(on.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        return UserCycleRepository(prefs, engine, SoleneClock(clock)).also { it.updates.first() }
    }

    private suspend fun awaitUntil(what: String, condition: suspend () -> Boolean) {
        withTimeoutOrNull(10_000) { while (!condition()) delay(20) } ?: fail("timed out waiting for $what")
    }

    private companion object {
        val engine = TestModels.engine()
        val flow = listOf(
            BleedingIntensity.MEDIUM, BleedingIntensity.HEAVY, BleedingIntensity.MEDIUM,
            BleedingIntensity.LIGHT, BleedingIntensity.SPOTTING,
        )
    }
}
