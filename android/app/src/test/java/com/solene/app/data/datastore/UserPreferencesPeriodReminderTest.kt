package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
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

class UserPreferencesPeriodReminderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun aTimeSharedByBothRemindersStaysForBothUntilOneIsChanged() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
                File(tempFolder.root, "solene_prefs.preferences_pb")
            }
            val repo = UserPreferencesRepository(dataStore)
            dataStore.edit { it[PreferenceKeys.REMINDER_TIME] = "10:15 AM" }
            assertEquals("10:15 AM", repo.userProfile.first().periodReminderTime)

            repo.updateReminder(enabled = true, time = "06:00 PM")
            val profile = repo.userProfile.first()
            assertEquals("06:00 PM", profile.reminderTime)
            assertEquals("10:15 AM", profile.periodReminderTime)
            assertEquals(3, profile.periodReminderDays)
        } finally {
            scope.cancel()
        }
    }
}
