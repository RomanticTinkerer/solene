package com.solene.app.ui.settings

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

/** One line of the doctor report. The PDF renderer only draws these. */
sealed interface ReportLine {
    data class Title(val text: String) : ReportLine
    data class Heading(val text: String) : ReportLine
    data class Text(val text: String) : ReportLine

    /** A table row; [header] rows are drawn in bold. */
    data class Row(val cells: List<String>, val header: Boolean = false) : ReportLine
}

internal const val NO_DAYS_IN_RANGE = "No days logged in this range"
private const val TOP_ENTRIES = 8
private const val NOTE_MAX_CHARS = 100
private const val KICK_SESSION_CAP = 12
private val reportDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/**
 * The doctor report for [from] up to [today]. [days] is every logged day, since
 * finding period starts needs the history before [from]; [cycles] are the
 * completed cycles; ones entered at setup are left out since their dates are
 * counted back, not logged. [nextPeriod] is null when there is no estimate.
 */
fun buildDoctorReport(
    days: List<CycleDay>,
    cycles: List<CompletedCycle>,
    from: LocalDate,
    today: LocalDate,
    nextPeriod: LocalDate?,
    pregnancies: List<PregnancyRecord> = emptyList(),
    kickSessions: List<KickSession> = emptyList(),
    contractionSessions: List<ContractionSession> = emptyList(),
    appointments: List<Appointment> = emptyList(),
    appointmentQuestions: List<AppointmentQuestion> = emptyList(),
): List<ReportLine> {
    fun inRange(date: LocalDate) = !date.isBefore(from) && !date.isAfter(today)
    val rangeDays = days.filter { inRange(it.date) }.sortedBy { it.date }
    val pregnancy = pregnancyLines(pregnancies, from, today)
    val extra = pregnancy +
        appointmentLines(appointments, appointmentQuestions, today) +
        kickLines(kickSessions, from, today) +
        contractionLines(contractionSessions, from, today)
    val title = when {
        extra.isEmpty() -> "Cycle report"
        rangeDays.isEmpty() -> "Pregnancy report"
        else -> "Pregnancy and cycle report"
    }
    val lines = mutableListOf<ReportLine>(
        ReportLine.Title(title),
        ReportLine.Text("${from.format(reportDate)} to ${today.format(reportDate)}"),
        ReportLine.Text("Generated ${today.format(reportDate)}"),
    )
    if (rangeDays.isEmpty()) {
        return if (extra.isEmpty()) lines + ReportLine.Text(NO_DAYS_IN_RANGE) else lines + extra
    }

    val periodStarts = CycleHistory.periodStarts(days, null, today)
    val periodLengths = CycleHistory.periodLengths(days, periodStarts.filter(::inRange), today)
    val rangeCycles = cycles.filter { !it.enteredAtSetup && inRange(it.start) }.sortedBy { it.start }
    val cycleLengths = rangeCycles.map { it.length }

    lines += ReportLine.Heading("Summary")
    lines += ReportLine.Text("Finished cycles: ${rangeCycles.size}")
    if (cycleLengths.isNotEmpty()) {
        lines += ReportLine.Text(
            "Average cycle length: ${oneDecimal(cycleLengths.average())} days " +
                "(${cycleLengths.min()} to ${cycleLengths.max()})",
        )
    }
    if (periodLengths.isNotEmpty()) {
        lines += ReportLine.Text("Average period length: ${oneDecimal(periodLengths.values.average())} days")
    }
    periodStarts.lastOrNull()?.let { lines += ReportLine.Text("Last period start: ${it.format(reportDate)}") }
    nextPeriod?.let {
        val late = ChronoUnit.DAYS.between(it, today).toInt()
        val suffix = if (late > 0) " (${dayCount(late)} late)" else ""
        lines += ReportLine.Text("Next period estimate: ${it.format(reportDate)}$suffix")
    }

    lines += ReportLine.Heading("Cycles")
    if (rangeCycles.isEmpty()) {
        lines += ReportLine.Text("No finished cycles in this range")
    } else {
        lines += ReportLine.Row(listOf("Start", "Cycle length", "Period length", "Heaviest flow"), header = true)
        rangeCycles.forEach { cycle ->
            val heaviest = CycleHistory.mensesRun(days, cycle.start).mapNotNull { it.bleeding }.maxOrNull()
            lines += ReportLine.Row(
                listOf(
                    cycle.start.format(reportDate),
                    dayCount(cycle.length),
                    periodLengths[cycle.start]?.let(::dayCount) ?: "-",
                    heaviest?.label() ?: "-",
                ),
            )
        }
    }

    lines += ReportLine.Heading("Symptoms, pain and moods")
    lines += countLines(rangeDays.flatMap { it.symptoms + it.pain + it.moods }).take(TOP_ENTRIES)

    lines += ReportLine.Heading("Medication")
    lines += countLines(rangeDays.flatMap { it.medication })

    val tests = rangeDays.flatMap { day ->
        listOfNotNull(
            day.pregnancyTest?.let { "${day.date.format(reportDate)}: pregnancy test ${it.label().lowercase(Locale.US)}" },
            day.ovulationTest?.let { "${day.date.format(reportDate)}: ovulation test ${it.label().lowercase(Locale.US)}" },
        )
    }
    if (tests.isNotEmpty()) {
        lines += ReportLine.Heading("Test results")
        lines += tests.map(ReportLine::Text)
    }

    val notes = rangeDays.mapNotNull { day ->
        day.note?.takeIf { it.isNotBlank() }?.let { "${day.date.format(reportDate)}: ${oneLine(it)}" }
    }
    if (notes.isNotEmpty()) {
        lines += ReportLine.Heading("Notes")
        lines += notes.map(ReportLine::Text)
    }
    lines += extra
    return lines
}

