package com.solene.app.ui.partner

import com.solene.app.R
import com.solene.app.data.partner.PartnerSnapshot
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerLookaheadTest {

    private val today = LocalDate.of(2026, 12, 16)

    @Test
    fun cycleModeMarksPeriodAndFertileWindow() {
        val lookahead = partnerLookahead(
            snapshot(
                period = "2026-12-18",
                fertile = listOf("2026-12-20", "2026-12-25"),
            ),
            today,
        )!!
        assertEquals(14, lookahead.days.size)
        assertEquals(today, lookahead.days.first().date)
        assertEquals(today.plusDays(13), lookahead.days.last().date)
        assertTrue(day(lookahead, 16).today)
        assertFalse(day(lookahead, 17).expectedPeriod)
        assertTrue(day(lookahead, 18).expectedPeriod)
        assertFalse(day(lookahead, 18).fertile)
        assertTrue(day(lookahead, 20).expectedPeriod)
        assertTrue(day(lookahead, 20).fertile)
        assertTrue(day(lookahead, 22).expectedPeriod)
        assertFalse(day(lookahead, 23).expectedPeriod)
        assertTrue(day(lookahead, 23).fertile)
        assertTrue(day(lookahead, 25).fertile)
        assertFalse(day(lookahead, 26).fertile)
        assertFalse(lookahead.days.any { it.nextWeek })
        assertNull(lookahead.pregnancyWeek)
        val phrases = cycleSummaryPhrases(today, lookahead.days).map { it.res }
        assertTrue(phrases.contains(R.string.partner_lookahead_period_span))
        assertTrue(phrases.contains(R.string.partner_lookahead_fertile_span))
    }

    @Test
    fun cycleModeWithOnlyPeriodShared() {
        val lookahead = partnerLookahead(snapshot(period = "2026-12-18"), today)!!
        assertTrue(day(lookahead, 18).expectedPeriod)
        assertTrue(day(lookahead, 22).expectedPeriod)
        assertFalse(day(lookahead, 23).expectedPeriod)
        assertFalse(lookahead.days.any { it.fertile })
        val phrases = cycleSummaryPhrases(today, lookahead.days).map { it.res }
        assertFalse(phrases.contains(R.string.partner_lookahead_fertile_span))
        assertFalse(phrases.contains(R.string.partner_lookahead_fertile_one))
        assertTrue(phrases.contains(R.string.partner_lookahead_period_span))
    }

    @Test
    fun cycleModeWithNothingUpcomingSharedReturnsNull() {
        assertNull(
            partnerLookahead(
                snapshot().copy(phase = 2, bleeding = true, symptoms = listOf("Cramps")),
                today,
            ),
        )
        assertNull(partnerLookahead(snapshot(period = "not-a-date"), today))
        // A period that was expected yesterday: Solene doesn't know if it came, so nothing is marked.
        assertNull(partnerLookahead(snapshot(period = "2026-12-15"), today))
        assertNull(partnerLookahead(snapshot(fertile = listOf("2026-12-20")), today))
    }

    @Test
    fun pregnancyWeekRolloverInsideFourteenDays() {
        val lookahead = partnerLookahead(
            snapshot(at = "2026-12-10T09:00:00Z", week = 12),
            today,
        )!!
        assertEquals(12, lookahead.pregnancyWeek)
        assertEquals(1, lookahead.trimester)
        assertEquals(28, lookahead.weeksLeft)
        assertEquals(
            listOf(LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 24)),
            lookahead.days.filter { it.nextWeek }.map { it.date },
        )
        assertTrue(day(lookahead, 16).today)
        assertFalse(day(lookahead, 16).nextWeek)
        assertFalse(lookahead.days.any { it.expectedPeriod || it.fertile })
        assertEquals(R.string.partner_trimester_first, trimesterRes(lookahead.trimester!!))
        assertEquals(R.plurals.partner_weeks_left, weeksLeftPhrase(lookahead.pregnancyWeek!!).plural)
        assertEquals(28, weeksLeftPhrase(lookahead.pregnancyWeek!!).quantity)
        assertTrue(lookahead.days.any { it.nextWeek })
    }

    @Test
    fun weeksCountFromTheRealPregnancyDay() {
        // Shared at 20w5d, so week 21 starts two days later, not seven.
        val shared = snapshot(at = "2026-12-14T09:00:00Z", day = 20 * 7 + 5 + 1, week = 20)
        val now = partnerLookahead(shared, today)!!
        assertEquals(21, now.pregnancyWeek)
        assertFalse(day(now, 16).nextWeek)
        assertEquals(listOf(LocalDate.of(2026, 12, 23)), now.days.filter { it.nextWeek }.map { it.date })
        val before = partnerLookahead(shared, today.minusDays(1))!!
        assertEquals(20, before.pregnancyWeek)
        assertEquals(
            listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 23)),
            before.days.filter { it.nextWeek }.map { it.date },
        )
        // A share date ahead of this phone keeps the week and still finds the next real one.
        val ahead = partnerLookahead(shared.copy(at = "2026-12-20T09:00:00Z"), today)!!
        assertEquals(20, ahead.pregnancyWeek)
        assertEquals(listOf(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 29)), ahead.days.filter { it.nextWeek }.map { it.date })
    }

    @Test
    fun periodAlreadyUnderwayStillFillsTheFirstStripDays() {
        val lookahead = partnerLookahead(
            snapshot(period = "2026-12-13", fertile = listOf("2026-12-16", "2026-12-18")),
            today,
        )!!
        assertTrue(day(lookahead, 16).expectedPeriod && day(lookahead, 16).fertile)
        assertTrue(day(lookahead, 17).expectedPeriod && day(lookahead, 17).fertile)
        assertFalse(day(lookahead, 18).expectedPeriod)
        assertTrue(day(lookahead, 18).fertile)
        assertFalse(day(lookahead, 19).expectedPeriod || day(lookahead, 19).fertile)
    }

    @Test
    fun badFertileListsAreDroppedWithoutHidingARealPeriod() {
        assertNull(fertileRange(snapshot(fertile = listOf("2026-12-20"))))
        assertNull(fertileRange(snapshot(fertile = listOf("2026-12-18", "2026-12-20", "2026-12-22"))))
        assertNull(fertileRange(snapshot(fertile = listOf("2026-12-25", "2026-12-20"))))
        assertNull(fertileRange(snapshot(fertile = listOf("nope", "2026-12-20"))))
        assertNull(partnerLookahead(snapshot(period = "not-a-date", fertile = listOf("2026-12-25", "2026-12-20")), today))
        val lookahead = partnerLookahead(
            snapshot(period = "2026-12-18", fertile = listOf("2026-12-25", "2026-12-20")),
            today,
        )!!
        assertTrue(lookahead.days.any { it.expectedPeriod })
        assertFalse(lookahead.days.any { it.fertile })
    }

    @Test
    fun stalePregnancyRollsTheWeekWithoutMarkingTodayAsNext() {
        val lookahead = partnerLookahead(snapshot(at = "2026-11-25T09:00:00Z", week = 20), today)!!
        assertEquals(23, lookahead.pregnancyWeek)
        assertEquals(17, lookahead.weeksLeft)
        assertEquals(2, lookahead.trimester)
        assertFalse(lookahead.days.first().nextWeek)
        assertEquals(listOf(LocalDate.of(2026, 12, 23)), lookahead.days.filter { it.nextWeek }.map { it.date })
        assertEquals(R.plurals.partner_weeks_left, weeksLeftPhrase(lookahead.pregnancyWeek!!).plural)
        assertEquals(17, weeksLeftPhrase(lookahead.pregnancyWeek!!).quantity)
        assertFalse(lookahead.days.first().nextWeek)
    }

    @Test
    fun futureShareDoesNotRewindTheWeekOrInventANextWeek() {
        val lookahead = partnerLookahead(snapshot(at = "2026-12-30T09:00:00Z", week = 10), today)!!
        assertEquals(10, lookahead.pregnancyWeek)
        assertEquals(30, lookahead.weeksLeft)
        assertFalse(lookahead.days.any { it.nextWeek })
        assertEquals(10, lookahead.pregnancyWeek)
        assertFalse(lookahead.days.any { it.nextWeek })
    }

    @Test
    fun weekFortyAndPastDueDoNotSayZeroWeeksLeft() {
        fun week(n: Int) = partnerLookahead(snapshot(week = n), today)!!
        assertEquals(0, week(40).weeksLeft)
        assertEquals(0, week(41).weeksLeft)
        assertEquals(0, week(42).weeksLeft)
        assertEquals(R.plurals.partner_weeks_left, weeksLeftPhrase(39).plural)
        assertEquals(1, weeksLeftPhrase(39).quantity)
        assertEquals(R.string.partner_due_this_week, weeksLeftPhrase(40).res)
        assertEquals(0, weeksLeftPhrase(40).plural)
        assertEquals(R.string.partner_trimester_third, trimesterRes(week(40).trimester!!))
        assertEquals(R.string.partner_past_due_week, weeksLeftPhrase(41).res)
        assertEquals(R.string.partner_past_due_week, weeksLeftPhrase(42).res)
        assertEquals(0, weeksLeftPhrase(42).plural)
        assertEquals(3, week(42).trimester)
    }

    @Test
    fun staleCycleSnapshotKeepsAbsolutePeriodDates() {
        assertNull(partnerLookahead(snapshot(at = "2026-11-25T09:00:00Z", period = "2026-11-20"), today))
        val lookahead = partnerLookahead(
            snapshot(at = "2026-11-25T09:00:00Z", period = "2026-12-20"),
            today,
        )!!
        assertFalse(day(lookahead, 19).expectedPeriod)
        assertTrue(day(lookahead, 20).expectedPeriod)
        assertTrue(day(lookahead, 24).expectedPeriod)
        assertFalse(day(lookahead, 25).expectedPeriod)
    }

    @Test
    fun shareDatedAheadOfThisPhoneIsNotCalledToday() {
        val ahead = LocalDate.of(2026, 12, 19)
        val stale = LocalDate.of(2026, 11, 25)
        assertEquals(0L, partnerDaysSinceShare(ahead, today))
        assertEquals(1L, partnerDaysSinceShare(today.minusDays(1), today))
        assertEquals(21L, partnerDaysSinceShare(stale, today))
        assertEquals(R.string.partner_as_of_today, partnerAsOfCaption(today, today).res)
        val yesterday = partnerAsOfCaption(today.minusDays(1), today)
        assertEquals(R.plurals.partner_as_of_days_ago, yesterday.plural)
        assertEquals(1, yesterday.quantity)
        assertEquals(21, partnerAsOfCaption(stale, today).quantity)
        val futureCaption = partnerAsOfCaption(ahead, today)
        assertEquals(R.plurals.partner_as_of_days_ahead, futureCaption.plural)
        assertEquals(3, futureCaption.quantity)
        assertEquals(0, futureCaption.res)
        assertEquals(R.string.partner_on_period_today, partnerBleedingLine(today, today).res)
        assertEquals(R.string.partner_on_period_on_date, partnerBleedingLine(ahead, today).res)
        assertEquals(R.string.partner_was_on_period, partnerBleedingLine(stale, today).res)
    }

    private fun day(lookahead: PartnerLookahead, dayOfMonth: Int) =
        lookahead.days.first { it.date.dayOfMonth == dayOfMonth }

    private fun snapshot(
        at: String = "2026-12-16T09:00:00Z",
        day: Int = 14,
        period: String? = null,
        fertile: List<String>? = null,
        week: Int? = null,
    ) = PartnerSnapshot(at = at, day = day, period = period, fertile = fertile, week = week)
}
