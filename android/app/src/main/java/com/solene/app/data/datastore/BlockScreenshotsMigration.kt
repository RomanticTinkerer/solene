package com.solene.app.data.datastore

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * There used to be "Hide app content" and "Allow screenshots", and app lock blocked screenshots too.
 * Runs once, before anything reads the settings: whoever had them blocked keeps them blocked.
 */
internal object BlockScreenshotsMigration : DataMigration<Preferences> {
    private val hideContent = booleanPreferencesKey("hide_app_content")
    private val allowScreenshots = booleanPreferencesKey("allow_screenshots")
    private val appLockPin = stringPreferencesKey("app_lock_pin_hash")

    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[PreferenceKeys.BLOCK_SCREENSHOTS] == null

    override suspend fun migrate(currentData: Preferences): Preferences {
        val hide = currentData[hideContent] == true
        val allow = currentData[allowScreenshots] ?: !hide
        return currentData.toMutablePreferences().apply {
            this[PreferenceKeys.BLOCK_SCREENSHOTS] = !allow && (hide || currentData[appLockPin] != null)
            remove(hideContent)
            remove(allowScreenshots)
        }
    }

    override suspend fun cleanUp() = Unit
}
