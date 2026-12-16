package com.solene.app.ui.settings

import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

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
    fun rangeIncludesBothEndsForEveryLength() {
        for (months in listOf(3L, 6L, 12L)) {
            val start = today.minusMonths(months)
            val days = listOf(
                CycleDay(start.minusDays(1), pain = listOf(PainType.HEADACHE)),
                CycleDay(start, pain = listOf(PainType.CRAMPS)),
                CycleDay(today, pain = listOf(PainType.CRAMPS)),
            )
            val cycles = listOf(CompletedCycle(start.minusDays(1), 28), CompletedCycle(start, 28))
            val lines = buildDoctorReport(days, cycles, start, today, nextPeriod = null)
            val text = texts(lines)

            assertTrue("$months months", "Cramps: 2 days" in text)
            assertFalse("$months months", text.any { it.startsWith("Headache") })
            assertTrue("$months months", "Finished cycles: 1" in text)
        }
    }

    @Test
    fun lateWording() {
        val days = listOf(CycleDay(today, moods = listOf(Mood.SAD)))
        fun estimate(next: LocalDate) = texts(buildDoctorReport(days, emptyList(), from, today, next))
            .single { it.startsWith("Next period estimate") }

        assertEquals("Next period estimate: Dec 1, 2026", estimate(today))
        assertEquals("Next period estimate: Nov 26, 2026 (5 days late)", estimate(today.minusDays(5)))
    }

    @Test
    fun notesCutAtOneHundredCharacters() {
        fun note(text: String) = texts(
            buildDoctorReport(listOf(CycleDay(today, note = text)), emptyList(), from, today, null),
        ).last()

        val hundred = "a".repeat(100)
        assertEquals("Dec 1, 2026: $hundred", note(hundred))
        assertEquals("Dec 1, 2026: $hundred...", note(hundred + "b"))
        assertEquals("Dec 1, 2026: first", note("\n  first  \n"))
        val blank = buildDoctorReport(listOf(CycleDay(today, note = "   ")), emptyList(), from, today, null)
        assertFalse(ReportLine.Heading("Notes") in blank)
    }

    @Test
    fun symptomsCappedAtEightMostLoggedFirst() {
        // nine symptoms: Acne on three days, the other eight once each
        val symptoms = Symptom.entries.take(9)
        val days = (0..2).map { CycleDay(today.minusDays(20L + it), symptoms = listOf(Symptom.ACNE)) } +
            symptoms.drop(1).mapIndexed { i, s -> CycleDay(today.minusDays(i.toLong()), symptoms = listOf(s)) }
        val lines = buildDoctorReport(days, emptyList(), from, today, null)
        val section = lines
            .dropWhile { it != ReportLine.Heading("Symptoms, pain and moods") }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(8, section.size)
        assertEquals("Acne: 3 days", section.first())
        // ties sort by name, so the last one alphabetically is cut
        assertFalse(section.any { it.startsWith("Unusual discharge") })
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

    @Test
    fun activePregnancyShowsAgeDueDateAndLastPeriod() {
        val due = LocalDate.of(2026, 12, 15)
        val lmp = PregnancyDates.lastPeriodFromDueDate(due)
        val active = PregnancyRecord("now", lmp.toString(), due.toString())
        val beforeRange = PregnancyRecord(
            "old",
            "2024-01-01",
            "2024-10-07",
            endedDate = "2024-08-01",
            outcome = Postpartum.LOSS,
        )
        val lines = buildDoctorReport(
            days = listOf(CycleDay(today, moods = listOf(Mood.CALM))),
            cycles = emptyList(),
            from = from,
            today = today,
            nextPeriod = null,
            pregnancies = listOf(beforeRange, active),
        )
        val text = texts(lines)

        assertTrue(ReportLine.Heading("Pregnancy") in lines)
        assertTrue("Week 38, day 0" in text)
        assertTrue("Estimated due date: Dec 15, 2026" in text)
        assertTrue("Last period start: Mar 10, 2026" in text)
        assertFalse(text.any { it.contains("2024") || it.contains("Pregnancy loss") })
        assertTrue("Finished cycles: 0" in text)
    }

    @Test
    fun endedPregnancyInRangeIncludesOutcomeAndEmptyDaysStillReport() {
        val born = PregnancyRecord(
            "born",
            "2026-01-05",
            "2026-10-12",
            endedDate = "2026-09-20",
            outcome = Postpartum.BIRTH,
        )
        val unstated = PregnancyRecord(
            "unstated",
            "2026-02-01",
            "2026-11-08",
            endedDate = "2026-09-02",
        )
        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            nextPeriod = null,
            pregnancies = listOf(born, unstated),
        )
        val text = texts(lines)

        assertFalse(NO_DAYS_IN_RANGE in text)
        assertFalse(lines.any { it == ReportLine.Heading("Summary") })
        assertEquals(
            listOf(
                "Last period start: Jan 5, 2026, ended Sep 20, 2026, Baby was born",
                "Last period start: Feb 1, 2026, ended Sep 2, 2026",
            ),
            text.filter { it.startsWith("Last period start") },
        )
    }

    @Test
    fun kickAndContractionSummariesUseLatestSessionsInRange() {
        val inRange = LocalDate.of(2026, 11, 20)
        val start = epoch(inRange)
        val kicks = listOf(
            KickSession("open", start, endedAtEpochMs = null, count = 4),
            KickSession("old", epoch(LocalDate.of(2026, 1, 2)), epoch(LocalDate.of(2026, 1, 2)) + 60_000, count = 8),
            KickSession("dropped", epoch(LocalDate.of(2026, 9, 10)), epoch(LocalDate.of(2026, 9, 10)) + 60_000, count = 7),
            KickSession("ten", start, start + 32 * 60_000L, count = 10),
            KickSession("one", epoch(inRange.plusDays(1)), epoch(inRange.plusDays(1)) + 90_000, count = 1),
        ) + (0 until 10).map { i ->
            val day = LocalDate.of(2026, 11, 22).plusDays(i.toLong())
            val at = epoch(day)
            KickSession("cap$i", at, at + 60_000, count = 3)
        }
        val contractionStart = epoch(LocalDate.of(2026, 11, 18))
        val contractions = listOf(
            ContractionSession("empty", contractionStart, emptyList()),
            ContractionSession(
                "three",
                contractionStart,
                listOf(
                    ContractionEntry(contractionStart, contractionStart + 45_000),
                    ContractionEntry(contractionStart + 300_000, contractionStart + 350_000),
                    ContractionEntry(contractionStart + 600_000, contractionStart + 640_000),
                ),
            ),
            ContractionSession(
                "single",
                epoch(LocalDate.of(2026, 11, 19)),
                listOf(ContractionEntry(epoch(LocalDate.of(2026, 11, 19)), epoch(LocalDate.of(2026, 11, 19)) + 30_000)),
            ),
            ContractionSession(
                "outside",
                epoch(LocalDate.of(2026, 1, 2)),
                listOf(ContractionEntry(epoch(LocalDate.of(2026, 1, 2)), epoch(LocalDate.of(2026, 1, 2)) + 20_000)),
            ),
        )
        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            nextPeriod = null,
            kickSessions = kicks,
            contractionSessions = contractions,
        )
        val text = texts(lines)
        val kickSection = lines.dropWhile { it != ReportLine.Heading("Kick counter") }.drop(1)
            .takeWhile { it !is ReportLine.Heading }

        assertEquals(12, kickSection.size)
        assertTrue("Nov 20, 2026: 10 movements, 32m" in text)
        assertTrue("Nov 21, 2026: 1 movement, 1m 30s" in text)
        assertFalse(text.any { it.contains("7 movements") || it.contains("8 movements") })
        assertFalse(text.any { it.startsWith("Jan 2, 2026") })
        assertTrue("Nov 18, 2026: 3 contractions, average duration 45s, average interval 5m" in text)
        assertTrue("Nov 19, 2026: 1 contraction, average duration 30s" in text)
        assertFalse(NO_DAYS_IN_RANGE in text)
    }

    private fun epoch(date: LocalDate) =
        date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun fitPdfTextHandlesVeryNarrowColumns() {
        assertEquals("short", fitPdfText("short", 5))
        assertEquals("ab...", fitPdfText("abcdef", 5))
        assertEquals("...", fitPdfText("abcdef", 2))
        assertEquals("...", fitPdfText("abcdef", 0))
    }
}