/** Active pregnancies, plus ended ones whose dates overlap [from] to [today]. */
private fun pregnancyLines(pregnancies: List<PregnancyRecord>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val shown = pregnancies.filter { pregnancyOverlaps(it, from, today) }
    if (shown.isEmpty()) return emptyList()
    val lines = mutableListOf<ReportLine>(ReportLine.Heading("Pregnancy"))
    val (active, ended) = shown.partition { it.isActive }
    active.forEach { record ->
        val due = PregnancyDates.parseDate(record.dueDate)
        val lmp = PregnancyDates.parseDate(record.lastPeriodDate)
        val before = lines.size
        if (due != null) {
            val age = PregnancyDates.gestationalAge(due, today)?.format() ?: "Before week 0"
            lines += ReportLine.Text(age)
            lines += ReportLine.Text("Estimated due date: ${due.format(reportDate)}")
        }
        lmp?.let { lines += ReportLine.Text("Last period start: ${it.format(reportDate)}") }
        if (lines.size == before) lines += ReportLine.Text("Pregnancy dates could not be read")
    }
    ended.sortedByDescending { it.endedDate.orEmpty() }.forEach { record ->
        val lmp = PregnancyDates.parseDate(record.lastPeriodDate)?.format(reportDate) ?: record.lastPeriodDate
        val end = PregnancyDates.parseDate(record.endedDate)?.format(reportDate) ?: record.endedDate.orEmpty()
        val outcome = outcomeLabel(record.outcome)?.let { ", $it" }.orEmpty()
        lines += ReportLine.Text("Last period start: $lmp, ended $end$outcome")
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

private fun outcomeLabel(outcome: String?): String? = when (outcome) {
    Postpartum.BIRTH -> "Baby was born"
    Postpartum.LOSS -> "Pregnancy loss"
    null, "" -> null
    else -> outcome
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
        lines += ReportLine.Heading("Appointments")
        upcoming.forEach { appointment ->
            val note = appointment.note?.takeIf { it.isNotBlank() }?.let { " (${oneLine(it)})" }.orEmpty()
            lines += ReportLine.Text("${Appointments.scheduleLabel(appointment, Locale.US)}: ${appointment.title}$note")
        }
    }
    if (open.isNotEmpty()) {
        lines += ReportLine.Heading("Questions to ask")
        open.forEach { lines += ReportLine.Text(it.text) }
    }
    return lines
}

private fun kickLines(sessions: List<KickSession>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val lines = KickSessions.completedHistory(sessions)
        .filter { startedInRange(it.startedAtEpochMs, from, today) }
        .take(KICK_SESSION_CAP)
        .map { session ->
            val date = sessionDate(session.startedAtEpochMs).format(reportDate)
            val noun = if (session.count == 1) "movement" else "movements"
            ReportLine.Text("$date: ${session.count} $noun${kickDurationSuffix(session)}")
        }
    if (lines.isEmpty()) return emptyList()
    return listOf(ReportLine.Heading("Kick counter")) + lines
}

private fun contractionLines(sessions: List<ContractionSession>, from: LocalDate, today: LocalDate): List<ReportLine> {
    val lines = sessions
        .filter { it.entries.isNotEmpty() && startedInRange(it.startedAtEpochMs, from, today) }
        .sortedByDescending { it.startedAtEpochMs }
        .map { ReportLine.Text(contractionSummary(it)) }
    if (lines.isEmpty()) return emptyList()
    return listOf(ReportLine.Heading("Contractions")) + lines
}

/** Omit a duration when the end stamp is missing or earlier than the start. 0ms is a real duration. */
private fun kickDurationSuffix(session: KickSession): String {
    val end = session.endedAtEpochMs ?: return ""
    if (end < session.startedAtEpochMs) return ""
    return ", ${ContractionStats.formatDurationWords(end - session.startedAtEpochMs)}"
}

private fun contractionSummary(session: ContractionSession): String {
    val date = sessionDate(session.startedAtEpochMs).format(reportDate)
    val completed = session.entries.filter { it.endEpochMs != null }
    if (completed.isEmpty()) return "$date: timer still open"
    val count = completed.size
    val noun = if (count == 1) "contraction" else "contractions"
    val summaries = ContractionStats.summarizeEntries(completed)
    val duration = summaries.mapNotNull { summary ->
        val end = summary.entry.endEpochMs ?: return@mapNotNull null
        if (end < summary.entry.startEpochMs) null else summary.durationMs
    }.averageRounded()
    val interval = summaries.mapNotNull { it.intervalFromPreviousMs }.averageRounded()
    return listOfNotNull(
        "$date: $count $noun",
        duration?.let { "average duration ${ContractionStats.formatDurationWords(it)}" },
        interval?.let { "average interval ${ContractionStats.formatDurationWords(it)}" },
    ).joinToString(", ")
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
    if (entries.isEmpty()) return listOf(ReportLine.Text("None logged"))
    return entries.groupingBy { it.label() }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { ReportLine.Text("${it.key}: ${dayCount(it.value)}") }
}

/** The first non-blank line of [note], cut to [NOTE_MAX_CHARS]; "..." marks anything left out. */
private fun oneLine(note: String): String {
    val first = note.lines().first { it.isNotBlank() }.trim()
    val cut = first.take(NOTE_MAX_CHARS)
    return if (cut.length < note.trim().length) "$cut..." else cut
}

private fun dayCount(n: Int) = if (n == 1) "1 day" else "$n days"

private fun oneDecimal(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
