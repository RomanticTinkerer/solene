package com.solene.app.data.fertility

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FertilityRulesTest {

    private val previousStart = LocalDate.of(2026, 1, 1)
    private val currentStart = LocalDate.of(2026, 1, 29)

    /** Low temperatures through [ovulation], egg white for its last three days, then dry and high. */
    private fun cycle(start: LocalDate, days: Int, ovulation: Int = 14) = (1..days).map { day ->
        CycleDay(
            date = start.plusDays(day - 1L),
            bleeding = BleedingIntensity.MEDIUM.takeIf { day <= 4 },
            temperature = if (day <= ovulation) 36.4 else 36.8,
            mucus = when {
                day <= 4 -> null
                day in ovulation - 2..ovulation -> MucusQuality.EGG_WHITE
                else -> MucusQuality.DRY
            },
        )
    }

    private val logged = cycle(previousStart, 28) + cycle(currentStart, 21)
    private val starts = listOf(previousStart, currentStart)

    private fun on(cycleDay: Int, days: List<CycleDay> = logged) =
        FertilityRules.forDay(currentStart.plusDays(cycleDay - 1L), days, starts, SecondarySymptom.MUCUS)!!

    @Test
    fun followsThePhasesOfALoggedCycle() {
        assertNull(FertilityRules.forDay(previousStart.minusDays(1), logged, starts, SecondarySymptom.MUCUS))

        // previous cycle had a full shift → five infertile days, then fertile until the evening of day 17
        assertEquals(FertilityLevel.INFERTILE, on(1).level)
        assertEquals(1, on(5).phase)
        assertEquals(FertilityLevel.FERTILE, on(6).level)
        assertEquals(com.solene.app.R.string.fertility_shift_evening, on(17).text.id)
        assertEquals(3, on(18).phase)
        assertEquals(com.solene.app.R.string.fertility_rule_regular, (on(18).text.args.single() as com.solene.app.text.ResText).id)
    }

    @Test
    fun aGapSaysNothingAndIsNobodysPreviousCycle() {
        val gap = setOf(previousStart)
        fun inGap(date: LocalDate) = FertilityRules.forDay(date, logged, starts, SecondarySymptom.MUCUS, gap)
        assertNull(inGap(previousStart.plusDays(20)))
        assertTrue(FertilityRules.phasesForMonth(2026, 1, logged, starts, SecondarySymptom.MUCUS, gap).keys.all { it >= currentStart })
        assertEquals(setOf(currentStart), FertilityRules.measuredOvulationDays(logged, starts, SecondarySymptom.MUCUS, gap).keys)
        // Day 1 is infertile only because of the cycle before it. Without one it isn't.
        assertEquals(FertilityLevel.INFERTILE, on(1).level)
        assertEquals(FertilityLevel.FERTILE, inGap(currentStart)?.level)
        assertEquals(3, inGap(currentStart.plusDays(17))?.phase)
    }

    @Test
    fun excludedTemperaturesAreLeftOutOfTheRules() {
        val excluded = logged.map { if (it.date >= currentStart) it.copy(temperatureExcluded = true) else it }
        assertEquals(2, on(18, excluded).phase)
        assertEquals(com.solene.app.R.string.fertility_no_shift_log, on(18, excluded).text.id)
    }

    @Test
    fun monthPhasesComeFromTheRules() {
        // 30-day cycle starting 2 March, first high temperature on cycle day 16
        val start = LocalDate.of(2026, 3, 2)
        val days = cycle(start, 30, ovulation = 15)
        val phases = FertilityRules.phasesForMonth(2026, 3, days, listOf(start), SecondarySymptom.MUCUS)
        fun day(n: Int) = start.plusDays(n - 1L)

        assertNull(phases[LocalDate.of(2026, 3, 1)]) // before the first known period
        assertTrue(FertilityRules.phasesForMonth(2026, 2, days, listOf(start), SecondarySymptom.MUCUS).isEmpty())
        assertEquals(2, phases[day(18)]) // third high reading: fertile phase ends that evening
        assertTrue((19..30).all { phases[day(it)] == 3 })
        // same answer as the Home card's per-day rules
        (1..30).forEach { n ->
            assertEquals(FertilityRules.forDay(day(n), days, listOf(start), SecondarySymptom.MUCUS)?.phase, phases[day(n)])
        }
    }

    @Test
    fun lhOvulationIsTheDayAfterTheFirstPositiveOfARun() {
        fun lh(vararg positive: Int, negative: List<Int> = emptyList()) = FertilityRules.lhOvulationDays(
            positive.map { CycleDay(currentStart.plusDays(it - 1L), ovulationTest = TestResult.POSITIVE) } +
                negative.map { CycleDay(currentStart.plusDays(it - 1L), ovulationTest = TestResult.NEGATIVE) },
            starts,
        )[currentStart]

        assertEquals(14, lh(13, 14, 15, negative = listOf(12, 16)))
        // a positive while bleeding is skipped, the later surge still counts
        assertNull(lh(3))
        assertEquals(15, lh(3, 14))
        assertNull(lh(negative = listOf(12, 13)))
        // a positive after the cycle ended belongs to the next cycle
        val previous = FertilityRules.lhOvulationDays(
            listOf(CycleDay(currentStart.plusDays(13), ovulationTest = TestResult.POSITIVE)),
            starts,
        )
        assertEquals(mapOf(currentStart to 15), previous)
    }

    @Test
    fun lhEdgeCases() {
        fun lh(vararg positive: Int, cycleStart: LocalDate = currentStart) = FertilityRules.lhOvulationDays(
            positive.map { CycleDay(cycleStart.plusDays(it - 1L), ovulationTest = TestResult.POSITIVE) },
            starts,
        )[cycleStart]

        // two separate runs: the first surge wins
        assertEquals(12, lh(11, 12, 18, 19))
        // a run that began while bleeding is skipped as a whole, even the part after day 5
        assertNull(lh(4, 5, 6, 7))
        assertEquals(17, lh(4, 5, 6, 7, 16))
        // the in-progress cycle has no end, so a late surge still counts
        assertEquals(41, lh(40))
        // previous cycle is 28 days: a surge on day 27 means ovulation on its last day
        assertEquals(28, lh(27, cycleStart = previousStart))
        // a surge on the last day would put ovulation on the next period's first day
        assertNull(lh(28, cycleStart = previousStart))
    }
}
