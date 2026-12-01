package com.solene.app.ui.settings

import com.solene.app.data.prediction.CycleHistory
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.ui.log.label
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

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
): List<ReportLine> {
    val lines = mutableListOf<ReportLine>(
        ReportLine.Title("Cycle report"),
        ReportLine.Text("${from.format(reportDate)} to ${today.format(reportDate)}"),
        ReportLine.Text("Generated ${today.format(reportDate)}"),
    )
    fun inRange(date: LocalDate) = !date.isBefore(from) && !date.isAfter(today)
    val rangeDays = days.filter { inRange(it.date) }.sortedBy { it.date }
    if (rangeDays.isEmpty()) return lines + ReportLine.Text(NO_DAYS_IN_RANGE)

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
    return lines
}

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
