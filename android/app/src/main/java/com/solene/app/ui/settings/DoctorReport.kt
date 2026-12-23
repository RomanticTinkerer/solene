package com.solene.app.ui.settings

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.solene.app.R
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.pregnancy.Appointments
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.pregnancy.ContractionStats
import com.solene.app.data.pregnancy.KickSessions
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.ui.log.label
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong

/** A report fragment. [raw] is user text or a string another layer already built. */
data class Phrase(
    @StringRes val res: Int = 0,
    @PluralsRes val plural: Int = 0,
    val quantity: Int = 0,
    val args: List<Any> = emptyList(),
    val raw: String? = null,
    val parts: List<Phrase> = emptyList(),
    val joiner: String = "",
) {
    fun resolve(resources: Resources): String {
        if (parts.isNotEmpty()) return parts.joinToString(joiner) { it.resolve(resources) }
        raw?.let { return it }
        val boxed = args.map { if (it is Phrase) it.resolve(resources) else it }.toTypedArray()
        return when {
            plural != 0 -> resources.getQuantityString(plural, quantity, *boxed)
            boxed.isEmpty() -> resources.getString(res)
            else -> resources.getString(res, *boxed)
        }
    }
}

fun rawPhrase(text: String) = Phrase(raw = text)

fun resPhrase(@StringRes res: Int, vararg args: Any) = Phrase(res = res, args = args.toList())

fun pluralPhrase(@PluralsRes plural: Int, quantity: Int, vararg args: Any) =
    Phrase(plural = plural, quantity = quantity, args = args.toList())

/** One line of the doctor report. The PDF renderer only draws these. */
sealed interface ReportLine {
    data class Title(val text: Phrase) : ReportLine
    data class Heading(val text: Phrase) : ReportLine
    data class Text(val text: Phrase) : ReportLine

    /** A table row; [header] rows are drawn in bold. */
    data class Row(val cells: List<Phrase>, val header: Boolean = false) : ReportLine
}

private const val TOP_ENTRIES = 8
private const val NOTE_MAX_CHARS = 100
private const val KICK_SESSION_CAP = 12
private val reportDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/**
 * The doctor report for [from] up to [today]. [days] is every logged day and
 * [periodStarts] every period start, also before [from]; [cycles] are the
 * completed cycles; ones entered at setup are left out since their dates are
 * counted back, not logged. [nextPeriod] is null when there is no estimate.
 * A hidden pregnancy stays out unless [includeHidden], with everything logged
 * during it that gives it away.
 */
