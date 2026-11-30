package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserPreferencesHideAppContentTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToTrueWhenUnsetAndUpdatesOnToggle() = runBlocking {
        val dir = tempFolder.newFolder("hide_app_content_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val repo = UserPreferencesRepository(dataStore)

            assertTrue(repo.userProfile.first().hideAppContent)

            repo.updateHideAppContent(false)
            assertFalse(repo.userProfile.first().hideAppContent)

            repo.updateHideAppContent(true)
            assertTrue(repo.userProfile.first().hideAppContent)
        } finally {
            scope.cancel()
        }
    }
}
