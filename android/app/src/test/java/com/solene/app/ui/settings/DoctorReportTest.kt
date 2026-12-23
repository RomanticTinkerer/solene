package com.solene.app.ui.settings

import androidx.annotation.StringRes
import com.solene.app.R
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
import com.solene.app.domain.model.PregnancySymptom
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

    private fun Phrase.bits(): List<String> = buildList {
        raw?.let(::add)
        args.forEach { arg ->
            when (arg) {
                is Phrase -> addAll(arg.bits())
                else -> add(arg.toString())
            }
        }
        parts.forEach { addAll(it.bits()) }
    }

    private fun Phrase.mentions(@StringRes res: Int): Boolean =
        this.res == res || args.any { it is Phrase && it.mentions(res) } || parts.any { it.mentions(res) }

    private fun Phrase.lead(): String? =
        parts.firstOrNull()?.lead() ?: args.firstOrNull()?.toString() ?: raw

    private fun joined(vararg parts: Phrase) = Phrase(parts = parts.toList(), joiner = ", ")

    @Test
    fun emptyRangeSaysNoDaysLogged() {
        val oldDays = period(LocalDate.of(2025, 1, 1))
        val lines = buildDoctorReport(oldDays, emptyList(), from, today, nextPeriod = null)

        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_cycle)), lines.first())
        assertEquals(resPhrase(R.string.settings_report_no_days), texts(lines).last())
        assertFalse(lines.any { it is ReportLine.Heading })
    }

    @Test
    fun cycleRowsOnlyInRangeWithPeriodLengthAndHeaviestFlow() {
        val starts = listOf(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 5), LocalDate.of(2026, 10, 3), LocalDate.of(2026, 11, 1))
        val days = period(starts[0]) + period(starts[1], BleedingIntensity.HEAVY) + period(starts[2]) + period(starts[3])
        val cycles = starts.zipWithNext { a, b -> CompletedCycle(a, java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt()) }

        val lines = buildDoctorReport(days, cycles, from, today, nextPeriod = LocalDate.of(2026, 11, 30), periodStarts = starts)
        val rows = lines.filterIsInstance<ReportLine.Row>()

        assertEquals(
            listOf(
                ReportLine.Row(
                    listOf(
                        resPhrase(R.string.settings_report_col_start),
                        resPhrase(R.string.settings_report_col_cycle),
                        resPhrase(R.string.settings_report_col_period),
                        resPhrase(R.string.settings_report_col_flow),
                    ),
                    header = true,
                ),
                ReportLine.Row(
                    listOf(
                        rawPhrase("Sep 5, 2026"),
                        pluralPhrase(R.plurals.settings_day_count, 28, 28),
                        pluralPhrase(R.plurals.settings_day_count, 4, 4),
                        rawPhrase("Heavy"),
                    ),
                ),
                ReportLine.Row(
                    listOf(
                        rawPhrase("Oct 3, 2026"),
                        pluralPhrase(R.plurals.settings_day_count, 29, 29),
                        pluralPhrase(R.plurals.settings_day_count, 4, 4),
                        rawPhrase("Medium"),
                    ),
                ),
            ),
            rows,
        )
        val summary = texts(lines)
        assertTrue(resPhrase(R.string.settings_report_finished_cycles, 2) in summary)
        assertTrue(resPhrase(R.string.settings_report_avg_cycle, "28.5", 28, 29) in summary)
        assertTrue(resPhrase(R.string.settings_report_avg_period, "4") in summary)
        assertTrue(resPhrase(R.string.settings_report_last_period, "Nov 1, 2026") in summary)
        assertTrue(pluralPhrase(R.plurals.settings_report_next_late, 1, "Nov 30, 2026", 1) in summary)
    }

    @Test
    fun namesEachGapInsteadOfCountingIt() {
        val starts = listOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1))
        val lines = buildDoctorReport(
            days = starts.flatMap { period(it) },
            cycles = listOf(CompletedCycle(starts[2], 31)),
            from = from,
            today = today,
            nextPeriod = null,
            periodStarts = starts,
        )
        // The first gap ended before the range, the second one reaches into it.
        assertEquals(
            listOf(resPhrase(R.string.settings_report_gap, "Jun 1, 2026", "Oct 1, 2026", 122)),
            texts(lines).filter { it.res == R.string.settings_report_gap },
        )
        assertTrue(resPhrase(R.string.settings_report_finished_cycles, 1) in texts(lines))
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

        assertEquals(listOf(rawPhrase("Oct 1, 2026")), rows.drop(1).map { it.cells.first() })
        val summary = texts(lines)
        assertTrue(resPhrase(R.string.settings_report_finished_cycles, 1) in summary)
        assertTrue(resPhrase(R.string.settings_report_avg_cycle, "31", 31, 31) in summary)
        assertTrue(resPhrase(R.string.settings_report_next_period, "Dec 2, 2026") in summary)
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

            assertTrue("$months months", pluralPhrase(R.plurals.settings_report_named_days, 2, "Cramps", 2) in text)
            assertFalse("$months months", text.any { it.args.firstOrNull() == "Headache" })
            assertTrue("$months months", resPhrase(R.string.settings_report_finished_cycles, 1) in text)
        }
    }

    @Test
    fun lateWording() {
        val days = listOf(CycleDay(today, moods = listOf(Mood.SAD)))
        fun estimate(next: LocalDate) = texts(buildDoctorReport(days, emptyList(), from, today, next))
            .single { it.res == R.string.settings_report_next_period || it.plural == R.plurals.settings_report_next_late }

        assertEquals(resPhrase(R.string.settings_report_next_period, "Dec 1, 2026"), estimate(today))
        assertEquals(pluralPhrase(R.plurals.settings_report_next_late, 5, "Nov 26, 2026", 5), estimate(today.minusDays(5)))
    }

    @Test
    fun notesCutAtOneHundredCharacters() {
        fun note(text: String) = texts(
            buildDoctorReport(listOf(CycleDay(today, note = text)), emptyList(), from, today, null),
        ).last()

        val hundred = "a".repeat(100)
        assertEquals(resPhrase(R.string.settings_report_note, "Dec 1, 2026", hundred), note(hundred))
        assertEquals(resPhrase(R.string.settings_report_note, "Dec 1, 2026", "$hundred..."), note(hundred + "b"))
        assertEquals(resPhrase(R.string.settings_report_note, "Dec 1, 2026", "first"), note("\n  first  \n"))
        val blank = buildDoctorReport(listOf(CycleDay(today, note = "   ")), emptyList(), from, today, null)
        assertFalse(ReportLine.Heading(resPhrase(R.string.settings_report_notes)) in blank)
    }

    @Test
    fun symptomsCappedAtEightMostLoggedFirst() {
        // nine symptoms: Acne on three days, the other eight once each
        val symptoms = Symptom.entries.take(9)
        val days = (0..2).map { CycleDay(today.minusDays(20L + it), symptoms = listOf(Symptom.ACNE)) } +
            symptoms.drop(1).mapIndexed { i, s -> CycleDay(today.minusDays(i.toLong()), symptoms = listOf(s)) }
        val lines = buildDoctorReport(days, emptyList(), from, today, null)
        val section = lines
            .dropWhile { it != ReportLine.Heading(resPhrase(R.string.settings_report_symptoms)) }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(8, section.size)
        assertEquals(pluralPhrase(R.plurals.settings_report_named_days, 3, "Acne", 3), section.first())
        // ties sort by name, so the last one alphabetically is cut
        assertFalse(section.any { it.args.firstOrNull() == "Unusual discharge" })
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

        val symptoms = text.dropWhile { it.args.firstOrNull() != "Cramps" }.take(3)
        assertEquals(
            listOf(
                pluralPhrase(R.plurals.settings_report_named_days, 3, "Cramps", 3),
                pluralPhrase(R.plurals.settings_report_named_days, 1, "Headache", 1),
                pluralPhrase(R.plurals.settings_report_named_days, 1, "Tired", 1),
            ),
            symptoms,
        )
        assertFalse(text.any { it.args.firstOrNull() == "Sad" })
        assertTrue(pluralPhrase(R.plurals.settings_report_named_days, 1, "Pain relief", 1) in text)
        assertTrue(resPhrase(R.string.settings_report_pregnancy_test, "Oct 4, 2026", "negative") in text)
        assertTrue(resPhrase(R.string.settings_report_note, "Oct 4, 2026", "Felt dizzy...") in text)
        assertTrue(resPhrase(R.string.settings_report_no_finished) in text)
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

        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_both)), lines.first())
        assertTrue(ReportLine.Heading(resPhrase(R.string.settings_report_pregnancy_heading)) in lines)
        assertTrue(rawPhrase("Week 38, day 0") in text)
        assertTrue(resPhrase(R.string.settings_report_due, "Dec 15, 2026") in text)
        assertTrue(resPhrase(R.string.settings_report_last_period, "Mar 10, 2026") in text)
        assertFalse(text.any { phrase -> phrase.bits().any { "2024" in it } || phrase.mentions(R.string.settings_outcome_loss) })
        assertTrue(resPhrase(R.string.settings_report_finished_cycles, 0) in text)
    }

    @Test
    fun aLastPeriodCountedFromTheDueDateIsNotPrinted() {
        val active = PregnancyRecord("now", "2026-03-10", "2026-12-15", lastPeriodCounted = true)
        val born = PregnancyRecord("born", "2026-01-05", "2026-10-12", "2026-09-20", outcome = Postpartum.BIRTH, lastPeriodCounted = true)
        val ended = PregnancyRecord("ended", "2026-02-01", "2026-11-08", "2026-09-02", lastPeriodCounted = true)
        val text = texts(buildDoctorReport(emptyList(), emptyList(), from, today, null, pregnancies = listOf(active, born, ended)))
        assertTrue(resPhrase(R.string.settings_report_due, "Dec 15, 2026") in text)
        assertTrue(resPhrase(R.string.settings_report_ended_only_outcome, "Sep 20, 2026", resPhrase(R.string.settings_outcome_birth)) in text)
        assertTrue(resPhrase(R.string.settings_report_ended_only, "Sep 2, 2026") in text)
        assertFalse(text.any { it.mentions(R.string.settings_report_last_period) })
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

        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_pregnancy)), lines.first())
        assertFalse(resPhrase(R.string.settings_report_no_days) in text)
        assertFalse(lines.any { it == ReportLine.Heading(resPhrase(R.string.settings_report_summary)) })
        assertEquals(
            listOf(
                resPhrase(
                    R.string.settings_report_ended_outcome,
                    "Jan 5, 2026",
                    "Sep 20, 2026",
                    resPhrase(R.string.settings_outcome_birth),
                ),
                resPhrase(R.string.settings_report_ended, "Feb 1, 2026", "Sep 2, 2026"),
            ),
            text.filter { it.res == R.string.settings_report_ended || it.res == R.string.settings_report_ended_outcome },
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
        val kickSection = lines.dropWhile { it != ReportLine.Heading(resPhrase(R.string.settings_report_kicks)) }.drop(1)
            .takeWhile { it !is ReportLine.Heading }

        assertEquals(12, kickSection.size)
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 10, "Nov 20, 2026", 10, ", 32m") in text)
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 1, "Nov 21, 2026", 1, ", 1m 30s") in text)
        assertFalse(text.any { it.quantity == 7 || it.quantity == 8 })
        assertFalse(text.any { it.lead()?.startsWith("Jan 2, 2026") == true })
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 3, "Nov 18, 2026", 3),
                resPhrase(R.string.settings_report_avg_duration, "45s"),
                resPhrase(R.string.settings_report_avg_interval, "5m"),
            ) in text,
        )
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 1, "Nov 19, 2026", 1),
                resPhrase(R.string.settings_report_avg_duration, "30s"),
            ) in text,
        )
        assertFalse(resPhrase(R.string.settings_report_no_days) in text)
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
        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_both)), lines.first())
        val age = PregnancyDates.gestationalAge(activeDue, today)!!
        assertTrue(rawPhrase("Week ${age.weeks}, day ${age.days}") in text)
        assertTrue(resPhrase(R.string.settings_report_before_week) in text)
        assertTrue(resPhrase(R.string.settings_report_dates_unreadable) in text)
        assertEquals(
            listOf(
                resPhrase(
                    R.string.settings_report_ended_outcome,
                    "not-a-date",
                    "Oct 20, 2026",
                    resPhrase(R.string.settings_outcome_loss),
                ),
                resPhrase(
                    R.string.settings_report_ended_outcome,
                    "Jun 1, 2026",
                    "Oct 15, 2026",
                    resPhrase(R.string.settings_outcome_birth),
                ),
            ),
            text.filter { it.res == R.string.settings_report_ended || it.res == R.string.settings_report_ended_outcome },
        )
        assertFalse(text.any { phrase -> phrase.bits().any { bit -> "should-stay-out" in bit || bit == "nope" || "Aug 1, 2026" in bit } })

        val pregnancyOnly = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            nextPeriod = null,
            pregnancies = listOf(unreadable),
        )
        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_pregnancy)), pregnancyOnly.first())
        assertFalse(resPhrase(R.string.settings_report_no_days) in texts(pregnancyOnly))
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
        val kicks = lines.dropWhile { it != ReportLine.Heading(resPhrase(R.string.settings_report_kicks)) }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_pregnancy)), lines.first())
        assertEquals(12, kicks.size)
        assertEquals(pluralPhrase(R.plurals.settings_report_kicks_line, 100, "Dec 1, 2026", 100, ", 1m"), kicks.first())
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 0, "Nov 29, 2026", 0, ", 1m") in kicks)
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 103, "Nov 28, 2026", 103, "") in kicks)
        assertFalse(kicks.any { it.lead() == "Nov 28, 2026" && it.args.getOrNull(2)?.toString()?.startsWith(",") == true })
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 104, "Nov 27, 2026", 104, ", 0s") in kicks)
        assertTrue(kicks.any { it.quantity == 111 })
        assertFalse(kicks.any { it.quantity == 112 || it.quantity == 77 || it.quantity == 999 })
        assertFalse(kicks.any { it.quantity == 500 || it.quantity == 511 })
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
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 2, "Sep 1, 2026", 2, ", 1s") in text)
        assertTrue(pluralPhrase(R.plurals.settings_report_kicks_line, 3, "Dec 1, 2026", 3, ", 1s") in text)
        assertFalse(text.any { it.quantity == 4 || it.quantity == 5 })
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
        val section = lines.dropWhile { it != ReportLine.Heading(resPhrase(R.string.settings_report_contractions)) }.drop(1)
            .takeWhile { it !is ReportLine.Heading }
            .map { (it as ReportLine.Text).text }

        assertEquals(22, section.size)
        assertEquals(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 1, "Dec 1, 2026", 1),
                resPhrase(R.string.settings_report_avg_duration, "15s"),
            ),
            section.first(),
        )
        assertEquals(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 1, "Sep 1, 2026", 1),
                resPhrase(R.string.settings_report_avg_duration, "25s"),
            ),
            section.last(),
        )
        assertTrue(resPhrase(R.string.settings_report_timer_open, "Nov 23, 2026") in section)
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 1, "Nov 24, 2026", 1),
                resPhrase(R.string.settings_report_avg_duration, "30s"),
            ) in section,
        )
        assertFalse(section.any { it.lead() == "Nov 24, 2026" && it.mentions(R.string.settings_report_avg_interval) })
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 2, "Nov 20, 2026", 2),
                resPhrase(R.string.settings_report_avg_duration, "45s"),
                resPhrase(R.string.settings_report_avg_interval, "1m"),
            ) in section,
        )
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 2, "Nov 21, 2026", 2),
                resPhrase(R.string.settings_report_avg_duration, "35s"),
                resPhrase(R.string.settings_report_avg_interval, "0s"),
            ) in section,
        )
        assertTrue(
            joined(
                pluralPhrase(R.plurals.settings_report_contraction_count, 2, "Nov 22, 2026", 2),
                resPhrase(R.string.settings_report_avg_duration, "10s"),
                resPhrase(R.string.settings_report_avg_interval, "1m 40s"),
            ) in section,
        )
        assertTrue(section.any { it.lead() == "Nov 15, 2026" })
        assertTrue(section.any { it.lead() == "Nov 1, 2026" })
        assertFalse(section.any { it.lead() == "Aug 31, 2026" })
    }

    @Test
    fun reportListsUpcomingAppointmentsAndOpenQuestions() {
        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            null,
            pregnancies = listOf(PregnancyRecord("now", "2026-06-01", "2027-03-08")),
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
        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_pregnancy)), lines.first())
        assertTrue(text.any { phrase ->
            phrase.res == R.string.settings_report_appointment_note &&
                phrase.args[0].toString().startsWith("Dec 1, 2026") &&
                phrase.args[1] == "Midwife" &&
                phrase.args[2] == "Bring the folder"
        })
        assertTrue(resPhrase(R.string.settings_report_appointment, "Dec 20, 2026", "Scan") in text)
        assertTrue(rawPhrase("Is the heartbeat steady?") in text)
        assertFalse(text.any { phrase -> phrase.bits().any { bit -> "Old scan" in bit || "Ask about iron" in bit } })
    }

    @Test
    fun visitsAndQuestionsNeedAnActivePregnancy() {
        val lines = buildDoctorReport(
            emptyList(),
            emptyList(),
            from,
            today,
            null,
            pregnancies = listOf(PregnancyRecord("born", "2026-01-05", "2026-10-12", "2026-10-10")),
            appointments = listOf(Appointment("next", "2026-12-20", null, "Scan")),
            appointmentQuestions = listOf(AppointmentQuestion("open", "Is the heartbeat steady?")),
        )
        assertFalse(texts(lines).any { it.bits().any { bit -> "Scan" in bit || "heartbeat" in bit } })
    }

    @Test
    fun hiddenPregnancyLeavesNoTraceUnlessIncluded() {
        val day = LocalDate.of(2026, 9, 20)
        val hidden = PregnancyRecord("hidden", "2026-01-05", "2026-10-12", "2026-10-01", hideAfterEnd = true)
        val logged = CycleDay(
            day,
            symptoms = listOf(Symptom.ACNE),
            pregnancySymptoms = listOf(PregnancySymptom.FETAL_MOVEMENT),
            pregnancyTest = TestResult.POSITIVE,
        )
        fun report(includeHidden: Boolean) = buildDoctorReport(
            listOf(logged),
            emptyList(),
            from,
            today,
            null,
            pregnancies = listOf(hidden),
            kickSessions = listOf(KickSession("k", epoch(day), epoch(day) + 60_000, 10)),
            contractionSessions = listOf(
                ContractionSession("c", epoch(day), listOf(ContractionEntry(epoch(day), epoch(day) + 60_000))),
            ),
            includeHidden = includeHidden,
        )
        val without = report(includeHidden = false)
        assertEquals(ReportLine.Title(resPhrase(R.string.settings_report_cycle)), without.first())
        assertTrue(pluralPhrase(R.plurals.settings_report_named_days, 1, "Acne", 1) in texts(without))
        // Acne plus the pregnancy symptom, the test, and three headings with a line each.
        assertEquals(without.size + 1 + 2 + 6, report(includeHidden = true).size)

        assertEquals(listOf(hidden), hiddenPregnancies(listOf(hidden), from, today))
        assertEquals(emptyList<PregnancyRecord>(), hiddenPregnancies(listOf(hidden), today.minusMonths(1), today))
        assertEquals(emptyList<PregnancyRecord>(), hiddenPregnancies(listOf(hidden.copy(hideAfterEnd = false)), from, today))
    }

    @Test
    fun longTextWrapsAtSpacesWithoutLosingAWord() {
        val fit = { text: String -> minOf(10, text.length) }
        assertEquals(listOf("short"), wrapPdfText("short", fit))
        assertEquals(listOf("is the", "heartbeat", "steady?"), wrapPdfText("is the heartbeat steady?", fit))
        assertEquals(listOf("first line", "second", "line"), wrapPdfText("first line\n\nsecond line", fit))
        assertEquals(listOf("aaaaaaaaaa", "aaa b"), wrapPdfText("a".repeat(13) + " b", fit))
        assertEquals(listOf("a", "b"), wrapPdfText("ab") { 0 })
    }
}