fun buildDoctorReport(
    days: List<CycleDay>,
    cycles: List<CompletedCycle>,
    from: LocalDate,
    today: LocalDate,
    nextPeriod: LocalDate?,
    periodStarts: List<LocalDate> = emptyList(),
    pregnancies: List<PregnancyRecord> = emptyList(),
    kickSessions: List<KickSession> = emptyList(),
    contractionSessions: List<ContractionSession> = emptyList(),
    appointments: List<Appointment> = emptyList(),
    appointmentQuestions: List<AppointmentQuestion> = emptyList(),
    includeHidden: Boolean = false,
): List<ReportLine> {
    fun inRange(date: LocalDate) = !date.isBefore(from) && !date.isAfter(today)
    val hidden = if (includeHidden) emptyList() else hiddenPregnancies(pregnancies, from, today)
    fun isHidden(date: LocalDate) = hidden.any { it.covers(date) }
    val rangeDays = days.filter { inRange(it.date) }.sortedBy { it.date }
    val visits = if (pregnancies.any { it.isActive }) {
        appointmentLines(appointments, appointmentQuestions, today)
    } else {
        emptyList()
    }
    val extra = pregnancyLines(pregnancies - hidden.toSet(), from, today) +
        visits +
        kickLines(kickSessions.filterNot { isHidden(sessionDate(it.startedAtEpochMs)) }, from, today) +
        contractionLines(contractionSessions.filterNot { isHidden(sessionDate(it.startedAtEpochMs)) }, from, today)
    val title = when {
        extra.isEmpty() -> resPhrase(R.string.settings_report_cycle)
        rangeDays.isEmpty() -> resPhrase(R.string.settings_report_pregnancy)
        else -> resPhrase(R.string.settings_report_both)
    }
    val lines = mutableListOf<ReportLine>(
        ReportLine.Title(title),
        ReportLine.Text(resPhrase(R.string.settings_report_range, from.format(reportDate), today.format(reportDate))),
        ReportLine.Text(resPhrase(R.string.settings_report_generated, today.format(reportDate))),
    )
    if (rangeDays.isEmpty()) {
        return if (extra.isEmpty()) lines + ReportLine.Text(resPhrase(R.string.settings_report_no_days)) else lines + extra
    }

    val periodLengths = CycleHistory.periodLengths(days, periodStarts.filter(::inRange), today)
    val rangeCycles = cycles.filter { !it.enteredAtSetup && inRange(it.start) }.sortedBy { it.start }
    val cycleLengths = rangeCycles.map { it.length }

    lines += ReportLine.Heading(resPhrase(R.string.settings_report_summary))
    lines += ReportLine.Text(resPhrase(R.string.settings_report_finished_cycles, rangeCycles.size))
    if (cycleLengths.isNotEmpty()) {
        lines += ReportLine.Text(
            resPhrase(
                R.string.settings_report_avg_cycle,
                oneDecimal(cycleLengths.average()),
                cycleLengths.min(),
                cycleLengths.max(),
            ),
        )
    }
    if (periodLengths.isNotEmpty()) {
        lines += ReportLine.Text(
            resPhrase(R.string.settings_report_avg_period, oneDecimal(periodLengths.values.average())),
        )
    }
    periodStarts.lastOrNull()?.let {
        lines += ReportLine.Text(resPhrase(R.string.settings_report_last_period, it.format(reportDate)))
    }
    nextPeriod?.let {
        val late = ChronoUnit.DAYS.between(it, today).toInt()
        val formatted = it.format(reportDate)
        lines += ReportLine.Text(
            if (late > 0) pluralPhrase(R.plurals.settings_report_next_late, late, formatted, late)
            else resPhrase(R.string.settings_report_next_period, formatted),
        )
    }

    lines += ReportLine.Heading(resPhrase(R.string.settings_report_cycles))
    if (rangeCycles.isEmpty()) {
        lines += ReportLine.Text(resPhrase(R.string.settings_report_no_finished))
    } else {
        lines += ReportLine.Row(
            listOf(
                resPhrase(R.string.settings_report_col_start),
                resPhrase(R.string.settings_report_col_cycle),
                resPhrase(R.string.settings_report_col_period),
                resPhrase(R.string.settings_report_col_flow),
            ),
            header = true,
        )
        rangeCycles.forEach { cycle ->
            val heaviest = CycleHistory.mensesRun(days, cycle.start).mapNotNull { it.bleeding }.maxOrNull()
            lines += ReportLine.Row(
                listOf(
                    rawPhrase(cycle.start.format(reportDate)),
                    dayCount(cycle.length),
                    periodLengths[cycle.start]?.let(::dayCount) ?: rawPhrase("-"),
                    rawPhrase(heaviest?.label() ?: "-"),
                ),
            )
        }
    }

    // What the averages and the table leave out, so a long stretch isn't just missing.
    val gaps = CycleHistory.gapStarts(periodStarts, pregnancies, today)
    periodStarts.zipWithNext().filter { (start, next) -> start in gaps && !next.isBefore(from) }.forEach { (start, next) ->
        val days = ChronoUnit.DAYS.between(start, next).toInt()
        lines += ReportLine.Text(
            resPhrase(R.string.settings_report_gap, start.format(reportDate), next.format(reportDate), days),
        )
    }

    lines += ReportLine.Heading(resPhrase(R.string.settings_report_symptoms))
    lines += countLines(
        rangeDays.flatMap {
            it.symptoms + it.pain + it.moods + if (isHidden(it.date)) emptyList() else it.pregnancySymptoms
        },
    ).take(TOP_ENTRIES)

    lines += ReportLine.Heading(resPhrase(R.string.settings_report_medication))
    lines += countLines(rangeDays.flatMap { it.medication })

    val tests = rangeDays.flatMap { day ->
        val date = day.date.format(reportDate)
        listOfNotNull(
            day.pregnancyTest?.takeUnless { isHidden(day.date) }?.let {
                resPhrase(R.string.settings_report_pregnancy_test, date, it.label().lowercase(Locale.US))
            },
            day.ovulationTest?.let {
                resPhrase(R.string.settings_report_ovulation_test, date, it.label().lowercase(Locale.US))
            },
        )
    }
    if (tests.isNotEmpty()) {
        lines += ReportLine.Heading(resPhrase(R.string.settings_report_tests))
        lines += tests.map { ReportLine.Text(it) }
    }

    val notes = rangeDays.mapNotNull { day ->
        day.note?.takeIf { it.isNotBlank() }?.let {
            resPhrase(R.string.settings_report_note, day.date.format(reportDate), oneLine(it))
        }
    }
    if (notes.isNotEmpty()) {
        lines += ReportLine.Heading(resPhrase(R.string.settings_report_notes))
        lines += notes.map { ReportLine.Text(it) }
    }
    lines += extra
    return lines
}

