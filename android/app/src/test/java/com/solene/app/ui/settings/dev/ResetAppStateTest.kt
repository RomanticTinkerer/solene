package com.solene.app.ui.settings.dev

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.PregnancyRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ResetAppStateTest {
    private val today = LocalDate.of(2026, 12, 7)
    private val nowMs = 1_000_000L

    @Test
    fun readsDefaultFlagsAsUnset() {
        val prefs = mutablePreferencesOf()
        val statuses = readAppStateFlags(prefs, today, nowMs)

        assertEquals(ResettableFlag.entries.size, statuses.size)
        assertTrue(statuses.none { it.isSet })
    }

    @Test
    fun readsAndResetsFlagsOneByOne() {
        val records = listOf(
            PregnancyRecord(
                id = "p1",
                lastPeriodDate = "2026-01-01",
                dueDate = "2026-10-08",
                endedDate = "2026-10-01",
                hideAfterEnd = true,
                outcome = "birth",
            ),
        )
        val prefs = mutablePreferencesOf(
            BLUETOOTH_ASKED_KEY to true,
            PreferenceKeys.WELLBEING_DISMISSED_DATE to today.toString(),
            PreferenceKeys.PERIOD_REMINDER_SENT_FOR to today.minusDays(12).toString(),
            PreferenceKeys.FERTILE_REMINDER_SENT_FOR to today.minusDays(12).toString(),
            PreferenceKeys.PILL_TAKEN_DATES to setOf(today.minusDays(1).toString(), today.toString()),
            PreferenceKeys.PREGNANCY_RECORDS to Json.encodeToString(records),
            APP_LOCK_FAILURES_KEY to 3,
            APP_LOCK_BLOCKED_UNTIL_KEY to nowMs + 15_000L,
        )

        val before = readAppStateFlags(prefs, today, nowMs).associateBy { it.flag }
        assertTrue(before.values.all { it.isSet })
        assertTrue(before.getValue(ResettableFlag.APP_LOCK_ATTEMPTS).valueText.contains("15s"))

        prefs.clearAppStateFlag(ResettableFlag.PILL_TAKEN_TODAY, today)
        val afterPill = readAppStateFlags(prefs, today, nowMs).associateBy { it.flag }
        assertFalse(afterPill.getValue(ResettableFlag.PILL_TAKEN_TODAY).isSet)
        // Earlier taken dates stay intact when only today's pill flag is cleared.
        assertEquals(setOf(today.minusDays(1).toString()), prefs[PreferenceKeys.PILL_TAKEN_DATES])

        prefs.clearAppStateFlag(ResettableFlag.ENDED_PREGNANCY_HIDDEN, today)
        val afterPregnancy = readAppStateFlags(prefs, today, nowMs).associateBy { it.flag }
        assertFalse(afterPregnancy.getValue(ResettableFlag.ENDED_PREGNANCY_HIDDEN).isSet)
        val decoded = Json.decodeFromString<List<PregnancyRecord>>(prefs[PreferenceKeys.PREGNANCY_RECORDS]!!)
        assertEquals(1, decoded.size)
        assertFalse(decoded.single().hideAfterEnd)
    }

    @Test
    fun clearAllResetsEveryOneTimeFlag() {
        val prefs = mutablePreferencesOf(
            BLUETOOTH_ASKED_KEY to true,
            PreferenceKeys.WELLBEING_DISMISSED_DATE to today.toString(),
            PreferenceKeys.PERIOD_REMINDER_SENT_FOR to today.toString(),
            PreferenceKeys.FERTILE_REMINDER_SENT_FOR to today.toString(),
            PreferenceKeys.PILL_TAKEN_DATES to setOf(today.toString()),
            APP_LOCK_FAILURES_KEY to 2,
            APP_LOCK_BLOCKED_UNTIL_KEY to nowMs + 5_000L,
        )

        prefs.clearAllAppStateFlags(today)

        val after = readAppStateFlags(prefs, today, nowMs)
        assertTrue(after.none { it.isSet })
    }
}
