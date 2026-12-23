package com.solene.app.data.cycle

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class CycleDayMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private val day = CycleDay(
        date = LocalDate.of(2026, 4, 1),
        bleeding = BleedingIntensity.MEDIUM,
        note = "hi",
    )
    private val blob = """[{"date":"2026-04-01","bleeding":"MEDIUM","note":"hi"}]"""

    @Test
    fun noBlobStaysNull() = runBlocking {
        val (repo, dataStore, _) = open()
        repo.migrateLoggedCycleDays()
        assertNull(repo.loggedCycleDays.first())
        assertFalse(PreferenceKeys.CYCLE_DAYS_IN_STORE in dataStore.data.first())
    }

    @Test
    fun emptyBlobBecomesEmptyListAndDropsTheKey() = runBlocking {
        val (repo, dataStore, _) = open()
        dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = "[]" }
        repo.migrateLoggedCycleDays()
        assertEquals(emptyList<CycleDay>(), repo.loggedCycleDays.first())
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
        assertTrue(dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true)
    }

    @Test
    fun copiesDaysOnceAndKeepsUnknownFields() = runBlocking {
        val store = InMemoryCycleDayStore()
        val (repo, dataStore, _) = open(store)
        dataStore.edit {
            it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                """[{"date":"2026-04-01","bleeding":"LIGHT","futureField":"keep"}]"""
        }
        repo.migrateLoggedCycleDays()
        repo.migrateLoggedCycleDays()
        val loaded = repo.loggedCycleDays.first()!!.single()
        assertEquals(LocalDate.of(2026, 4, 1), loaded.date)
        assertEquals(BleedingIntensity.LIGHT, loaded.bleeding)
        assertTrue(store.rows.first().single().json.contains("futureField"))
        assertEquals(1, store.count())
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())

        repo.saveLoggedCycleDays(listOf(day))
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
        assertEquals(listOf(day), repo.loggedCycleDays.first())
    }

    @Test
    fun duplicateDatesCollapseToTheLastCopy() = runBlocking {
        val store = InMemoryCycleDayStore()
        val (repo, dataStore, _) = open(store)
        dataStore.edit {
            it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                """[{"date":"2026-04-01","note":"first"},{"date":"2026-04-01","note":"second"}]"""
        }
        repo.migrateLoggedCycleDays()
        assertEquals("second", repo.loggedCycleDays.first()!!.single().note)
        assertEquals(1, store.count())
        repo.migrateLoggedCycleDays()
        assertEquals(1, store.count())
    }

    @Test
    fun corruptBlobIsKeptAndBackedUpOnce() = runBlocking {
        val (repo, dataStore, store) = open()
        val junk = "{nope"
        dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = junk }
        repo.migrateLoggedCycleDays()
        assertEquals(junk, dataStore.data.first()[PreferenceKeys.LOGGED_CYCLE_DAYS])
        assertEquals(junk, dataStore.data.first()[PreferenceKeys.DAY_LOG_CORRUPT_BACKUP])
        assertEquals(emptyList<CycleDay>(), repo.loggedCycleDays.first())
        assertEquals(0, store.count())

        dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = "{worse" }
        repo.migrateLoggedCycleDays()
        val prefs = dataStore.data.first()
        assertEquals("{worse", prefs[PreferenceKeys.LOGGED_CYCLE_DAYS])
        assertEquals(junk, prefs[PreferenceKeys.DAY_LOG_CORRUPT_BACKUP])
        assertFalse(PreferenceKeys.CYCLE_DAYS_IN_STORE in prefs)
    }

    @Test
    fun deathAfterInsertStillFinishesWithOneCopy() = resumes(CycleDayMigrationStop.AFTER_INSERT)

    @Test
    fun deathAfterVerifyStillFinishesWithOneCopy() = resumes(CycleDayMigrationStop.AFTER_VERIFY)

    @Test
    fun deathAfterMarkStillFinishesWithOneCopy() = resumes(CycleDayMigrationStop.AFTER_MARK)

    @Test
    fun deathAfterRemoveLeavesTheStoreAlone() = runBlocking {
        val store = InMemoryCycleDayStore()
        val (repo, dataStore, _) = open(store)
        dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = blob }
        repo.migrateLoggedCycleDays()
        val again = reopen(dataStore, store)
        again.migrateLoggedCycleDays()
        assertEquals(listOf(day), again.loggedCycleDays.first())
        assertEquals(1, store.count())
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
    }

    @Test
    fun aBlobFromAnOlderVersionOnlyFillsInMissingDates() = runBlocking {
        val store = InMemoryCycleDayStore()
        val (repo, dataStore, _) = open(store)
        val other = day.copy(date = LocalDate.of(2026, 4, 2), note = "other")
        repo.saveLoggedCycleDays(listOf(day, other))
        // 2.0.0 ran in between and wrote its own list.
        dataStore.edit {
            it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                """[{"date":"2026-04-01","note":"older copy"},{"date":"2026-04-03","note":"new"}]"""
        }

        val again = reopen(dataStore, store)
        val days = again.loggedCycleDays.first()!!
        assertEquals(listOf("hi", "other", "new"), days.map { it.note })
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
    }

    @Test
    fun wipeClearsDaysAndALaterSaveDoesNotBringThemBack() = runBlocking {
        val (repo, _, store) = open()
        val other = day.copy(date = LocalDate.of(2026, 4, 2), note = "other")
        repo.saveLoggedCycleDays(listOf(day, other))
        repo.wipeAllData()
        assertNull(repo.loggedCycleDays.first())
        assertEquals(0, store.count())
        repo.upsertLoggedCycleDay(day)
        assertEquals(listOf(day), repo.loggedCycleDays.first())
    }

    @Test
    fun seededKeyStillRoundTripsWhenMigrationIsOff() = runBlocking {
        val dir = tempFolder.newFolder("legacy")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val repo = UserPreferencesRepository(dataStore)
            dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = blob }
            assertEquals(listOf(day), repo.loggedCycleDays.first())
            repo.saveLoggedCycleDays(listOf(day.copy(note = "edited")))
            val raw = dataStore.data.first()[PreferenceKeys.LOGGED_CYCLE_DAYS]!!
            assertTrue(raw.contains("edited"))
            assertFalse(raw.contains("\"mood\""))
            assertEquals("edited", repo.loggedCycleDays.first()!!.single().note)
        } finally {
            scope.cancel()
        }
    }

    private fun resumes(stop: CycleDayMigrationStop) = runBlocking {
        val store = InMemoryCycleDayStore()
        val (repo, dataStore, _) = open(store)
        dataStore.edit { it[PreferenceKeys.LOGGED_CYCLE_DAYS] = blob }
        repo.migrateLoggedCycleDays(stop)
        assertTrue(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
        assertEquals(1, store.count())
        if (stop == CycleDayMigrationStop.AFTER_MARK) {
            assertTrue(dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true)
        } else {
            assertFalse(PreferenceKeys.CYCLE_DAYS_IN_STORE in dataStore.data.first())
        }
        val resumed = reopen(dataStore, store)
        assertEquals(listOf(day), resumed.loggedCycleDays.first())
        assertEquals(1, store.count())
        assertFalse(PreferenceKeys.LOGGED_CYCLE_DAYS in dataStore.data.first())
    }

    private fun open(
        store: CycleDayStore = InMemoryCycleDayStore(),
    ): Triple<UserPreferencesRepository, DataStore<Preferences>, CycleDayStore> {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(dir, "solene_prefs.preferences_pb") },
        )
        val repo = UserPreferencesRepository(dataStore, dayStore = store, migrateLegacy = true)
        return Triple(repo, dataStore, store)
    }

    private fun reopen(dataStore: DataStore<Preferences>, store: CycleDayStore) =
        UserPreferencesRepository(dataStore, dayStore = store, migrateLegacy = true)
}