/** Active pregnancies, plus ended ones whose dates overlap [from] to [today]. */
private fun pregnancyLines(pregnancies: List<PregnancyRecord>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val shown = pregnancies.filter { pregnancyOverlaps(it, from, today) }
    if (shown.isEmpty()) return emptyList()
    val lines = mutableListOf<ReportLine>(ReportLine.Heading(resPhrase(R.string.settings_report_pregnancy_heading)))
    val (active, ended) = shown.partition { it.isActive }
    active.forEach { record ->
        val due = PregnancyDates.parseDate(record.dueDate)
        val lmp = PregnancyDates.parseDate(record.lastPeriodDate)
        val before = lines.size
        if (due != null) {
            val age = PregnancyDates.gestationalAge(due, today)?.let {
                rawPhrase("Week ${it.weeks}, day ${it.days}")
            } ?: resPhrase(R.string.settings_report_before_week)
            lines += ReportLine.Text(age)
            lines += ReportLine.Text(resPhrase(R.string.settings_report_due, due.format(reportDate)))
        }
        lmp?.takeUnless { record.lastPeriodCounted }?.let { lines += ReportLine.Text(resPhrase(R.string.settings_report_last_period, it.format(reportDate))) }
        if (lines.size == before) lines += ReportLine.Text(resPhrase(R.string.settings_report_dates_unreadable))
    }
    ended.sortedByDescending { it.endedDate.orEmpty() }.forEach { record ->
        val lmp = PregnancyDates.parseDate(record.lastPeriodDate)?.format(reportDate) ?: record.lastPeriodDate
        val end = PregnancyDates.parseDate(record.endedDate)?.format(reportDate) ?: record.endedDate.orEmpty()
        val outcome = outcomePhrase(record.outcome)
        // A counted last period is a guess from the due date, so a doctor doesn't get to see it as a fact.
        lines += ReportLine.Text(
            when {
                record.lastPeriodCounted && outcome == null -> resPhrase(R.string.settings_report_ended_only, end)
                record.lastPeriodCounted -> resPhrase(R.string.settings_report_ended_only_outcome, end, outcome!!)
                outcome == null -> resPhrase(R.string.settings_report_ended, lmp, end)
                else -> resPhrase(R.string.settings_report_ended_outcome, lmp, end, outcome)
            },
        )
    }
    return lines
}

private fun pregnancyOverlaps(record: PregnancyRecord, from: LocalDate, today: LocalDate): Boolean {
    if (record.isActive) return true
    val end = PregnancyDates.parseDate(record.endedDate) ?: return false
    if (end.isBefore(from)) return false
    val start = PregnancyDates.parseDate(record.lastPeriodDate)
    // A broken last-period string still overlaps when the end date does.
    return start == null || !start.isAfter(today)
}

/** Ended pregnancies she chose to hide whose dates overlap [from] to [today]. */
internal fun hiddenPregnancies(pregnancies: List<PregnancyRecord>, from: LocalDate, today: LocalDate) =
    pregnancies.filter { !it.isActive && it.hideAfterEnd && pregnancyOverlaps(it, from, today) }

private fun PregnancyRecord.covers(date: LocalDate): Boolean {
    val start = PregnancyDates.parseDate(lastPeriodDate)
    val end = PregnancyDates.parseDate(endedDate) ?: return false
    return (start == null || !date.isBefore(start)) && !date.isAfter(end)
}

private fun outcomePhrase(outcome: String?): Phrase? = when (outcome) {
    Postpartum.BIRTH -> resPhrase(R.string.settings_outcome_birth)
    Postpartum.LOSS -> resPhrase(R.string.settings_outcome_loss)
    null, "" -> null
    else -> rawPhrase(outcome)
}

/** Upcoming visits, including the rest of today, and questions that are still open. */
private fun appointmentLines(
    appointments: List<Appointment>,
    questions: List<AppointmentQuestion>,
    today: LocalDate,
): List<ReportLine> {
    val upcoming = Appointments.upcoming(appointments, today, nowMinutes = 0)
    val open = questions.filter { !it.asked }
    if (upcoming.isEmpty() && open.isEmpty()) return emptyList()
    val lines = mutableListOf<ReportLine>()
    if (upcoming.isNotEmpty()) {
        lines += ReportLine.Heading(resPhrase(R.string.settings_report_appointments))
        upcoming.forEach { appointment ->
            val whenLabel = Appointments.scheduleLabel(appointment, Locale.US)
            val note = appointment.note?.trim()?.takeIf { it.isNotEmpty() }
            lines += ReportLine.Text(
                if (note == null) resPhrase(R.string.settings_report_appointment, whenLabel, appointment.title)
                else resPhrase(R.string.settings_report_appointment_note, whenLabel, appointment.title, note),
            )
        }
    }
    if (open.isNotEmpty()) {
        lines += ReportLine.Heading(resPhrase(R.string.settings_report_questions))
        open.forEach { lines += ReportLine.Text(rawPhrase(it.text)) }
    }
    return lines
}

