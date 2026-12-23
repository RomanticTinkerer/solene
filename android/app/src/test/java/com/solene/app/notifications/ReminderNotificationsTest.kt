package com.solene.app.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.text.plural
import com.solene.app.text.text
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

    @Test
    fun dailyReminderUsesNeutralCopyWhenDiscreet() {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Daily, discreet = true)

        assertEquals(text(R.string.app_name), copy.title)
        assertEquals(text(R.string.notif_check_in), copy.text)
        assertFalse(copy.includeWellbeingActions)
        assertNoSensitiveTerms(copy)
    }

    @Test
    fun dailyReminderKeepsFullCopyWhenNotDiscreet() {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Daily, discreet = false)

        assertEquals(text(R.string.notif_log_today_title), copy.title)
        assertEquals(text(R.string.notif_log_today_text), copy.text)
        assertFalse(copy.includeWellbeingActions)
    }

    @Test
    fun periodReminderUsesNeutralCopyWhenDiscreet() {
        val copy = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(2), today = today),
            discreet = true,
        )

        assertEquals(text(R.string.app_name), copy.title)
        assertEquals(text(R.string.notif_you_have_a_reminder), copy.text)
        assertFalse(copy.includeWellbeingActions)
        assertNoSensitiveTerms(copy)
    }

    @Test
    fun fertileDaysReminderSaysNothingWhenDiscreet() {
        val spec = ReminderNotificationSpec.FertileDays(until = today.plusDays(5))
        val discreet = selectNotificationCopy(spec, discreet = true)
        assertEquals(text(R.string.app_name), discreet.title)
        assertEquals(text(R.string.notif_you_have_a_reminder), discreet.text)
        assertEquals(text(R.string.notif_fertile_title), selectNotificationCopy(spec, discreet = false).title)
    }

    @Test
    fun aFailedBackupIsOnlyNamedWhenNotDiscreet() {
        val spec = ReminderNotificationSpec.BackupFailed
        assertEquals(text(R.string.app_name), selectNotificationCopy(spec, discreet = true).title)
        assertEquals(text(R.string.notif_backup_failed_title), selectNotificationCopy(spec, discreet = false).title)
    }

    @Test
    fun periodReminderKeepsFullCopyWhenNotDiscreet() {
        val twoDays = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(2), today = today),
            discreet = false,
        )
        assertEquals(plural(R.plurals.notif_period_in_days, 2, 2), twoDays.title)
        assertEquals(text(R.string.notif_period_predicted, "Oct 12"), twoDays.text)
        assertFalse(twoDays.includeWellbeingActions)

        val oneDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.plusDays(1), today = today),
            discreet = false,
        )
        assertEquals(text(R.string.notif_period_tomorrow), oneDay.title)
        assertFalse(oneDay.includeWellbeingActions)

        val sameDay = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today, today = today),
            discreet = false,
        )
        assertEquals(text(R.string.notif_period_today), sameDay.title)
        assertFalse(sameDay.includeWellbeingActions)

        val overdue = selectNotificationCopy(
            ReminderNotificationSpec.Period(nextPeriod = today.minusDays(1), today = today),
            discreet = false,
        )
        assertEquals(text(R.string.notif_period_today), overdue.title)
        assertEquals(text(R.string.notif_period_predicted, "Oct 9"), overdue.text)
        assertFalse(overdue.includeWellbeingActions)
    }

    @Test
    fun wellbeingReminderDropsActionsAndUsesNeutralCopyWhenDiscreet() {
        val original = WellbeingNotificationCopy(
            title = text(R.string.notif_steps_today, "4,200", "7,000"),
            text = text(R.string.notif_walk),
        )

        val discreet = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(original),
            discreet = true,
        )
        assertEquals(text(R.string.app_name), discreet.title)
        assertEquals(text(R.string.notif_check_in), discreet.text)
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
            title = text(R.string.notif_how_was_today),
            text = text(R.string.notif_check_in_body),
        )
        val discreetFallback = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(fallback),
            discreet = true,
        )
        assertEquals(text(R.string.app_name), discreetFallback.title)
        assertEquals(text(R.string.notif_check_in), discreetFallback.text)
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
            PillPackDay(number = 1, activeDays = 1, breakDays = 0),
            PillPackDay(number = 12, activeDays = 21, breakDays = 7),
            PillPackDay(number = 24, activeDays = 24, breakDays = 4),
            PillPackDay(number = 28, activeDays = 28, breakDays = 0),
        )
        packs.forEach { day ->
            val full = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = false)
            assertEquals(text(R.string.notif_pill_title), full.title)
            assertEquals(text(R.string.notif_pill_text, day.number, day.activeDays), full.text)
            assertEquals(text(R.string.notif_taken), full.pillActionLabel)
            assertFalse(full.includeWellbeingActions)

            val discreet = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet = true)
            assertEquals(text(R.string.app_name), discreet.title)
            assertEquals(text(R.string.notif_you_have_a_reminder), discreet.text)
            assertEquals(text(R.string.notif_done), discreet.pillActionLabel)
            assertFalse(discreet.includeWellbeingActions)
            assertNoSensitiveTerms(discreet)
        }
    }

    @Test
    fun birthControlReminderThatComesLateSaysWhenItWasDue() {
        fun full(notice: BirthControlNotice, leadDays: Int, missedOn: LocalDate? = null) = selectNotificationCopy(
            ReminderNotificationSpec.Method(notice, leadDays, R.string.notif_device_iud, missedOn),
            discreet = false,
        )
        assertEquals(text(R.string.notif_shot_today_text), full(BirthControlNotice.SHOT_TODAY, 0).text)
        assertEquals(plural(R.plurals.notif_due_in, 2, 2), full(BirthControlNotice.SHOT_SOON, 2).text)
        listOf(BirthControlNotice.SHOT_SOON, BirthControlNotice.REPLACEMENT_SOON, BirthControlNotice.PATCH_CHANGE).forEach {
            assertEquals(text(R.string.notif_was_due, "Oct 5"), full(it, -5, LocalDate.of(2026, 10, 5)).text)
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
            ReminderNotificationSpec.Method(BirthControlNotice.REPLACEMENT_SOON, leadDays = 30, device = R.string.notif_device_implant),
            ReminderNotificationSpec.Method(BirthControlNotice.REPLACEMENT_TODAY, device = R.string.notif_device_iud),
            ReminderNotificationSpec.Temperature,
        )
        val banned = listOf("patch", "ring", "shot", "implant", "iud", "temperature", "contracept")
        specs.forEach { spec ->
            val discreet = selectNotificationCopy(spec, discreet = true)
            assertEquals(text(R.string.app_name), discreet.title)
            assertNoSensitiveTerms(discreet)
            if (spec is ReminderNotificationSpec.Method) {
                assertEquals(text(R.string.notif_you_have_a_reminder), discreet.text)
                assertEquals(text(R.string.notif_done), discreet.pillActionLabel)
            } else {
                assertEquals(text(R.string.notif_check_in), discreet.text)
                assertEquals(null, discreet.pillActionLabel)
            }
        }
        val full = selectNotificationCopy(ReminderNotificationSpec.Temperature, discreet = false)
        assertEquals(text(R.string.notif_temp_title), full.title)
        assertEquals(text(R.string.notif_temp_text), full.text)
    }

    @Test
    fun discreetWellbeingDropsTheSymptomActions() {
        val discreet = selectNotificationCopy(
            ReminderNotificationSpec.Wellbeing(
                WellbeingNotificationCopy(text(R.string.notif_steps_today, "4,200", "1"), text(R.string.notif_walk)),
            ),
            discreet = true,
        )
        assertFalse(discreet.includeWellbeingActions)
        assertEquals(text(R.string.app_name), discreet.title)
        val partner = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp("Sam"), discreet = true)
        assertEquals(text(R.string.notif_you_have_a_reminder), partner.text)
        assertTrue(partner.text.args.isEmpty())
    }

    private fun assertNoSensitiveTerms(copy: NotificationCopy) {
        val neutral = setOf(
            R.string.app_name,
            R.string.notif_check_in,
            R.string.notif_you_have_a_reminder,
            R.string.notif_done,
        )
        assertTrue(copy.title.id in neutral)
        assertTrue(copy.text.id in neutral)
        copy.pillActionLabel?.let { assertTrue(it.id in neutral && it.args.isEmpty()) }
    }
}
