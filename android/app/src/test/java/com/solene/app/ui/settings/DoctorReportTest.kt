package com.solene.app.ui.settings

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DoctorReportTest {
    private val today = LocalDate.of(2026, 12, 1)
    private val from = today.minusMonths(3)

    private fun period(start: LocalDate, heaviest: BleedingIntensity = BleedingIntensity.MEDIUM) = listOf(
        CycleDay(start, bleeding = BleedingIntensity.LIGHT),
        CycleDay(start.plusDays(1), bleeding = heaviest),
        CycleDay(start.plusDays(2), bleeding = BleedingIntensity.LIGHT),
        CycleDay(start.plusDays(3), bleeding = BleedingIntensity.SPOTTING),
    )

    private fun texts(lines: List<ReportLine>) = lines.filterIsInstance<ReportLine.Text>().map { it.text }

    @Test
    fun emptyRangeSaysNoDaysLogged() {
        val oldDays = period(LocalDate.of(2025, 1, 1))
        val lines = buildDoctorReport(oldDays, emptyList(), from, today, nextPeriod = null)

        assertEquals(ReportLine.Title("Cycle report"), lines.first())
        assertEquals(NO_DAYS_IN_RANGE, texts(lines).last())
        assertFalse(lines.any { it is ReportLine.Heading })
    }

    @Test
    fun cycleRowsOnlyInRangeWithPeriodLengthAndHeaviestFlow() {
        val starts = listOf(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 5), LocalDate.of(2026, 10, 3), LocalDate.of(2026, 11, 1))
        val days = period(starts[0]) + period(starts[1], BleedingIntensity.HEAVY) + period(starts[2]) + period(starts[3])
        val cycles = starts.zipWithNext { a, b -> CompletedCycle(a, java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt()) }

        val lines = buildDoctorReport(days, cycles, from, today, nextPeriod = LocalDate.of(2026, 11, 30))
        val rows = lines.filterIsInstance<ReportLine.Row>()

        assertEquals(
            listOf(
                ReportLine.Row(listOf("Start", "Cycle length", "Period length", "Heaviest flow"), header = true),
                ReportLine.Row(listOf("Sep 5, 2026", "28 days", "4 days", "Heavy")),
                ReportLine.Row(listOf("Oct 3, 2026", "29 days", "4 days", "Medium")),
            ),
            rows,
        )
        val summary = texts(lines)
        assertTrue("Finished cycles: 2" in summary)
        assertTrue("Average cycle length: 28.5 days (28 to 29)" in summary)
        assertTrue("Average period length: 4 days" in summary)
        assertTrue("Last period start: Nov 1, 2026" in summary)
        assertTrue("Next period estimate: Nov 30, 2026 (1 day late)" in summary)
    }

    @Test
    fun setupCyclesLeftOutOfTableAndAverages() {
        val starts = listOf(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1))
        val cycles = listOf(
            CompletedCycle(LocalDate.of(2026, 9, 1), 30, enteredAtSetup = true),
            CompletedCycle(starts[0], 31),
        )
        val lines = buildDoctorReport(period(starts[0]) + period(starts[1]), cycles, from, today, nextPeriod = LocalDate.of(2026, 12, 2))
        val rows = lines.filterIsInstance<ReportLine.Row>()

        assertEquals(listOf("Oct 1, 2026"), rows.drop(1).map { it.cells.first() })
        val summary = texts(lines)
        assertTrue("Finished cycles: 1" in summary)
        assertTrue("Average cycle length: 31 days (31 to 31)" in summary)
        assertTrue("Next period estimate: Dec 2, 2026" in summary)
    }

    @Test
    fun symptomCountsSortedAndOutOfRangeDaysIgnored() {
        val days = listOf(
            CycleDay(LocalDate.of(2026, 1, 1), pain = listOf(PainType.HEADACHE), moods = listOf(Mood.SAD)),
            CycleDay(LocalDate.of(2026, 10, 1), pain = listOf(PainType.CRAMPS), moods = listOf(Mood.TIRED)),
            CycleDay(LocalDate.of(2026, 10, 2), pain = listOf(PainType.CRAMPS, PainType.HEADACHE)),
            CycleDay(LocalDate.of(2026, 10, 3), pain = listOf(PainType.CRAMPS), medication = listOf(Medication.PAIN_RELIEF)),
            CycleDay(LocalDate.of(2026, 10, 4), pregnancyTest = TestResult.NEGATIVE, note = "Felt dizzy\nsecond line"),
        )
        val lines = buildDoctorReport(days, emptyList(), from, today, nextPeriod = null)
        val text = texts(lines)

        val symptoms = text.dropWhile { !it.startsWith("Cramps") }.take(3)
        assertEquals(listOf("Cramps: 3 days", "Headache: 1 day", "Tired: 1 day"), symptoms)
        assertFalse(text.any { it.startsWith("Sad") })
        assertTrue("Pain relief: 1 day" in text)
        assertTrue("Oct 4, 2026: pregnancy test negative" in text)
        assertTrue("Oct 4, 2026: Felt dizzy..." in text)
        assertTrue("No finished cycles in this range" in text)
    }
}
