package com.solene.app.notifications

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
    fun datesBeforeTheStartHaveNoPackDay() {
        assertNull(day(-1))
        assertNull(pillPackDay(start, 0, 7, start))
    }

    @Test
    fun statusText() {
        assertEquals("Pill 12 of 21 today, taken", pillStatusText(day(11), taken = true))
        assertEquals("Pill 12 of 21 today", pillStatusText(day(11), taken = false))
        assertEquals("Break day 2 of 7 today", pillStatusText(day(22), taken = false))
        assertEquals("Your pack starts later", pillStatusText(null, taken = false))
    }
}
