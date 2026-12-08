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
    fun screenshotsAllowedByDefaultAndHideTogglesWork() = runBlocking {
        val dir = tempFolder.newFolder("hide_app_content_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val repo = UserPreferencesRepository(dataStore)

            val profile = repo.userProfile.first()
            assertFalse(profile.hideAppContent)
            assertTrue(profile.allowScreenshots)
            assertTrue(profile.discreetNotifications)
            assertTrue(profile.plainAppIcon)

            val defaultModel = UserProfile()
            assertFalse(defaultModel.hideAppContent)
            assertTrue(defaultModel.allowScreenshots)
            assertTrue(defaultModel.discreetNotifications)
            assertTrue(defaultModel.plainAppIcon)

            repo.updateHideAppContent(false)
            assertFalse(repo.userProfile.first().hideAppContent)

            repo.updateHideAppContent(true)
            assertTrue(repo.userProfile.first().hideAppContent)
            assertFalse(repo.userProfile.first().allowScreenshots)

            repo.updateAllowScreenshots(true)
            assertFalse(repo.userProfile.first().hideAppContent)

            repo.updatePlainAppIcon(false)
            assertFalse(repo.userProfile.first().plainAppIcon)

            repo.updatePlainAppIcon(true)
            assertTrue(repo.userProfile.first().plainAppIcon)
        } finally {
            scope.cancel()
        }
    }
}
