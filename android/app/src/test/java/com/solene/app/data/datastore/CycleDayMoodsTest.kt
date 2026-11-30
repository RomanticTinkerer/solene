package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.domain.model.Mood
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CycleDayMoodsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun legacySingleMoodLoadsAsListAndSurvivesRoundTrip() = runBlocking {
        val dir = tempFolder.newFolder("moods_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            // Stored before moods became a list.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-10-01","mood":"TIRED"}]"""
            }
            val oldDay = prefs.loggedCycleDays.first()!!.single()
            assertEquals(listOf(Mood.TIRED), oldDay.moods)

            prefs.saveLoggedCycleDays(listOf(oldDay))
            assertEquals(listOf(Mood.TIRED), prefs.loggedCycleDays.first()!!.single().moods)
            assertFalse(dataStore.data.first()[PreferenceKeys.LOGGED_CYCLE_DAYS]!!.contains("\"mood\""))

            // Legacy mood merges with the list, deduped, unknown names dropped.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-10-02","mood":"TIRED","moods":["ANXIOUS","TIRED","NOPE"]}]"""
            }
            assertEquals(listOf(Mood.ANXIOUS, Mood.TIRED), prefs.loggedCycleDays.first()!!.single().moods)
        } finally {
            scope.cancel()
        }
    }
}
