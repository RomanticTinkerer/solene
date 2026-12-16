package com.solene.app.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CalendarNavigationTest {

    @Test
    fun monthJumpLandsOnTheTargetMonth() {
        val cases = listOf(
            YearMonth.of(2026, 12) to LocalDate.of(2026, 12, 31),
            YearMonth.of(2026, 1) to LocalDate.of(2027, 1, 1),
            YearMonth.of(2026, 6) to LocalDate.of(2024, 3, 15),
            YearMonth.of(2026, 1) to LocalDate.of(2026, 3, 1),
            YearMonth.of(1990, 6) to LocalDate.of(2099, 11, 30),
        )
        cases.forEach { (from, date) ->
            val delta = monthsTo(from, date)
            assertEquals(YearMonth.from(date), from.plusMonths(delta.toLong()))
        }
        // Jan 31 to March is two months. Counting from the day, not the month, would say one.
        val from = YearMonth.of(2026, 1)
        assertEquals(2, monthsTo(from, LocalDate.of(2026, 3, 1)))
        assertEquals(YearMonth.of(2026, 3), from.plusMonths(2))
    }

    @Test
    fun sameDayRefreshKeepsTheOpenedMonth() {
        val opened = YearMonth.of(2024, 3)
        val today = LocalDate.of(2026, 12, 16)
        assertEquals(opened, keptMonth(opened, today, today))
        assertEquals(YearMonth.of(2026, 12), keptMonth(opened, today, today.plusDays(1)))
    }

    @Test
    fun diagonalDragScrollsAndAHorizontalDragChangesMonth() {
        assertEquals(MonthSwipe.Undecided, monthSwipe(4f, 6f, slop = 18f, threshold = 56f))
        assertEquals(MonthSwipe.Vertical, monthSwipe(20f, 80f, slop = 18f, threshold = 56f))
        assertEquals(MonthSwipe.Vertical, monthSwipe(40f, 40f, slop = 18f, threshold = 56f))
        assertEquals(MonthSwipe.Horizontal, monthSwipe(40f, 8f, slop = 18f, threshold = 56f))
        assertEquals(MonthSwipe.Next, monthSwipe(-80f, 10f, slop = 18f, threshold = 56f))
        assertEquals(MonthSwipe.Previous, monthSwipe(80f, 10f, slop = 18f, threshold = 56f))
    }
}
