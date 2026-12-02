package com.solene.app.data.insights

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TrackingGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PerimenopauseTest {

    private val today = LocalDate.of(2026, 12, 2)

    @Test
    fun onlyBuiltInPerimenopauseMode() {
        assertNull(perimenopauseSummary(TrackingGoal.CYCLE, emptyList(), null, today))
        assertNull(perimenopauseSummary(TrackingGoal.TRYING_TO_CONCEIVE, emptyList(), null, today))
        val days = listOf(CycleDay(today.minusDays(40), bleeding = BleedingIntensity.MEDIUM))
        assertEquals(40, perimenopauseSummary(TrackingGoal.PERIMENOPAUSE, days, null, today)?.daysSinceLastPeriod)
    }

    @Test
    fun daysAndMonthsSinceLastPeriodAndTwelveMonthLine() {
        val almost = perimenopauseSummary(emptyList(), listOf(today.minusMonths(12).plusDays(1)), today)
        assertEquals(11, almost.monthsSinceLastPeriod)
        assertFalse(almost.reachedTwelveMonths)
        assertTrue("You can still get pregnant until you have gone 12 months without a period." in almost.lines())

        val reached = perimenopauseSummary(emptyList(), listOf(today.minusMonths(12)), today)
        assertEquals(365, reached.daysSinceLastPeriod)
        assertTrue(reached.reachedTwelveMonths)
        assertTrue(reached.lines().any { it.startsWith("You have gone 12 months in a row") && it.endsWith("Talk to your doctor to confirm.") })
        assertFalse(reached.lines().any { it.startsWith("You can still get pregnant") })

        val none = perimenopauseSummary(emptyList(), emptyList(), today)
        assertNull(none.daysSinceLastPeriod)
        assertFalse(none.reachedTwelveMonths)
    }

    @Test
    fun cycleSpreadNeedsThreeCyclesAndCountsSkipped() {
        fun starts(vararg lengths: Long): List<LocalDate> =
            lengths.reversed().runningFold(today.minusDays(5)) { d, len -> d.minusDays(len) }.reversed()

        val two = perimenopauseSummary(emptyList(), starts(30, 40), today)
        assertNull(two.shortestCycle)
        assertFalse(two.lines().any { it.startsWith("Your last") })

        // 8 cycles, only the last 6 count
        val many = perimenopauseSummary(emptyList(), starts(20, 100, 28, 65, 35, 90, 24, 31), today)
        assertEquals(6, many.cyclesCounted)
        assertEquals(24, many.shortestCycle)
        assertEquals(90, many.longestCycle)
        assertEquals(2, many.skippedCycles)
        assertTrue("Your last 6 cycles were 24 to 90 days long. 2 of them went over 60 days." in many.lines())
    }

    @Test
    fun symptomCountsComparedWithThe30DaysBefore() {
        fun day(daysAgo: Long, vararg s: Symptom, mood: Boolean = false) =
            CycleDay(today.minusDays(daysAgo), symptoms = s.toList(), moods = if (mood) listOf(Mood.TIRED) else emptyList())
        val days =
            (0L..9).map { day(it, Symptom.HOT_FLASHES) } + // 10 now
                (30L..33).map { day(it, Symptom.HOT_FLASHES) } + // 4 before
                (0L..4).map { day(10 + it, Symptom.BRAIN_FOG, mood = true) } + // 5 now
                (30L..34).map { day(it + 10, Symptom.BRAIN_FOG) } + // 5 before
                day(20, Symptom.JOINT_PAIN) + // 1 now
                (30L..38).map { day(it, Symptom.JOINT_PAIN) } + // 9 before
                day(60, Symptom.NIGHT_SWEATS) + // outside both windows
                day(1, Symptom.ACNE) // not tracked here

        val s = perimenopauseSummary(days, emptyList(), today).symptoms
        assertEquals(listOf("Hot flashes", "Brain fog", "Moods logged", "Joint pain"), s.map { it.label })
        assertEquals("more than the 30 days before", s[0].trend)
        assertEquals("about the same as the 30 days before", s[1].trend)
        assertEquals(0, s[2].previousCount)
        assertEquals("fewer than the 30 days before", s[3].trend)

        val lines = perimenopauseSummary(days, emptyList(), today).lines()
        assertTrue("Hot flashes: 10 days in the last 30, more than the 30 days before." in lines)
        assertFalse(lines.any { it.startsWith("Joint pain") }) // only the top 3
    }
}
