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
