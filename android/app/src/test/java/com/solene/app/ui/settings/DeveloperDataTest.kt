package com.solene.app.ui.settings

import com.solene.app.data.prediction.CycleHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DeveloperDataTest {
    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun demoCyclesGiveTheirLengthsAndEndOnTheCurrentCycleDay() {
        val days = DemoCycles.days(today)
        val starts = CycleHistory.periodStarts(days, DemoCycles.currentStart(today), today)
        val cycles = CycleHistory.completedCycles(starts, emptyList(), DemoCycles.currentStart(today))

        assertEquals(DemoCycles.LENGTHS, cycles.map { it.length })
        assertEquals(today.minusDays(DemoCycles.CURRENT_CYCLE_DAY - 1L), starts.last())
        assertEquals(today, days.last().date)
        assertTrue(days.none { it.date.isAfter(today) })
        assertEquals(days.size, days.map { it.date }.distinct().size)
    }

    @Test
    fun everyDemoDayIsTaggedSoItNeverPassesAsRealData() {
        assertTrue(DemoCycles.days(today).all { it.tags == listOf(DemoCycles.TAG) })
    }

    @Test
    fun demoTemperatureRisesAfterOvulation() {
        val firstCycle = DemoCycles.days(today).take(DemoCycles.LENGTHS.first())
        val ovulation = DemoCycles.LENGTHS.first() - 14
        val before = firstCycle.take(ovulation + 1).mapNotNull { it.temperature }.max()
        val after = firstCycle.drop(ovulation + 1).mapNotNull { it.temperature }.min()
        assertTrue("$after should be above $before", after > before)
    }

    @Test
    fun cycleLengthsParseCommasAndSpaces() {
        assertEquals(listOf(28, 30, 27), parseCycleLengths("28, 30 27"))
        assertEquals(emptyList<Int>(), parseCycleLengths("  "))
    }

    @Test
    fun cycleLengthsRejectWordsAndOutOfRange() {
        assertNull(parseCycleLengths("28, abc"))
        assertNull(parseCycleLengths("17"))
        assertNull(parseCycleLengths("61"))
    }

    @Test
    fun historyCannotStartInTheFuture() {
        assertNotNull(cycleHistoryError(today.plusDays(1), "28", today))
        assertNotNull(cycleHistoryError(today, "28, 5", today))
        assertNull(cycleHistoryError(today, "", today))
    }

    @Test
    fun warningsNameTheLoggedDaysThatGo() {
        DevDataAction.entries.forEach { action ->
            assertTrue(devDataWarning(action, 42).contains("42 logged days"))
        }
        assertTrue(devDataWarning(DevDataAction.WIPE, 1).contains("1 logged day,"))
    }
}
