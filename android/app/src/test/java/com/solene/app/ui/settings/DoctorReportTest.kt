package com.solene.app.ui.settings

import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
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

        assertEquals(ReportLine.Title("Pregnancy and cycle report"), lines.first())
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

        assertEquals(ReportLine.Title("Pregnancy report"), lines.first())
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

    @Test
    fun fitPdfTextKeepsRealSummariesAndEllipsizesALinePastThePage() {
        val contraction = "Sep 20, 2026: 99 contractions, average duration 59m 59s, average interval 59m 59s"
        val ended = "Last period start: Sep 20, 2026, ended Dec 1, 2026, Baby was born"
        val title = "Pregnancy and cycle report"
        // Body text is 10pt on a 499pt content width, about 90 characters. These built-in lines are shorter.
        assertTrue(contraction.length < 90)
        assertEquals(contraction, fitPdfText(contraction, 90))
        assertEquals(ended, fitPdfText(ended, 90))
        assertEquals(title, fitPdfText(title, 40))
        val huge = ended + ", " + "custom outcome ".repeat(20)
        val fitted = fitPdfText(huge, 90)
        assertEquals(90, fitted.length)
        assertTrue(fitted.endsWith("..."))
    }

    @Test
    fun pregnancyEdgesCoverBadDatesOverlapAndBeforeWeekZero() {
        val activeDue = PregnancyDates.dueDateFromLastPeriod(LocalDate.of(2026, 10, 1))
        val active = PregnancyRecord("active", "2026-10-01", activeDue.toString())
        val spanned = PregnancyRecord(
            "span",
            "2026-06-01",
            "2027-03-08",
            endedDate = "2026-10-15",
            outcome = Postpartum.BIRTH,
        )
        val outside = PregnancyRecord(
            "old",
            "2025-01-01",
            "2025-10-08",
            endedDate = "2026-08-01",
            outcome = "should-stay-out",
        )
        val unreadable = PregnancyRecord("bad", "not-a-date", "also-nope")
        val badLastPeriod = PregnancyRecord(
            "bad-lmp",
            "not-a-date",
            "2027-01-01",
            endedDate = "2026-10-20",
            outcome = Postpartum.LOSS,
        )
        val badEnd = PregnancyRecord("bad-end", "2026-09-01", "2027-06-08", endedDate = "nope")
        val beforeWeek0 = PregnancyRecord("early", today.plusDays(10).toString(), today.plusDays(300).toString())
        val pregnancies = listOf(active, spanned, outside, unreadable, badLastPeriod, badEnd, beforeWeek0)

        val lines = buildDoctorReport(
            days = listOf(CycleDay(today, moods = listOf(Mood.CALM))),
            cycles = emptyList(),
            from = from,
            today = today,
            nextPeriod = null,
            pregnancies = pregnancies,
        )
        val text = texts(lines)
        assertEquals(ReportLine.Title("Pregnancy and cycle report"), lines.first())
        assertTrue(PregnancyDates.gestationalAge(activeDue, today)!!.format() in text)
        assertTrue("Before week 0" in text)
        assertTrue("Pregnancy dates could not be read" in text)
        assertEquals(
            listOf(
                "Last period start: not-a-date, ended Oct 20, 2026, Pregnancy loss",
                "Last period start: Jun 1, 2026, ended Oct 15, 2026, Baby was born",
            ),
            text.filter { it.contains(", ended ") },
        )
        assertFalse(text.any { it.contains("should-stay-out") || it.contains("nope") || it.contains("Aug 1, 2026") })

        val pregnancyOnly = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            nextPeriod = null,
            pregnancies = listOf(unreadable),
        )
        assertEquals(ReportLine.Title("Pregnancy report"), pregnancyOnly.first())
        assertFalse(NO_DAYS_IN_RANGE in texts(pregnancyOnly))
    }

    @Test
    fun kickCapKeepsLatestTwelveAndSkipsOpenOrCorruptDuration() {
        val sessions = mutableListOf<KickSession>()
        repeat(12) { i ->
            val at = epoch(today.plusDays(1L + i))
            sessions += KickSession("future$i", at, at + 60_000, count = 500 + i)
        }
        repeat(20) { i ->
            val at = epoch(today.minusDays(i.toLong()))
            val end = when (i) {
                3 -> at - 5_000
                4 -> at
                else -> at + 60_000
            }
            val count = if (i == 2) 0 else 100 + i
            sessions += KickSession("in$i", at, end, count = count)
        }
        val before = epoch(from.minusDays(1))
        sessions += KickSession("before", before, before + 60_000, count = 77)
        sessions += KickSession("open", epoch(today), endedAtEpochMs = null, count = 999)

        val lines = buildDoctorReport(emptyList(), emptyList(), from, today, null, kickSessions = sessions)
        val kicks = lines.dropWhile { it != ReportLine.Heading("Kick counter") }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(ReportLine.Title("Pregnancy report"), lines.first())
        assertEquals(12, kicks.size)
        assertEquals("Dec 1, 2026: 100 movements, 1m", kicks.first())
        assertTrue("Nov 29, 2026: 0 movements, 1m" in kicks)
        assertTrue("Nov 28, 2026: 103 movements" in kicks)
        assertFalse(kicks.any { it.contains("103 movements,") })
        assertTrue("Nov 27, 2026: 104 movements, 0s" in kicks)
        assertTrue(kicks.any { it.contains("111 movements") })
        assertFalse(kicks.any { it.contains("112 movements") || it.contains("77 movements") || it.contains("999") })
        assertFalse(kicks.any { it.contains("500 movements") || it.contains("511 movements") })
    }

    @Test
    fun kickSessionsOnTheRangeEndsAreIncluded() {
        val kicks = listOf(
            KickSession("from", epoch(from), epoch(from) + 1_000, count = 2),
            KickSession("today", epoch(today), epoch(today) + 1_000, count = 3),
            KickSession("after", epoch(today.plusDays(1)), epoch(today.plusDays(1)) + 1_000, count = 4),
            KickSession("before", epoch(from.minusDays(1)), epoch(from.minusDays(1)) + 1_000, count = 5),
        )
        val text = texts(buildDoctorReport(emptyList(), emptyList(), from, today, null, kickSessions = kicks))
        assertTrue("Sep 1, 2026: 2 movements, 1s" in text)
        assertTrue("Dec 1, 2026: 3 movements, 1s" in text)
        assertFalse(text.any { it.contains("4 movements") || it.contains("5 movements") })
    }

    @Test
    fun contractionEdgesCoverOpenCorruptZeroIntervalAndMany() {
        fun at(day: LocalDate) = epoch(day)
        val openDay = LocalDate.of(2026, 11, 23)
        val mixedDay = LocalDate.of(2026, 11, 24)
        val corruptDay = LocalDate.of(2026, 11, 20)
        val zeroDay = LocalDate.of(2026, 11, 21)
        val reversedDay = LocalDate.of(2026, 11, 22)
        val sessions = listOf(
            ContractionSession("empty", at(openDay), emptyList()),
            ContractionSession("open", at(openDay), listOf(ContractionEntry(at(openDay), null))),
            ContractionSession(
                "mixed",
                at(mixedDay),
                listOf(
                    ContractionEntry(at(mixedDay), at(mixedDay) + 30_000),
                    ContractionEntry(at(mixedDay) + 60_000, null),
                ),
            ),
            ContractionSession(
                "corrupt",
                at(corruptDay),
                listOf(
                    ContractionEntry(at(corruptDay), at(corruptDay) + 45_000),
                    ContractionEntry(at(corruptDay) + 60_000, at(corruptDay) + 50_000),
                ),
            ),
            ContractionSession(
                "zero",
                at(zeroDay),
                listOf(
                    ContractionEntry(at(zeroDay), at(zeroDay) + 30_000),
                    ContractionEntry(at(zeroDay), at(zeroDay) + 40_000),
                ),
            ),
            ContractionSession(
                "reversed",
                at(reversedDay),
                listOf(
                    ContractionEntry(at(reversedDay) + 100_000, at(reversedDay) + 110_000),
                    ContractionEntry(at(reversedDay), at(reversedDay) + 10_000),
                ),
            ),
            ContractionSession("from", at(from), listOf(ContractionEntry(at(from), at(from) + 25_000))),
            ContractionSession("today", at(today), listOf(ContractionEntry(at(today), at(today) + 15_000))),
            ContractionSession(
                "outside",
                at(from.minusDays(1)),
                listOf(ContractionEntry(at(from.minusDays(1)), at(from.minusDays(1)) + 10_000)),
            ),
        ) + (0 until 15).map { i ->
            val day = LocalDate.of(2026, 11, 15).minusDays(i.toLong())
            ContractionSession("m$i", at(day), listOf(ContractionEntry(at(day), at(day) + 20_000)))
        }

        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            null,
            contractionSessions = sessions,
        )
        val section = lines.dropWhile { it != ReportLine.Heading("Contractions") }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(22, section.size)
        assertEquals("Dec 1, 2026: 1 contraction, average duration 15s", section.first())
        assertEquals("Sep 1, 2026: 1 contraction, average duration 25s", section.last())
        assertTrue("Nov 23, 2026: timer still open" in section)
        assertTrue("Nov 24, 2026: 1 contraction, average duration 30s" in section)
        assertFalse(section.any { it.startsWith("Nov 24, 2026:") && it.contains("interval") })
        assertTrue("Nov 20, 2026: 2 contractions, average duration 45s, average interval 1m" in section)
        assertTrue("Nov 21, 2026: 2 contractions, average duration 35s, average interval 0s" in section)
        assertTrue("Nov 22, 2026: 2 contractions, average duration 10s, average interval 1m 40s" in section)
        assertTrue(section.any { it.startsWith("Nov 15, 2026:") })
        assertTrue(section.any { it.startsWith("Nov 1, 2026:") })
        assertFalse(section.any { it.startsWith("Aug 31, 2026") })
    }

    @Test
    fun reportListsUpcomingAppointmentsAndOpenQuestions() {
        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            null,
            appointments = listOf(
                Appointment("past", "2026-11-30", null, "Old scan"),
                Appointment("today", today.toString(), 15 * 60, "Midwife", "Bring the folder"),
                Appointment("next", "2026-12-20", null, "Scan"),
            ),
            appointmentQuestions = listOf(
                AppointmentQuestion("open", "Is the heartbeat steady?"),
                AppointmentQuestion("done", "Ask about iron", asked = true),
            ),
        )
        val text = texts(lines)
        assertEquals(ReportLine.Title("Pregnancy report"), lines.first())
        assertTrue(text.any { it.startsWith("Dec 1, 2026") && "Midwife" in it && "Bring the folder" in it })
        assertTrue("Dec 20, 2026: Scan" in text)
        assertTrue("Is the heartbeat steady?" in text)
        assertFalse(text.any { it.contains("Old scan") || it.contains("Ask about iron") })
    }
}
