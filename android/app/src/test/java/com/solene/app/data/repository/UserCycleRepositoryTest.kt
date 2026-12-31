package com.solene.app.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.rereadAfterWrites
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.time.SoleneClock
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.Mood
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class UserCycleRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = TestModels.engine()

    @Test
    fun savingTwoDaysBackToBackKeepsBoth() = runBlocking {
        val today = LocalDate.now()
        val dayA = CycleDay(date = today.minusDays(1), bleeding = BleedingIntensity.MEDIUM)
        val dayB = CycleDay(date = today, bleeding = BleedingIntensity.LIGHT)

        repeat(25) { attempt ->
            val dir = tempFolder.newFolder("back_to_back_$attempt")
            val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val dataStore = PreferenceDataStoreFactory.create(
                    scope = dataStoreScope,
                    produceFile = { File(dir, "solene_prefs.preferences_pb") },
                ).rereadAfterWrites()
                val prefs = UserPreferencesRepository(dataStore)
                prefs.completeOnboarding(
                    lastPeriodDate = today.minusDays(10),
                    avgCycleLength = 28,
                    avgPeriodLength = 5,
                )

                val repo = UserCycleRepository(prefs, engine, SoleneClock())
                repo.updates.first()

                val seenA = CompletableDeferred<Unit>()
                val seenB = CompletableDeferred<Unit>()
                val collector = launch {
                    prefs.loggedCycleDays.collect { days ->
                        val dates = days?.map { it.date }.orEmpty()
                        if (dayA.date in dates) seenA.complete(Unit)
                        if (dayB.date in dates) seenB.complete(Unit)
                    }
                }

                repo.saveCycleDay(dayA)
                repo.saveCycleDay(dayB)

                withTimeout(5_000) {
                    seenA.await()
                    seenB.await()
                }
                collector.cancel()

                val storedDates = prefs.loggedCycleDays.first().orEmpty().map { it.date }.toSet()
                assertTrue(
                    "attempt $attempt: expected both ${dayA.date} and ${dayB.date} in DataStore, got $storedDates",
                    dayA.date in storedDates && dayB.date in storedDates,
                )
            } finally {
                dataStoreScope.cancel()
            }
        }
    }

    @Test
    fun savingBeforeInitialSnapshotSetKeepsBothAndOnboardingDays() = runBlocking {
        val today = LocalDate.now()
        val lastPeriod = today.minusDays(10)
        val dayA = CycleDay(date = today.minusDays(1), bleeding = BleedingIntensity.MEDIUM)
        val dayB = CycleDay(date = today, bleeding = BleedingIntensity.LIGHT)

        repeat(25) { attempt ->
            val dir = tempFolder.newFolder("cold_start_$attempt")
            val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val dataStore = PreferenceDataStoreFactory.create(
                    scope = dataStoreScope,
                    produceFile = { File(dir, "solene_prefs.preferences_pb") },
                ).rereadAfterWrites()
                val prefs = UserPreferencesRepository(dataStore)
                prefs.completeOnboarding(
                    lastPeriodDate = lastPeriod,
                    avgCycleLength = 28,
                    avgPeriodLength = 3,
                )

                val repo = UserCycleRepository(prefs, engine, SoleneClock())

                val seenA = CompletableDeferred<Unit>()
                val seenB = CompletableDeferred<Unit>()
                val collector = launch {
                    prefs.loggedCycleDays.collect { days ->
                        val dates = days?.map { it.date }.orEmpty()
                        if (dayA.date in dates) seenA.complete(Unit)
                        if (dayB.date in dates) seenB.complete(Unit)
                    }
                }

                repo.saveCycleDay(dayA)
                repo.saveCycleDay(dayB)

                withTimeout(5_000) {
                    seenA.await()
                    seenB.await()
                }
                collector.cancel()

                val expectedDates = setOf(
                    lastPeriod,
                    lastPeriod.plusDays(1),
                    lastPeriod.plusDays(2),
                    dayA.date,
                    dayB.date,
                )
                val storedDates = prefs.loggedCycleDays.first().orEmpty().map { it.date }.toSet()
                assertEquals("attempt $attempt: DataStore lost days", expectedDates, storedDates)
            } finally {
                dataStoreScope.cancel()
            }
        }
    }

    @Test
    fun saveCycleDayUpdatesSnapshotAndEmitsUpdates() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("updates_emit")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            val day = CycleDay(date = today, bleeding = BleedingIntensity.HEAVY)
            val updated = CompletableDeferred<Unit>()
            val collector = launch {
                repo.updates.collect {
                    if (repo.getLoggedDays().any { it.date == day.date && it.bleeding == BleedingIntensity.HEAVY }) {
                        updated.complete(Unit)
                    }
                }
            }

            repo.saveCycleDay(day)
            withTimeout(5_000) { updated.await() }
            collector.cancel()

            assertEquals(listOf(day.date), repo.getLoggedDays().map { it.date })
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun latePeriodShiftsPredictedBleedingDaysToStartToday() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("late_period")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(
                lastPeriodDate = today.minusDays(33),
                avgCycleLength = 28,
                avgPeriodLength = 5,
            )

            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            val expected = (0L until 5L).map { today.plusDays(it) }
            assertEquals(expected, repo.getPredictedBleedingDays())
            assertEquals(today.minusDays(5), repo.getFertilityStatus().predictedNextPeriod)
            assertEquals(-5, repo.getFertilityStatus().daysUntilNextPeriod)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun aCyclePastNinetyNineDaysKeepsItsDayButPredictsNothing() = runBlocking {
        val today = LocalDate.now()
        var daysLater = 0L
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneId.systemDefault()
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = Instant.now().plus(Duration.ofDays(daysLater))
        }
        val dir = tempFolder.newFolder("long_gap")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(lastPeriodDate = today.minusDays(99), avgCycleLength = 28, avgPeriodLength = 5)
            val repo = UserCycleRepository(prefs, engine, SoleneClock(clock))
            repo.updates.first()

            assertFalse(repo.getFertilityStatus().longGap)

            // Midnight passes while the app stays open, so nothing new is saved or read.
            daysLater = 1
            val status = repo.getFertilityStatus()
            assertTrue(status.longGap)
            assertNull(status.predictedNextPeriod)
            assertNull(status.daysUntilNextPeriod)
            assertEquals(FertilityLevel.UNKNOWN, status.status)
            assertEquals(101, repo.getCurrentCycleDayNumber())
            assertEquals(0, repo.getCurrentCycleLength())
            assertTrue(repo.getPredictedBleedingDays().isEmpty())
            assertNull(repo.getPredictionInternals())

            // The next period starts a normal cycle again.
            repo.saveCycleDay(CycleDay(date = today.plusDays(1), bleeding = BleedingIntensity.MEDIUM))
            withTimeout(5_000) {
                while (repo.getCurrentCycleDayNumber() != 1) repo.updates.first()
            }
            assertFalse(repo.getFertilityStatus().longGap)
            assertEquals(today.plusDays(29), repo.getFertilityStatus().predictedNextPeriod)
            assertNull(repo.getCycleStats())
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun pregnancyPausesPredictionsAndResumesOnNextPeriodWithoutGiantCycle() = runBlocking {
        val today = LocalDate.now()
        val p0 = today.minusDays(368)
        val p1 = today.minusDays(340) // 28d cycle
        val p2 = today.minusDays(312) // 28d cycle
        val p3 = today.minusDays(284) // 28d cycle; LMP of pregnancy
        val dir = tempFolder.newFolder("pregnancy_pause")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(
                lastPeriodDate = p0,
                avgCycleLength = 28,
                avgPeriodLength = 5,
            )
            val initialDays = listOf(p0, p1, p2, p3).flatMap { start ->
                (0L until 4L).map { offset ->
                    CycleDay(date = start.plusDays(offset), bleeding = BleedingIntensity.MEDIUM)
                }
            }
            prefs.saveLoggedCycleDays(initialDays)
            prefs.startPregnancy(lastPeriodDate = p3, dueDate = p3.plusDays(280))

            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            // Active pregnancy: predictions and predicted bleeding paused; stats frozen at pre-pregnancy cycles
            assertNull(repo.getFertilityStatus().predictedNextPeriod)
            assertEquals(emptyList<LocalDate>(), repo.getPredictedBleedingDays())
            assertNull(repo.getCurrentCycleDayNumber())
            assertEquals(listOf(28, 28, 28), repo.getCycleStats()?.cycleLengths)

            // Updating due date shifts calendar week labels immediately
            val updatedDue = p3.plusDays(287)
            repo.updatePregnancyDueDate(updatedDue)
            withTimeout(5_000) {
                while (repo.getActivePregnancy()?.dueDate != updatedDue.toString()) {
                    repo.updates.first()
                }
            }
            val shiftedWeekStart = p3.plusDays(7) // Effective start moved +7d -> W0 starts at p3 + 7
            val weekStarts = repo.getPregnancyWeekStartsForMonth(shiftedWeekStart.year, shiftedWeekStart.monthValue)
            assertEquals(0, weekStarts[shiftedWeekStart])

            // End pregnancy 60 days ago: awaiting next period, no 280d cycle, no prediction yet
            val ended = today.minusDays(60)
            prefs.endPregnancy(endedDate = ended, hideAfterEnd = false)
            withTimeout(5_000) {
                while (repo.getActivePregnancy() != null) {
                    repo.updates.first()
                }
            }
            assertTrue(repo.isAwaitingPostPregnancyPeriod())
            assertNull(repo.getFertilityStatus().predictedNextPeriod)
            assertEquals(listOf(28, 28, 28), repo.getCycleStats()?.cycleLengths)

            // Log next period starting 5 days ago: resumes on CD 6 without adding ~279d cycle
            val p4 = today.minusDays(5)
            repo.saveCycleDay(CycleDay(date = p4, bleeding = BleedingIntensity.MEDIUM))
            withTimeout(5_000) {
                while (repo.getCurrentCycleDayNumber() != 6) {
                    repo.updates.first()
                }
            }
            assertEquals(listOf(28, 28, 28), repo.getCycleStats()?.cycleLengths)
            assertEquals(p4.plusDays(28), repo.getFertilityStatus().predictedNextPeriod)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun removingAMistakenPregnancyBringsTheCycleBack() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("not_pregnant")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val lastPeriod = today.minusDays(10)
            prefs.completeOnboarding(lastPeriodDate = lastPeriod, avgCycleLength = 28, avgPeriodLength = 5)
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()
            val before = repo.getFertilityStatus()

            prefs.startPregnancy(lastPeriodDate = lastPeriod, dueDate = lastPeriod.plusDays(280))
            withTimeout(5_000) {
                while (repo.getActivePregnancy() == null) repo.updates.first()
            }
            assertNull(repo.getCurrentCycleDayNumber())

            prefs.removeActivePregnancy()
            withTimeout(5_000) {
                while (repo.getActivePregnancy() != null) repo.updates.first()
            }
            assertEquals(11, repo.getCurrentCycleDayNumber())
            assertEquals(before, repo.getFertilityStatus())
            assertFalse(repo.isAwaitingPostPregnancyPeriod())
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun markPeriodBackStartsACycleAndLogsFlow() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("period_back")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val lastPeriod = today.minusDays(290)
            prefs.completeOnboarding(lastPeriodDate = lastPeriod, avgCycleLength = 28, avgPeriodLength = 5)
            prefs.startPregnancy(lastPeriodDate = lastPeriod, dueDate = lastPeriod.plusDays(280))
            prefs.endPregnancy(endedDate = today.minusDays(12), hideAfterEnd = false, outcome = "birth")
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()
            repo.saveMissingCycleDays(
                (0L..12L).map { CycleDay(today.minusDays(it), bleeding = BleedingIntensity.SPOTTING, note = "n") },
            )
            assertTrue(repo.isAwaitingPostPregnancyPeriod())

            val back = today.minusDays(3)
            repo.markPeriodBack(back, BleedingIntensity.MEDIUM)
            withTimeout(5_000) {
                while (repo.getCurrentCycleDayNumber() != 4) repo.updates.first()
            }
            assertFalse(repo.isAwaitingPostPregnancyPeriod())
            assertEquals(BleedingIntensity.MEDIUM, repo.getCycleDay(back)?.bleeding)
            assertEquals("n", repo.getCycleDay(back)?.note)
            assertEquals(BleedingIntensity.SPOTTING, repo.getCycleDay(today)?.bleeding)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun aLaterFirstPeriodAfterABirthMovesTheDayItCameBack() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("period_back_moved")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val lastPeriod = today.minusDays(300)
            prefs.completeOnboarding(lastPeriodDate = lastPeriod, avgCycleLength = 28, avgPeriodLength = 5)
            prefs.startPregnancy(lastPeriodDate = lastPeriod, dueDate = lastPeriod.plusDays(280))
            prefs.endPregnancy(endedDate = today.minusDays(21), hideAfterEnd = false, outcome = "birth")
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()
            repo.markPeriodBack(today.minusDays(12), BleedingIntensity.MEDIUM)
            repo.saveMissingCycleDays(listOf(CycleDay(today, bleeding = BleedingIntensity.MEDIUM)))
            withTimeout(5_000) {
                while (repo.getUnclearBleed() == null) repo.updates.first()
            }

            repo.answerUnclearBleed(repo.getUnclearBleed()!!, earlierWasPeriod = false, laterWasPeriod = true)

            // Still within the six quiet weeks after the birth, so only her answer makes it count.
            assertEquals(1, repo.getCurrentCycleDayNumber())
            assertFalse(repo.isAwaitingPostPregnancyPeriod())
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun endingAPregnancyDropsTheOldPillStartAndAMistakeKeepsIt() = runBlocking {
        val dir = tempFolder.newFolder("pill_after_pregnancy")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val start = LocalDate.of(2025, 1, 1)
            val ended = start.plusDays(270)
            prefs.updatePillReminder(true, "08:00", activeDays = 21, breakDays = 7, packStart = start)
            prefs.updateShotReminder(true, "08:00", anchor = ended, weeks = 12)
            prefs.startPregnancy(lastPeriodDate = start, dueDate = start.plusDays(280))
            prefs.removeActivePregnancy()
            assertEquals(start, prefs.userProfile.first().pillPackStart)

            prefs.startPregnancy(lastPeriodDate = start, dueDate = start.plusDays(280))
            prefs.endPregnancy(endedDate = ended, hideAfterEnd = false, outcome = "birth")
            val profile = prefs.userProfile.first()
            assertNull(profile.pillPackStart)
            assertTrue(profile.pillReminderEnabled)
            // A date from the day it ended on is new, so it stays.
            assertEquals(ended, profile.shotAnchor)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun aBirthEndsTheGetPregnantGoalALossDoesNot() = runBlocking {
        val dir = tempFolder.newFolder("goal_after_birth")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val start = LocalDate.of(2025, 1, 1)
            prefs.updateTrackingGoal(TrackingGoal.TRYING_TO_CONCEIVE)
            prefs.startPregnancy(lastPeriodDate = start, dueDate = start.plusDays(280))
            prefs.endPregnancy(endedDate = start.plusDays(60), hideAfterEnd = false, outcome = "loss")
            assertEquals(TrackingGoal.TRYING_TO_CONCEIVE, prefs.userProfile.first().trackingGoal)

            prefs.startPregnancy(lastPeriodDate = start.plusDays(120), dueDate = start.plusDays(400))
            prefs.endPregnancy(endedDate = start.plusDays(398), hideAfterEnd = false, outcome = "birth")
            assertEquals(TrackingGoal.CYCLE, prefs.userProfile.first().trackingGoal)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun bleedingExcludedLoadsFromOldJsonAndRoundTrips() = runBlocking {
        val dir = tempFolder.newFolder("bleeding_excluded")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            // stored before the flag existed
            dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-06-01","bleeding":"MEDIUM"}]""" }
            val old = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.MEDIUM, old.bleeding)
            assertFalse(old.bleedingExcluded)

            prefs.saveLoggedCycleDays(listOf(old.copy(bleedingExcluded = true)))
            assertTrue(prefs.loggedCycleDays.first()!!.single().bleedingExcluded)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun predictionPolicyDefaultsToAutoAndIgnoresUnknownValues() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dir = tempFolder.newFolder("policy")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            assertEquals(PredictionPolicy.AUTO, prefs.userProfile.first().predictionPolicy)

            prefs.updatePredictionPolicy(PredictionPolicy.PREFER_MEAN)
            assertEquals(PredictionPolicy.PREFER_MEAN, prefs.userProfile.first().predictionPolicy)

            dataStore.edit { it[PreferenceKeys.PREDICTION_POLICY] = "SOMETHING_NEW" }
            assertEquals(PredictionPolicy.AUTO, prefs.userProfile.first().predictionPolicy)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun saveMissingCycleDaysWritesNewDaysInOneBatchAndKeepsExisting() = runBlocking {
        val dir = tempFolder.newFolder("bulk_import")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val day1 = LocalDate.of(2026, 10, 1)
            val day2 = LocalDate.of(2026, 10, 2)
            val day3 = LocalDate.of(2026, 10, 3)
            prefs.saveLoggedCycleDays(
                listOf(
                    CycleDay(date = day1, bleeding = BleedingIntensity.SPOTTING),
                    CycleDay(date = day2, moods = listOf(Mood.CALM), note = "keep me"),
                ),
            )

            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            val savedCount = repo.saveMissingCycleDays(
                listOf(
                    CycleDay(date = day1, bleeding = BleedingIntensity.HEAVY),
                    CycleDay(date = day2, bleeding = BleedingIntensity.MEDIUM),
                    CycleDay(date = day3, bleeding = BleedingIntensity.LIGHT),
                ),
            )

            assertEquals(1, savedCount)
            val stored = prefs.loggedCycleDays.first().orEmpty().associateBy { it.date }
            assertEquals(BleedingIntensity.SPOTTING, stored.getValue(day1).bleeding)
            assertNull(stored.getValue(day2).bleeding)
            assertEquals(listOf(Mood.CALM), stored.getValue(day2).moods)
            assertEquals("keep me", stored.getValue(day2).note)
            assertEquals(BleedingIntensity.LIGHT, stored.getValue(day3).bleeding)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun aCorrectedSetupDateLeavesNoPeriodBehind() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("corrected_setup")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val wrong = today.minusDays(14)
            val right = today.minusDays(9)
            prefs.completeOnboarding(lastPeriodDate = wrong, avgCycleLength = 28, avgPeriodLength = 1)
            prefs.saveLoggedCycleDays(listOf(CycleDay(date = wrong, bleeding = BleedingIntensity.MEDIUM)))
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()
            assertEquals(listOf(wrong), repo.getPeriodStarts())

            repo.changeCycleDay(wrong) { it.copy(bleeding = null) }
            repo.changeCycleDay(right) { it.copy(bleeding = BleedingIntensity.MEDIUM) }
            withTimeout(5_000) { while (repo.getCurrentCycleDayNumber() != 10) repo.updates.first() }

            // Not wrong to right as a cycle of 5 days.
            assertEquals(listOf(right), repo.getPeriodStarts())
            assertNull(repo.getCycleStats())
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun hormonalBirthControlHidesFertilityButKeepsPeriodPrediction() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("birth_control")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(lastPeriodDate = today.minusDays(10), avgCycleLength = 28, avgPeriodLength = 5)
            // Fertility phases need at least one temperature in the cycle to exist at all.
            prefs.saveLoggedCycleDays(
                (0L..4L).map { CycleDay(date = today.minusDays(10 - it), bleeding = BleedingIntensity.MEDIUM) } +
                    CycleDay(date = today, temperature = 36.4),
            )
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            val before = repo.getFertilityStatus()
            assertTrue(before.fertilityTracked)
            assertFalse(before.pausedForBirthControl)
            assertTrue(repo.getFertilityPhasesForMonth(today.year, today.monthValue).isNotEmpty())
            assertTrue(repo.getFertilityCharts().isNotEmpty())

            prefs.updateHormonalBirthControl(true)
            withTimeout(5_000) {
                while (!repo.getFertilityStatus().pausedForBirthControl) repo.updates.first()
            }
            val on = repo.getFertilityStatus()
            assertFalse(on.fertilityTracked)
            assertEquals(before.predictedNextPeriod, on.predictedNextPeriod)
            assertEquals(emptyMap<LocalDate, Int>(), repo.getFertilityPhasesForMonth(today.year, today.monthValue))
            assertTrue(repo.getFertilityCharts().isEmpty())

            prefs.updateHormonalBirthControl(false)
            withTimeout(5_000) {
                while (repo.getFertilityStatus().pausedForBirthControl) repo.updates.first()
            }
            assertEquals(before, repo.getFertilityStatus())
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun dayOneWithNoSignsIsNotCalledFertile() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("day_one_no_signs")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(
                lastPeriodDate = today,
                avgCycleLength = 30,
                avgPeriodLength = 5,
                priorCycleLengths = listOf(29, 30),
            )
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            assertEquals(1, repo.getCurrentCycleDayNumber())
            val status = repo.getFertilityStatus()
            assertTrue(status.fertilityTracked)
            assertEquals(FertilityLevel.UNKNOWN, status.status)
            assertEquals(0, status.phase)
            assertNull(repo.getFertilityPhasesForMonth(today.year, today.monthValue)[today])
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun fertilitySignsOffHidesFertilityWithoutBirthControlPause() = runBlocking {
        val today = LocalDate.now()
        val dir = tempFolder.newFolder("signs_off")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            prefs.completeOnboarding(lastPeriodDate = today.minusDays(10), avgCycleLength = 28, avgPeriodLength = 5)
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()
            val before = repo.getFertilityStatus()

            prefs.updateNfpMethod(FertilitySigns.OFF.label)
            withTimeout(5_000) {
                while (repo.getFertilityStatus().fertilityTracked) repo.updates.first()
            }
            val off = repo.getFertilityStatus()
            assertFalse(off.pausedForBirthControl)
            assertEquals(0, off.phase)
            assertEquals(before.predictedNextPeriod, off.predictedNextPeriod)
            assertEquals(emptyMap<LocalDate, Int>(), repo.getFertilityPhasesForMonth(today.year, today.monthValue))
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun restoreCycleDaysOverwritesSameDatesAndKeepsOtherDays() = runBlocking {
        val dir = tempFolder.newFolder("backup_restore")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val day1 = LocalDate.of(2026, 10, 1)
            val day2 = LocalDate.of(2026, 10, 2)
            val day3 = LocalDate.of(2026, 10, 3)
            prefs.saveLoggedCycleDays(
                listOf(
                    CycleDay(date = day1, bleeding = BleedingIntensity.SPOTTING, note = "old"),
                    CycleDay(date = day2, moods = listOf(Mood.CALM), note = "keep me"),
                ),
            )

            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            val savedCount = repo.restoreCycleDays(
                listOf(
                    CycleDay(date = day1, bleeding = BleedingIntensity.HEAVY, note = "restored"),
                    CycleDay(date = day3, bleeding = BleedingIntensity.LIGHT),
                ),
            )

            assertEquals(2, savedCount)
            val stored = prefs.loggedCycleDays.first().orEmpty().associateBy { it.date }
            assertEquals(setOf(day1, day2, day3), stored.keys)
            assertEquals(BleedingIntensity.HEAVY, stored.getValue(day1).bleeding)
            assertEquals("restored", stored.getValue(day1).note)
            assertEquals(listOf(Mood.CALM), stored.getValue(day2).moods)
            assertEquals("keep me", stored.getValue(day2).note)
            assertEquals(BleedingIntensity.LIGHT, stored.getValue(day3).bleeding)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun restoreAndImportDropTheUntouchedSetupGuessNearTheirOwnPeriods() = runBlocking {
        val dir = tempFolder.newFolder("setup_guess")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val guessed = LocalDate.of(2026, 5, 20)
            val real = LocalDate.of(2026, 5, 25)
            // What setup writes: the typed start, each day Medium.
            prefs.completeOnboarding(
                lastPeriodDate = guessed,
                avgCycleLength = 28,
                avgPeriodLength = 3,
                lastPeriodDailyScores = listOf(3, 3, 3),
            )
            prefs.saveLoggedCycleDays(
                listOf(
                    CycleDay(date = guessed, bleeding = BleedingIntensity.MEDIUM),
                    // She changed this one since, so it's hers and stays.
                    CycleDay(date = guessed.plusDays(1), bleeding = BleedingIntensity.MEDIUM, note = "cramps"),
                    CycleDay(date = guessed.plusDays(2), bleeding = BleedingIntensity.MEDIUM),
                ),
            )
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            repo.updates.first()

            repo.restoreCycleDays((0L..4L).map { CycleDay(date = real.plusDays(it), bleeding = BleedingIntensity.HEAVY) })

            val stored = prefs.loggedCycleDays.first().orEmpty().map { it.date }.toSet()
            assertFalse(guessed in stored)
            assertTrue(guessed.plusDays(1) in stored)
            assertFalse(guessed.plusDays(2) in stored)
            assertEquals(6, stored.size)

            // Setup run again adds its days next to what's there and never drops any.
            repo.saveMissingCycleDays(listOf(CycleDay(date = real, bleeding = BleedingIntensity.MEDIUM)), replaceSetupGuess = false)
            assertEquals(6, prefs.loggedCycleDays.first().orEmpty().size)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun anEstimatedFertileDayIsNeverCalledNotFertile() = runBlocking {
        val dir = tempFolder.newFolder("fertile_wins")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            ).rereadAfterWrites()
            val prefs = UserPreferencesRepository(dataStore)
            val starts = (0L..4L).map { LocalDate.of(2026, 1, 1).plusDays(28 * it) }
            fun period(start: LocalDate) = (0L..3L).map { CycleDay(date = start.plusDays(it), bleeding = BleedingIntensity.MEDIUM) }
            // Three cycles with a positive ovulation test on day 7, so she ovulates around day 8.
            val tested = starts.take(3).flatMap { start ->
                period(start) + CycleDay(date = start.plusDays(6), ovulationTest = com.solene.app.domain.model.TestResult.POSITIVE)
            }
            // The last one with a full temperature rise on day 14: low through day 14, egg white on its last three days.
            val last = starts[3]
            val shift = (1..28).map { day ->
                CycleDay(
                    date = last.plusDays(day - 1L),
                    bleeding = BleedingIntensity.MEDIUM.takeIf { day <= 4 },
                    temperature = if (day <= 14) 36.4 else 36.8,
                    mucus = when {
                        day <= 4 -> null
                        day in 12..14 -> com.solene.app.domain.model.MucusQuality.EGG_WHITE
                        else -> com.solene.app.domain.model.MucusQuality.DRY
                    },
                )
            }
            val current = starts[4]
            fun day(n: Int) = current.plusDays(n - 1L)
            prefs.completeOnboarding(lastPeriodDate = starts[0], avgCycleLength = 28, avgPeriodLength = 4)
            prefs.saveLoggedCycleDays(
                tested + shift + listOf(
                    CycleDay(date = day(1), bleeding = BleedingIntensity.MEDIUM, temperature = 36.4),
                    CycleDay(date = day(2), bleeding = BleedingIntensity.MEDIUM, temperature = 36.4),
                ),
            )
            prefs.updateSimulatedDate(day(2))
            val repo = UserCycleRepository(prefs, engine, SoleneClock())
            withTimeout(5_000) { while (repo.getCurrentCycleDayNumber() != 2) repo.updates.first() }

            // Day 2 is before the fertile days (3 to 8), so it stays not fertile, but only up to day 2.
            val dayTwo = repo.getFertilityStatus()
            assertEquals(1, dayTwo.phase)
            assertEquals(FertilityLevel.INFERTILE, dayTwo.status)
            assertEquals(com.solene.app.R.string.fertility_infertile_until, dayTwo.statusText.id)
            assertEquals(listOf<Any>(2), dayTwo.statusText.args)

            repo.saveMissingCycleDays((3..5).map { CycleDay(date = day(it), bleeding = BleedingIntensity.LIGHT.takeIf { _ -> it <= 4 }, temperature = 36.4) })
            prefs.updateSimulatedDate(day(5))
            withTimeout(5_000) { while (repo.getCurrentCycleDayNumber() != 5) repo.updates.first() }

            // The rules alone say day 5 is still not fertile. The fertile days say it might be, and that wins.
            val dayFive = repo.getFertilityStatus()
            assertEquals(2, dayFive.phase)
            assertEquals(FertilityLevel.FERTILE, dayFive.status)
            assertEquals(com.solene.app.R.string.fertility_no_shift, dayFive.statusText.id)
            val phases = repo.getFertilityPhasesForMonth(current.year, current.monthValue)
            assertEquals(1, phases[day(2)])
            assertEquals(2, phases[day(3)])
            assertEquals(2, phases[day(5)])
        } finally {
            dataStoreScope.cancel()
        }
    }
}
