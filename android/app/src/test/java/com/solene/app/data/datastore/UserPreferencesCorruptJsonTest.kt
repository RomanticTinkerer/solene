package com.solene.app.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class UserPreferencesCorruptJsonTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withPrefs(
        name: String,
        block: suspend (UserPreferencesRepository, DataStore<Preferences>) -> Unit,
    ) = runBlocking {
        val dir = tempFolder.newFolder(name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            block(UserPreferencesRepository(dataStore), dataStore)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun assertThrowsIllegalState(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // Expected.
        }
    }

    @Test
    fun validJsonRoundTrips() = withPrefs("valid_round_trip") { prefs, _ ->
        val day = CycleDay(date = LocalDate.of(2026, 5, 1), bleeding = BleedingIntensity.MEDIUM, note = "ok")
        prefs.saveLoggedCycleDays(listOf(day))
        assertEquals(listOf(day), prefs.loggedCycleDays.first())

        prefs.startPregnancy(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 10, 8))
        assertEquals(1, prefs.userProfile.first().pregnancyRecords.size)

        prefs.startContraction(1_000L)
        assertEquals(1, prefs.contractionSessions.first().size)

        prefs.startKickSession(2_000L)
        assertEquals(1, prefs.kickSessions.first().size)
    }

    @Test
    fun jsonWithUnknownFieldAndCoercedNullStillDecodes() = withPrefs("unknown_field") { prefs, dataStore ->
        dataStore.edit {
            it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                """[{"date":"2026-05-02","bleeding":"LIGHT","bleedingExcluded":null,"futureField":"ignored"}]"""
            it[PreferenceKeys.PREGNANCY_RECORDS] =
                """[{"id":"p1","lastPeriodDate":"2026-01-01","dueDate":"2026-10-08","futureFlag":true}]"""
        }

        val loadedDays = prefs.loggedCycleDays.first()!!
        assertEquals(listOf(CycleDay(date = LocalDate.of(2026, 5, 2), bleeding = BleedingIntensity.LIGHT)), loadedDays)
        assertEquals(1, prefs.userProfile.first().pregnancyRecords.size)
    }

    @Test
    fun junkJsonFailsSaveWithoutOverwritingAndBacksUpOnce() = withPrefs("junk_guard") { prefs, dataStore ->
        suspend fun checkGuard(
            key: Preferences.Key<String>,
            backupKey: Preferences.Key<String>,
            save: suspend () -> Unit,
            readEmpty: suspend () -> Boolean,
        ) {
            val firstJunk = "{corrupt-first"
            dataStore.edit { it[key] = firstJunk }
            assertTrue(readEmpty())

            assertThrowsIllegalState { save() }
            val afterFirst = dataStore.data.first()
            assertEquals(firstJunk, afterFirst[key])
            assertEquals(firstJunk, afterFirst[backupKey])

            // Backup key must stay as the first corrupt payload even if another write fails later.
            val secondJunk = "{corrupt-second"
            dataStore.edit { it[key] = secondJunk }
            assertThrowsIllegalState { save() }
            val afterSecond = dataStore.data.first()
            assertEquals(secondJunk, afterSecond[key])
            assertEquals(firstJunk, afterSecond[backupKey])
        }

        val day = CycleDay(date = LocalDate.of(2026, 5, 3), bleeding = BleedingIntensity.HEAVY)
        checkGuard(
            key = PreferenceKeys.LOGGED_CYCLE_DAYS,
            backupKey = PreferenceKeys.DAY_LOG_CORRUPT_BACKUP,
            save = { prefs.saveLoggedCycleDays(listOf(day)) },
            readEmpty = { prefs.loggedCycleDays.first() == emptyList<CycleDay>() },
        )
        checkGuard(
            key = PreferenceKeys.PREGNANCY_RECORDS,
            backupKey = PreferenceKeys.PREGNANCY_RECORDS_CORRUPT_BACKUP,
            save = { prefs.startPregnancy(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 10, 8)) },
            readEmpty = { prefs.userProfile.first().pregnancyRecords.isEmpty() },
        )
        checkGuard(
            key = PreferenceKeys.CONTRACTION_SESSIONS,
            backupKey = PreferenceKeys.CONTRACTION_SESSIONS_CORRUPT_BACKUP,
            save = { prefs.startContraction(1_000L) },
            readEmpty = { prefs.contractionSessions.first().isEmpty() },
        )
        checkGuard(
            key = PreferenceKeys.KICK_SESSIONS,
            backupKey = PreferenceKeys.KICK_SESSIONS_CORRUPT_BACKUP,
            save = { prefs.startKickSession(2_000L) },
            readEmpty = { prefs.kickSessions.first().isEmpty() },
        )
        checkGuard(
            key = PreferenceKeys.CUSTOM_PALETTE,
            backupKey = PreferenceKeys.CUSTOM_PALETTE_CORRUPT_BACKUP,
            save = { prefs.updateAppearance { it.copy(mode = ThemeMode.DARK) } },
            readEmpty = { prefs.userProfile.first().appearance.custom == null },
        )
    }
}
