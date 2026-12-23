package com.solene.app.data.datastore

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BlockScreenshotsMigrationTest {
    private val hide = booleanPreferencesKey("hide_app_content")
    private val allow = booleanPreferencesKey("allow_screenshots")
    private val pin = stringPreferencesKey("app_lock_pin_hash")

    private fun blockedAfter(before: Preferences) = runBlocking {
        val after = BlockScreenshotsMigration.migrate(before)
        assertFalse(BlockScreenshotsMigration.shouldMigrate(after))
        after[PreferenceKeys.BLOCK_SCREENSHOTS]
    }

    @Test
    fun onlyWhoeverHadScreenshotsBlockedKeepsThemBlocked() {
        assertEquals(false, blockedAfter(preferencesOf()))
        assertEquals(false, blockedAfter(preferencesOf(pin to "salt:hash")))
        assertEquals(false, blockedAfter(preferencesOf(allow to true, pin to "salt:hash")))
        assertEquals(false, blockedAfter(preferencesOf(hide to false, allow to false)))
        assertEquals(true, blockedAfter(preferencesOf(hide to true)))
        assertEquals(true, blockedAfter(preferencesOf(hide to true, allow to false)))
        assertEquals(true, blockedAfter(preferencesOf(hide to false, allow to false, pin to "salt:hash")))
    }
}
