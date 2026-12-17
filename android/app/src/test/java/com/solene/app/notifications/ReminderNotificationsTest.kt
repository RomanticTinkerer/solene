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
    private val sensitiveTerms = listOf(
        "period",
        "pill",
        "bleed",
        "cycle",
        "fertil",
        "ovulation",
        "symptom",
        "cramp",
        "step",
        "tired",
        "motivat",
        "headache",
        "backache",
        "tenderness",
        "bloat",
        "nausea",
        "acne",
        "craving",
        "constipat",
        "diarrhea",
        "dizz",
        "insomnia",
        "discharge",
        "hot flash",
        "night sweat",
        "swelling",
        "temperature",
        "mucus",
        "cervix",
    )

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
        assertEquals("Log bleeding, temperature or how you feel. It only takes a moment.", copy.text)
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
        assertFalse(twoDays.includeWellbeingActions)

        val oneDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(1), today = today),
            discreet = false,
        )
        assertEquals("Your period may start tomorrow", oneDay.title)
        assertFalse(oneDay.includeWellbeingActions)

        val sameDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today, today = today),
            discreet = false,
        )
        assertEquals("Your period may start today", sameDay.title)
        assertFalse(sameDay.includeWellbeingActions)

        val overdue = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.minusDays(1), today = today),
            discreet = false,
        )
        assertEquals("Your period may start today", overdue.title)
        assertEquals("Predicted for Oct 9. This is an estimate.", overdue.text)
        assertFalse(overdue.includeWellbeingActions)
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

        val fallback = WellbeingNotificationCopy(
            title = "How was today?",
            text = "Take a moment to check in or log how you feel.",
        )
        val discreetFallback = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(fallback),
            discreet = true,
        )
        assertEquals("Solene", discreetFallback.title)
        assertEquals("Time to check in", discreetFallback.text)
        assertFalse(discreetFallback.includeWellbeingActions)
        assertNoSensitiveTerms(discreetFallback)

        val fullFallback = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(fallback),
            discreet = false,
        )
        assertEquals(fallback.title, fullFallback.title)
        assertEquals(fallback.text, fullFallback.text)
        assertTrue(fullFallback.includeWellbeingActions)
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
        val packs = listOf(
            PillPackDay(number = 1, activeDays = 1, breakDays = 0) to "Pill 1 of 1",
            PillPackDay(number = 12, activeDays = 21, breakDays = 7) to "Pill 12 of 21",
            PillPackDay(number = 24, activeDays = 24, breakDays = 4) to "Pill 24 of 24",
            PillPackDay(number = 28, activeDays = 28, breakDays = 0) to "Pill 28 of 28",
        )
        packs.forEach { (day, expectedText) ->
            val full = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = false)
            assertEquals("Time for your pill", full.title)
            assertEquals(expectedText, full.text)
            assertEquals("Taken", full.pillActionLabel)
            assertFalse(full.includeWellbeingActions)

            val discreet = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = true)
            assertEquals("Solene", discreet.title)
            assertEquals("Time to check in", discreet.text)
            assertEquals("Done", discreet.pillActionLabel)
            assertFalse(discreet.includeWellbeingActions)
            assertNoSensitiveTerms(discreet)
            assertEquals("Done", discreet.pillActionLabel)
            assertFalse("taken" in discreet.pillActionLabel!!.lowercase())
            assertFalse("pill" in discreet.pillActionLabel!!.lowercase())
        }
    }

    @Test
    fun methodAndTemperatureRemindersStayNeutralWhenDiscreet() {
        val specs = listOf(
            ReminderNotificationSpec.Method(BirthControlNotice.PATCH_CHANGE),
            ReminderNotificationSpec.Method(BirthControlNotice.PATCH_OUT),
            ReminderNotificationSpec.Method(BirthControlNotice.RING_IN),
            ReminderNotificationSpec.Method(BirthControlNotice.RING_OUT),
            ReminderNotificationSpec.Method(BirthControlNotice.SHOT_SOON, leadDays = 3),
            ReminderNotificationSpec.Method(BirthControlNotice.SHOT_TODAY),
            ReminderNotificationSpec.Method(BirthControlNotice.REPLACEMENT_SOON, leadDays = 30, device = "implant"),
            ReminderNotificationSpec.Method(BirthControlNotice.REPLACEMENT_TODAY, device = "IUD"),
            ReminderNotificationSpec.Temperature,
        )
        val banned = listOf("patch", "ring", "shot", "implant", "iud", "temperature", "contracept")
        specs.forEach { spec ->
            val discreet = selectNotificationCopy(spec, discreet = true)
            assertEquals("Solene", discreet.title)
            assertEquals("Time to check in", discreet.text)
            assertNoSensitiveTerms(discreet)
            val blob = "${discreet.title} ${discreet.text} ${discreet.pillActionLabel.orEmpty()}".lowercase()
            banned.forEach { term -> assertFalse(blob.contains(term)) }
        }
        val full = selectNotificationCopy(ReminderNotificationSpec.Temperature, discreet = false)
        assertTrue(full.text.isNotEmpty())
        assertTrue("temperature" in "${full.title} ${full.text}".lowercase())
    }

    @Test
    fun discreetWellbeingDropsTheSymptomActions() {
        val discreet = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(WellbeingNotificationCopy("4,200 steps", "A short walk")),
            discreet = true,
        )
        assertFalse(discreet.includeWellbeingActions)
        assertEquals("Solene", discreet.title)
        val partner = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp("Sam"), discreet = true)
        assertFalse(partner.text.contains("Sam"))
        assertFalse(partner.text.contains("period"))
    }

    private fun assertNoSensitiveTerms(copy: NotificationCopy) {
        val combined = "${copy.title} ${copy.text}".lowercase()
        sensitiveTerms.forEach { term ->
            assertFalse("Unexpected sensitive term '$term' in '$combined'", term in combined)
        }
    }
}
