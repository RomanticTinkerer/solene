package com.solene.app.notifications

import com.solene.app.R
import com.solene.app.text.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PillPackTest {

    private val start = LocalDate.of(2026, 11, 1)

    private fun day(offset: Long, active: Int = 21, breakDays: Int = 7) =
        pillPackDay(start, active, breakDays, start.plusDays(offset))

    @Test
    fun firstDayIsPillOne() {
        val first = day(0)!!
        assertEquals(1, first.number)
        assertTrue(first.isActive)
    }

    @Test
    fun lastActiveDayAndFirstBreakDay() {
        assertEquals(21, day(20)!!.number)
        assertTrue(day(20)!!.isActive)
        val firstBreak = day(21)!!
        assertFalse(firstBreak.isActive)
        assertEquals(1, firstBreak.breakNumber)
        assertEquals(7, day(27)!!.breakNumber)
    }

    @Test
    fun wrapsIntoTheNextPack() {
        assertEquals(1, day(28)!!.number)
        assertTrue(day(28)!!.isActive)
        assertEquals(12, day(28 * 3 + 11)!!.number)
    }

    @Test
    fun noBreakPackIsAlwaysActive() {
        assertTrue(day(27, active = 28, breakDays = 0)!!.isActive)
        assertEquals(1, day(28, active = 28, breakDays = 0)!!.number)
    }

    @Test
    fun singlePillContinuousPackIsAlwaysPillOneOfOne() {
        listOf(0L, 1L, 30L, 300L).forEach { offset ->
            val d = day(offset, active = 1, breakDays = 0)!!
            assertEquals(1, d.number)
            assertEquals(1, d.activeDays)
            assertEquals(0, d.breakDays)
            assertTrue(d.isActive)
        }
    }

    @Test
    fun twentyFourPlusFourPackAndLongGaps() {
        val lastActive = day(23, active = 24, breakDays = 4)!!
        assertEquals(24, lastActive.number)
        assertTrue(lastActive.isActive)

        val firstBreak = day(24, active = 24, breakDays = 4)!!
        assertFalse(firstBreak.isActive)
        assertEquals(1, firstBreak.breakNumber)

        val lastBreak = day(27, active = 24, breakDays = 4)!!
        assertFalse(lastBreak.isActive)
        assertEquals(4, lastBreak.breakNumber)

        assertEquals(1, day(28, active = 24, breakDays = 4)!!.number)

        // 300 % 28 == 20 -> day number 21 across 28-day packs; 305 % 28 == 25 -> day number 26.
        val gap24Plus4 = day(300, active = 24, breakDays = 4)!!
        assertEquals(21, gap24Plus4.number)
        assertTrue(gap24Plus4.isActive)

        val gap28Plus0 = day(300, active = 28, breakDays = 0)!!
        assertEquals(21, gap28Plus0.number)
        assertTrue(gap28Plus0.isActive)

        val gap21Plus7Active = day(300, active = 21, breakDays = 7)!!
        assertEquals(21, gap21Plus7Active.number)
        assertTrue(gap21Plus7Active.isActive)

        val gap21Plus7Break = day(305, active = 21, breakDays = 7)!!
        assertFalse(gap21Plus7Break.isActive)
        assertEquals(5, gap21Plus7Break.breakNumber)
    }

    @Test
    fun datesBeforeTheStartAndInvalidPackCountsHaveNoPackDay() {
        assertNull(day(-1))
        assertNull(day(-30))
        assertNull(pillPackDay(start, 0, 7, start))
        assertNull(pillPackDay(start, -1, 7, start))
        assertNull(pillPackDay(start, 21, -1, start))
    }

    @Test
    fun statusText() {
        assertEquals(text(R.string.pill_taken_today, 12, 21), pillStatusText(day(11), taken = true))
        assertEquals(text(R.string.pill_today, 12, 21), pillStatusText(day(11), taken = false))
        assertEquals(text(R.string.pill_break_day, 2, 7), pillStatusText(day(22), taken = false))
        assertEquals(text(R.string.pill_break_day, 2, 7), pillStatusText(day(22), taken = true))
        assertEquals(text(R.string.pill_today, 1, 1), pillStatusText(day(0, active = 1, breakDays = 0), taken = false))
        assertEquals(text(R.string.pill_starts_later), pillStatusText(null, taken = false))
        assertEquals(text(R.string.pill_starts_later), pillStatusText(null, taken = true))
    }

    @Test
    fun continuousPackCrossesLeapDayAndTheNewYear() {
        val leap = pillPackDay(LocalDate.of(2024, 2, 28), 28, 0, LocalDate.of(2024, 2, 29))!!
        assertEquals(2, leap.number)
        assertTrue(leap.isActive)
        val newYear = pillPackDay(LocalDate.of(2025, 12, 30), 21, 0, LocalDate.of(2026, 1, 2))!!
        assertEquals(4, newYear.number)
        assertTrue(newYear.isActive)
        assertNull(pillPackDay(LocalDate.of(2026, 6, 1), 21, 0, LocalDate.of(2026, 5, 31)))
    }
}
