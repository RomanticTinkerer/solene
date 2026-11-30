package com.solene.app.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.time.SoleneClock
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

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
                )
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
                )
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
            )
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
            )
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
}
