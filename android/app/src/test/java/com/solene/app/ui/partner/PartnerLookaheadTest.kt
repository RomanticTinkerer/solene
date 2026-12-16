package com.solene.app.ui.partner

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
        assertTrue(lookahead.summary.contains("estimate"))
        assertTrue(lookahead.summary.contains("Fertile window"))
    }

    @Test
    fun cycleModeWithOnlyPeriodShared() {
        val lookahead = partnerLookahead(snapshot(period = "2026-12-18"), today)!!
        assertTrue(day(lookahead, 18).expectedPeriod)
        assertTrue(day(lookahead, 22).expectedPeriod)
        assertFalse(day(lookahead, 23).expectedPeriod)
        assertFalse(lookahead.days.any { it.fertile })
        assertFalse(lookahead.summary.contains("Fertile"))
        assertTrue(lookahead.summary.contains("estimate"))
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
        assertTrue(lookahead.summary.contains("Week 12"))
        assertTrue(lookahead.summary.contains("first trimester"))
        assertTrue(lookahead.summary.contains("about 28 weeks left"))
        assertTrue(lookahead.summary.contains("Next pregnancy week"))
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
        assertTrue(lookahead.summary.contains("Week 23"))
        assertTrue(lookahead.summary.contains("about 17 weeks left"))
        assertFalse(lookahead.summary.contains("16") && lookahead.summary.contains("Next pregnancy week on 16"))
    }

    @Test
    fun futureShareDoesNotRewindTheWeekOrInventANextWeek() {
        val lookahead = partnerLookahead(snapshot(at = "2026-12-30T09:00:00Z", week = 10), today)!!
        assertEquals(10, lookahead.pregnancyWeek)
        assertEquals(30, lookahead.weeksLeft)
        assertFalse(lookahead.days.any { it.nextWeek })
        assertTrue(lookahead.summary.contains("Week 10"))
        assertFalse(lookahead.summary.contains("Next pregnancy week"))
    }

    @Test
    fun weekFortyAndPastDueDoNotSayZeroWeeksLeft() {
        fun week(n: Int) = partnerLookahead(snapshot(week = n), today)!!
        assertEquals(0, week(40).weeksLeft)
        assertEquals(0, week(41).weeksLeft)
        assertEquals(0, week(42).weeksLeft)
        assertTrue(week(39).summary.contains("about 1 week left"))
        assertTrue(week(40).summary.contains("due this week"))
        assertTrue(week(40).summary.contains("third trimester"))
        assertFalse(week(40).summary.contains("past the due week"))
        assertFalse(week(40).summary.contains("0 week"))
        assertTrue(week(41).summary.contains("past the due week"))
        assertTrue(week(42).summary.contains("past the due week"))
        assertFalse(week(42).summary.contains("due this week"))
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
        assertTrue(partnerAsOfCaption(today, today).endsWith("today"))
        assertTrue(partnerAsOfCaption(today.minusDays(1), today).contains("1 day ago"))
        assertTrue(partnerAsOfCaption(stale, today).contains("21 days ago"))
        val futureCaption = partnerAsOfCaption(ahead, today)
        assertTrue(futureCaption.contains("3 days ahead of this phone"))
        assertFalse(futureCaption.endsWith("today"))
        assertEquals("On their period today", partnerBleedingLine(today, today))
        assertFalse(partnerBleedingLine(ahead, today).contains("today"))
        assertFalse(partnerBleedingLine(ahead, today).contains("Was"))
        assertTrue(partnerBleedingLine(stale, today).startsWith("Was"))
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
