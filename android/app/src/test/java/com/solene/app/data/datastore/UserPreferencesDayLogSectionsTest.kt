package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserPreferencesDayLogSectionsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToNothingHiddenAndRoundTrips() = runBlocking {
        val dir = tempFolder.newFolder("day_log_sections_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val repo = UserPreferencesRepository(dataStore)

            assertEquals(emptySet<String>(), repo.userProfile.first().hiddenDayLogSections)

            repo.updateDayLogSectionHidden("MOOD", true)
            repo.updateDayLogSectionHidden("NOTE", true)
            assertEquals(setOf("MOOD", "NOTE"), repo.userProfile.first().hiddenDayLogSections)

            repo.updateDayLogSectionHidden("MOOD", false)
            assertEquals(setOf("NOTE"), repo.userProfile.first().hiddenDayLogSections)
        } finally {
            scope.cancel()
        }
    }
}
