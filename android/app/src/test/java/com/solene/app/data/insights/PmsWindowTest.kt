package com.solene.app.data.insights

import com.solene.app.domain.model.CompletedCycle
import com.solene.app.R
import com.solene.app.domain.model.CycleDay
import com.solene.app.text.plural
import com.solene.app.text.text
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PmsWindowTest {

    private val base = LocalDate.of(2026, 1, 1)

    @Test
    fun medianLeadFromThreeCyclesUsesEarliestLogWithinTenDays() {
        val cycles = listOf(
            CompletedCycle(start = base, length = 28),
            CompletedCycle(start = base.plusDays(28), length = 30),
            CompletedCycle(start = base.plusDays(58), length = 29),
        )
        // Next starts: day 28, day 58, day 87
        val days = listOf(
            // Cycle 1: earliest in 10d window is 6 days before (day 22), plus later log 2 days before
            CycleDay(date = base.plusDays(22), moods = listOf(Mood.IRRITABLE)),
            CycleDay(date = base.plusDays(26), pain = listOf(PainType.CRAMPS)),
            // Cycle 2: 3 days before (day 55)
            CycleDay(date = base.plusDays(55), symptoms = listOf(Symptom.CRAVINGS)),
            // Cycle 3: 5 days before (day 82)
            CycleDay(date = base.plusDays(82), pain = listOf(PainType.BLOATING)),
        )

        // Leads: [6, 3, 5] -> median 5
        assertEquals(5, personalPmsLeadDays(days, cycles))
    }

    @Test
    fun returnsNullWithFewerThanThreeCyclesWithPmsLogs() {
        val twoCycles = listOf(
            CompletedCycle(start = base, length = 28),
            CompletedCycle(start = base.plusDays(28), length = 28),
        )
        val twoCycleDays = listOf(
            CycleDay(date = base.plusDays(24), moods = listOf(Mood.SAD)),
            CycleDay(date = base.plusDays(52), moods = listOf(Mood.TIRED)),
        )
        assertNull(personalPmsLeadDays(twoCycleDays, twoCycles))

        val threeCyclesOnlyTwoWithPms = twoCycles + CompletedCycle(start = base.plusDays(56), length = 28)
        val nonPmsThirdCycle = twoCycleDays + CycleDay(
            date = base.plusDays(80),
            moods = listOf(Mood.HAPPY),
            pain = listOf(PainType.NAUSEA),
            symptoms = listOf(Symptom.DIZZINESS),
        )
        assertNull(personalPmsLeadDays(nonPmsThirdCycle, threeCyclesOnlyTwoWithPms))
    }

    @Test
    fun ignoresLogsMoreThanTenDaysBeforePeriodAndOnPeriodStart() {
        val cycles = listOf(
            CompletedCycle(start = base, length = 28),
            CompletedCycle(start = base.plusDays(28), length = 28),
            CompletedCycle(start = base.plusDays(56), length = 28),
        )
        val days = listOf(
            // Cycle 1: 11 days before day 28 is day 17 -> ignored; valid log 4 days before (day 24)
            CycleDay(date = base.plusDays(17), moods = listOf(Mood.ANXIOUS)),
            CycleDay(date = base.plusDays(24), pain = listOf(PainType.BREAST_TENDERNESS)),
            // Cycle 2: 10 days before day 56 is day 46 -> boundary included (lead = 10)
            CycleDay(date = base.plusDays(46), symptoms = listOf(Symptom.ACNE)),
            // Cycle 3: only on day 84 (0 days before) and day 73 (11 days before) -> ignored
            CycleDay(date = base.plusDays(73), pain = listOf(PainType.HEADACHE)),
            CycleDay(date = base.plusDays(84), pain = listOf(PainType.CRAMPS)),
        )
        // Only 2 valid cycles -> null
        assertNull(personalPmsLeadDays(days, cycles))

        // Add a valid PMS log inside cycle 3 (2 days before day 84 = day 82)
        val withThirdValid = days + CycleDay(date = base.plusDays(82), symptoms = listOf(Symptom.INSOMNIA))
        // Leads: [4, 10, 2] -> median 4
        assertEquals(4, personalPmsLeadDays(withThirdValid, cycles))
    }

    @Test
    fun leadIsCountedBackFromEachCyclesOwnEnd() {
        // a 21-day and a 40-day cycle, then a 28-day one
        val cycles = listOf(
            CompletedCycle(start = base, length = 21),
            CompletedCycle(start = base.plusDays(21), length = 40),
            CompletedCycle(start = base.plusDays(61), length = 28),
        )
        val days = listOf(
            CycleDay(date = base.plusDays(21 - 4), moods = listOf(Mood.SAD)),
            CycleDay(date = base.plusDays(61 - 7), moods = listOf(Mood.SAD)),
            // logged on the next period's first day: not PMS
            CycleDay(date = base.plusDays(61), moods = listOf(Mood.SAD)),
            CycleDay(date = base.plusDays(89 - 5), moods = listOf(Mood.SAD)),
        )
        // leads 4, 7, 5
        assertEquals(5, personalPmsLeadDays(days, cycles))
    }

    @Test
    fun evenCountMedianRoundsHalfUp() {
        val cycles = (0..3).map { CompletedCycle(start = base.plusDays(it * 28L), length = 28) }
        val days = listOf(2, 3, 4, 5).mapIndexed { i, lead ->
            CycleDay(date = base.plusDays((i + 1) * 28L - lead), pain = listOf(PainType.BLOATING))
        }
        // median 3.5
        assertEquals(4, personalPmsLeadDays(days, cycles))
    }

    @Test
    fun oneDayLeadLatePeriodAndZeroLead() {
        val predicted = LocalDate.of(2026, 5, 15)
        assertEquals(
            plural(R.plurals.insight_pms_lead, 1, 1),
            pmsWindowMessage(LocalDate.of(2026, 5, 14), predicted, 1),
        )
        assertEquals(text(R.string.insight_pms_around, LocalDate.of(2026, 5, 14)), pmsWindowMessage(LocalDate.of(2026, 5, 11), predicted, 1))
        // period is late: the window is over, nothing shown
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 20), predicted, 5))
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 14), predicted, 0))
    }

    @Test
    fun windowUpcomingAndNoneTextDecisionsForToday() {
        val predictedStart = LocalDate.of(2026, 5, 15)
        val leadDays = 5 // window is May 10..May 14

        // Too early (4 days before window start) -> null
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 6), predictedStart, leadDays))

        // Within 3 days before window start -> upcoming notice
        assertEquals(
            text(R.string.insight_pms_around, LocalDate.of(2026, 5, 10)),
            pmsWindowMessage(LocalDate.of(2026, 5, 7), predictedStart, leadDays),
        )
        assertEquals(
            text(R.string.insight_pms_around, LocalDate.of(2026, 5, 10)),
            pmsWindowMessage(LocalDate.of(2026, 5, 9), predictedStart, leadDays),
        )

        // Inside [predictedStart - lead, predictedStart - 1]
        val expectedWindowText = plural(R.plurals.insight_pms_lead, 5, 5)
        assertEquals(expectedWindowText, pmsWindowMessage(LocalDate.of(2026, 5, 10), predictedStart, leadDays))
        assertEquals(expectedWindowText, pmsWindowMessage(LocalDate.of(2026, 5, 12), predictedStart, leadDays))
        assertEquals(expectedWindowText, pmsWindowMessage(LocalDate.of(2026, 5, 14), predictedStart, leadDays))

        // On predicted start or after -> null
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 15), predictedStart, leadDays))
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 16), predictedStart, leadDays))

        // Hidden in pregnancy mode or when prediction/lead missing
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 12), predictedStart, leadDays, isPregnant = true))
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 12), null, leadDays))
        assertNull(pmsWindowMessage(LocalDate.of(2026, 5, 12), predictedStart, null))
    }
}
