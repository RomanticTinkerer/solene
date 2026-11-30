package com.solene.app.data.prediction

import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PredictionBacktestTest {

    private val first = LocalDate.of(2026, 1, 5)
    private val today = LocalDate.of(2026, 11, 30)
    private val profile = UserProfile(
        onboardingCompleted = true,
        lastPeriodDate = first,
        averageCycleLength = 28,
        averagePeriodLength = 4,
    )

    /** Four bleeding days at the start of each cycle, plus the period that closes the last one. */
    private fun daysFor(lengths: List<Int>): List<CycleDay> {
        val starts = lengths.runningFold(first) { start, length -> start.plusDays(length.toLong()) }
        return starts.flatMap { start ->
            (0L until 4L).map { CycleDay(date = start.plusDays(it), bleeding = BleedingIntensity.MEDIUM) }
        }
    }

    private fun cyclesFor(days: List<CycleDay>, setupLengths: List<Int> = emptyList()): List<CompletedCycle> {
        val starts = CycleHistory.periodStarts(days, first, today)
        return CycleHistory.completedCycles(starts, setupLengths, first)
    }

    @Test
    fun fourCyclesGiveThreeChecksWithinTheEngineClamp() {
        val days = daysFor(listOf(28, 29, 28, 30))
        val result = PredictionBacktest.run(cyclesFor(days), profile, days, TestModels.engine())
        assertEquals(3, result.checks.size)
        for (check in result.checks) {
            val earliest = check.start.plusDays(CyclePredictionEngine.MIN_CYCLE_LENGTH.toLong())
            val latest = check.start.plusDays(CyclePredictionEngine.MAX_CYCLE_LENGTH.toLong())
            assertTrue(check.predictedNextPeriod in earliest..latest)
        }
    }

    @Test
    fun matchesAHandWorkedExample() {
        // Without the model every check uses recentMedian: 28 vs 29, median(28, 29) = 28.5 -> 29 vs 28, 28 vs 30.
        val days = daysFor(listOf(28, 29, 28, 30))
        val result = PredictionBacktest.run(cyclesFor(days), profile, days, CyclePredictionEngine { null })
        assertEquals(listOf(1, 1, 2), result.checks.map { it.missDays })
        assertEquals(3, result.withinTwoDays)
        assertEquals(4.0 / 3, result.meanAbsoluteError, 1e-9)
    }

    @Test
    fun theCardNeedsThreeCompletedCycles() {
        val three = daysFor(listOf(28, 29, 28))
        val shown = PredictionBacktest.run(cyclesFor(three), profile, three, TestModels.engine())
        assertEquals(2, shown.checks.size)
        assertTrue(shown.checks.size >= PredictionBacktest.MIN_CHECKS_TO_SHOW)

        val one = daysFor(listOf(28))
        val hidden = PredictionBacktest.run(cyclesFor(one), profile, one, TestModels.engine())
        assertTrue(hidden.checks.size < PredictionBacktest.MIN_CHECKS_TO_SHOW)
    }

    @Test
    fun cyclesEnteredAtSetupAreNeverScored() {
        val days = daysFor(listOf(28, 29, 28, 30))
        val cycles = cyclesFor(days, setupLengths = listOf(27, 31))
        assertEquals(2, cycles.count { it.enteredAtSetup })

        val result = PredictionBacktest.run(cycles, profile, days, TestModels.engine())
        assertEquals(cycles.filterNot { it.enteredAtSetup }.map { it.start }, result.checks.map { it.start })
    }
}
