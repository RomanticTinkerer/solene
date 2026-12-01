package com.solene.app.data.insights

import org.junit.Assert.assertEquals
import org.junit.Test

class CycleChangesTest {

    @Test
    fun regularCyclesShowNothing() {
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(28, 27, 29, 28, 30, 28), 5, 12))
        assertEquals(emptyList<String>(), cycleChangeNotices(emptyList(), null, null))
    }

    @Test
    fun lastCycleOutsideAdultRange() {
        assertEquals(
            listOf("Your last cycle was 41 days, longer than the usual 21 to 35."),
            cycleChangeNotices(listOf(28, 41), null, null),
        )
        assertEquals(
            listOf("Your last cycle was 19 days, shorter than the usual 21 to 35."),
            cycleChangeNotices(listOf(28, 19), null, null),
        )
    }

    @Test
    fun lastCycleFarFromOwnMedian() {
        assertEquals(
            listOf("Your last cycle was 9 days longer than your usual 24."),
            cycleChangeNotices(listOf(24, 24, 25, 24, 33), null, null),
        )
        // 7 days off is still within the usual swing.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(30, 30, 30, 30, 23), null, null))
        // Needs at least 4 earlier cycles to know what is usual.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(24, 24, 24, 33), null, null))
    }

    @Test
    fun largeSwingAcrossRecentCycles() {
        assertEquals(
            listOf("Your cycle length has varied by 12 days over your last 6 cycles."),
            cycleChangeNotices(listOf(50, 22, 34, 26, 30, 28, 27), null, null),
        )
        // A 9 day spread is not flagged.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(24, 33, 28, 28), null, null))
    }

    @Test
    fun longPeriod() {
        assertEquals(
            listOf("Your last period lasted 9 days. Periods usually last up to 7."),
            cycleChangeNotices(listOf(28), 9, null),
        )
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(28), 7, null))
    }

    @Test
    fun noPeriodForNinetyDays() {
        assertEquals(
            listOf("It has been 90 days since your last period started."),
            cycleChangeNotices(emptyList(), null, 90),
        )
        assertEquals(emptyList<String>(), cycleChangeNotices(emptyList(), null, 89))
    }
}
