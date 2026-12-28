package com.solene.app.notifications

import com.solene.app.R
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class PartnerHeadsUpTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(LocalDateTime.parse("2026-10-07T08:00"), zone)
    private val today = now.toLocalDate()

    private fun nineOn(date: LocalDate) = date.atTime(9, 0).atZone(zone)

    @Test
    fun firesThreeDaysBeforeAtNine() {
        assertEquals(nineOn(today.plusDays(2)), partnerHeadsUpAt(now, today.plusDays(5), enabled = true))
    }

    @Test
    fun exactlyThreeDaysAwayFiresTodayIfNineIsStillAhead() {
        assertEquals(nineOn(today), partnerHeadsUpAt(now, today.plusDays(3), enabled = true))
        assertNull(partnerHeadsUpAt(now.withHour(10), today.plusDays(3), enabled = true))
    }

    @Test
    fun skipsWhenLessThanThreeDaysAway() {
        assertNull(partnerHeadsUpAt(now, today.plusDays(2), enabled = true))
    }

    @Test
    fun skipsWithoutAPredictionOrForAPastDate() {
        assertNull(partnerHeadsUpAt(now, null, enabled = true))
        assertNull(partnerHeadsUpAt(now, today.minusDays(4), enabled = true))
    }

    @Test
    fun skipsWhenTurnedOff() {
        assertNull(partnerHeadsUpAt(now, today.plusDays(5), enabled = false))
    }

    @Test
    fun copyFallsBackToYourPartner() {
        val named = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp("Sam"), discreet = false)
        assertEquals(text(R.string.notif_partner_named, "Sam"), named.text)
        val unnamed = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp(null), discreet = false)
        assertEquals(text(R.string.notif_partner_default), unnamed.text)
    }

    @Test
    fun discreetCopyStaysNeutral() {
        val discreet = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp("Sam"), discreet = true)
        assertEquals(text(R.string.app_name), discreet.title)
        assertEquals(text(R.string.notif_you_have_a_reminder), discreet.text)
    }
}