private fun kickLines(sessions: List<KickSession>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val lines = KickSessions.completedHistory(sessions)
        .filter { startedInRange(it.startedAtEpochMs, from, today) }
        .take(KICK_SESSION_CAP)
        .map { session ->
            val date = sessionDate(session.startedAtEpochMs).format(reportDate)
            ReportLine.Text(
                pluralPhrase(
                    R.plurals.settings_report_kicks_line,
                    session.count,
                    date,
                    session.count,
                    kickDurationSuffix(session),
                ),
            )
        }
    if (lines.isEmpty()) return emptyList()
    return listOf(ReportLine.Heading(resPhrase(R.string.settings_report_kicks))) + lines
}

private fun contractionLines(sessions: List<ContractionSession>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val lines = sessions
        .filter { it.entries.isNotEmpty() && startedInRange(it.startedAtEpochMs, from, today) }
        .sortedByDescending { it.startedAtEpochMs }
        .map { ReportLine.Text(contractionSummary(it)) }
    if (lines.isEmpty()) return emptyList()
    return listOf(ReportLine.Heading(resPhrase(R.string.settings_report_contractions))) + lines
}

/** Omit a duration when the end stamp is missing or earlier than the start. 0ms is a real duration. */
private fun kickDurationSuffix(session: KickSession): String {
    val end = session.endedAtEpochMs ?: return ""
    if (end < session.startedAtEpochMs) return ""
    return ", ${ContractionStats.formatDurationWordsEnglish(end - session.startedAtEpochMs)}"
}

private fun contractionSummary(session: ContractionSession): Phrase {
    val date = sessionDate(session.startedAtEpochMs).format(reportDate)
    val completed = session.entries.filter { it.endEpochMs != null }
    if (completed.isEmpty()) return resPhrase(R.string.settings_report_timer_open, date)
    val count = completed.size
    val summaries = ContractionStats.summarizeEntries(completed)
    val duration = summaries.mapNotNull { summary ->
        val end = summary.entry.endEpochMs ?: return@mapNotNull null
        if (end < summary.entry.startEpochMs) null else summary.durationMs
    }.averageRounded()
    val interval = summaries.mapNotNull { it.intervalFromPreviousMs }.averageRounded()
    val parts = listOfNotNull(
        pluralPhrase(R.plurals.settings_report_contraction_count, count, date, count),
        duration?.let { resPhrase(R.string.settings_report_avg_duration, ContractionStats.formatDurationWordsEnglish(it)) },
        interval?.let { resPhrase(R.string.settings_report_avg_interval, ContractionStats.formatDurationWordsEnglish(it)) },
    )
    return if (parts.size == 1) parts.first() else Phrase(parts = parts, joiner = ", ")
}

private fun sessionDate(epochMs: Long): LocalDate =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()

private fun startedInRange(epochMs: Long, from: LocalDate, today: LocalDate): Boolean {
    val date = sessionDate(epochMs)
    return !date.isBefore(from) && !date.isAfter(today)
}

private fun List<Long>.averageRounded(): Long? = if (isEmpty()) null else average().roundToLong()

/** "Cramps: 3 days", most logged first, or "None logged". */
private fun countLines(entries: List<Enum<*>>): List<ReportLine> {
    if (entries.isEmpty()) return listOf(ReportLine.Text(resPhrase(R.string.settings_report_none)))
    return entries.groupingBy { it.label() }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { ReportLine.Text(pluralPhrase(R.plurals.settings_report_named_days, it.value, it.key, it.value)) }
}

/** The first non-blank line of [note], cut to [NOTE_MAX_CHARS]; "..." marks anything left out. */
private fun oneLine(note: String): String {
    val first = note.lines().first { it.isNotBlank() }.trim()
    val cut = first.take(NOTE_MAX_CHARS)
    return if (cut.length < note.trim().length) "$cut..." else cut
}

private fun dayCount(n: Int) = pluralPhrase(R.plurals.settings_day_count, n, n)

private fun oneDecimal(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
