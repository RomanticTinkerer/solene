package com.solene.app.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class ReminderNotificationsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today = LocalDate.of(2026, 10, 10)
    private val sensitiveTerms = listOf("period", "bleeding", "cycle", "fertil", "symptom", "cramp", "step")

    @Test
    fun dailyReminderUsesNeutralCopyWhenDiscreet() {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Daily, discreet = true)

        assertEquals("Solene", copy.title)
        assertEquals("Time to check in", copy.text)
        assertFalse(copy.includeWellbeingActions)
        assertNoSensitiveTerms(copy)
    }

    @Test
    fun dailyReminderKeepsFullCopyWhenNotDiscreet() {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Daily, discreet = false)

        assertEquals("Time to log today", copy.title)
        assertEquals("Bleeding, temperature or how you feel — it only takes a moment.", copy.text)
        assertFalse(copy.includeWellbeingActions)
    }

    @Test
    fun periodReminderUsesNeutralCopyWhenDiscreet() {
        val copy = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(2), today = today),
            discreet = true,
        )

        assertEquals("Solene", copy.title)
        assertEquals("You have a reminder", copy.text)
        assertFalse(copy.includeWellbeingActions)
        assertNoSensitiveTerms(copy)
    }

    @Test
    fun periodReminderKeepsFullCopyWhenNotDiscreet() {
        val twoDays = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(2), today = today),
            discreet = false,
        )
        assertEquals("Your period may start in 2 days", twoDays.title)
        assertEquals("Predicted for Oct 12. This is an estimate.", twoDays.text)

        val oneDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(1), today = today),
            discreet = false,
        )
        assertEquals("Your period may start tomorrow", oneDay.title)

        val sameDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today, today = today),
            discreet = false,
        )
        assertEquals("Your period may start today", sameDay.title)
    }

    @Test
    fun wellbeingReminderDropsActionsAndUsesNeutralCopyWhenDiscreet() {
        val original = WellbeingNotificationCopy(
            title = "4,200 of 7,000 steps today",
            text = "A short walk could help close the gap, if you feel up to it.",
        )

        val discreet = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(original),
            discreet = true,
        )
        assertEquals("Solene", discreet.title)
        assertEquals("Time to check in", discreet.text)
        assertFalse(discreet.includeWellbeingActions)
        assertNoSensitiveTerms(discreet)

        val full = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(original),
            discreet = false,
        )
        assertEquals(original.title, full.title)
        assertEquals(original.text, full.text)
        assertTrue(full.includeWellbeingActions)
    }

    @Test
    fun discreetNotificationsDefaultsToTrueWhenUnsetAndPersistsUpdates() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(), "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            assertTrue(prefs.userProfile.first().discreetNotifications)
            prefs.updateDiscreetNotifications(false)
            assertFalse(prefs.userProfile.first().discreetNotifications)
            prefs.updateDiscreetNotifications(true)
            assertTrue(prefs.userProfile.first().discreetNotifications)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pillReminderShowsPackDayUnlessDiscreet() {
        val day = PillPackDay(number = 12, activeDays = 21, breakDays = 7)
        val full = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = false)
        assertEquals("Time for your pill", full.title)
        assertEquals("Pill 12 of 21", full.text)

        val discreet = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = true)
        assertEquals("Solene", discreet.title)
        assertEquals("Time to check in", discreet.text)
        assertFalse(discreet.text.contains("pill", ignoreCase = true))
    }

    private fun assertNoSensitiveTerms(copy: NotificationCopy) {
        val combined = "${copy.title} ${copy.text}".lowercase()
        sensitiveTerms.forEach { term ->
            assertFalse("Unexpected sensitive term '$term' in '$combined'", term in combined)
        }
    }
}
