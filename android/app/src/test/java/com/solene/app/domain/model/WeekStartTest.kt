package com.solene.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek

class WeekStartTest {
    @Test
    fun theFirstOfTheMonthLandsInTheRightColumn() {
        // 1 December 2026 is a Tuesday.
        assertEquals(1, WeekStart.MONDAY.firstDay().columnsTo(DayOfWeek.TUESDAY))
        assertEquals(3, WeekStart.SATURDAY.firstDay().columnsTo(DayOfWeek.TUESDAY))
        assertEquals(2, WeekStart.SUNDAY.firstDay().columnsTo(DayOfWeek.TUESDAY))
        assertEquals(0, DayOfWeek.SUNDAY.columnsTo(DayOfWeek.SUNDAY))
    }
}
