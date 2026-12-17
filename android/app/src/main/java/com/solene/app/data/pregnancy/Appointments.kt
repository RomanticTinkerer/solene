package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A short title, like "Midwife" or "Scan". */
const val APPOINTMENT_TITLE_MAX = 80

const val APPOINTMENT_NOTE_MAX = 400

const val APPOINTMENT_QUESTION_MAX = 200

private const val MINUTES_PER_DAY = 24 * 60

private val whitespace = Regex("\\s+")

/**
 * Upcoming and past visits, and the short text stored for a title, note or question.
 * An appointment with no time stays for the whole day. One with a time passes once that minute has.
 */
object Appointments {

    fun upcoming(appointments: List<Appointment>, today: LocalDate, nowMinutes: Int): List<Appointment> =
        appointments
            .filter { isUpcoming(it, today, nowMinutes) }
            .sortedWith(compareBy({ it.date }, { sortMinute(it) }, { it.id }))

    fun past(appointments: List<Appointment>, today: LocalDate, nowMinutes: Int): List<Appointment> =
        appointments
            .filter { dateOf(it) != null && !isUpcoming(it, today, nowMinutes) }
            .sortedWith(compareByDescending<Appointment> { it.date }.thenByDescending { it.timeMinutes ?: -1 }.thenBy { it.id })

    /** The soonest visit that has not passed. Null when there isn't one. */
    fun nextUpcoming(appointments: List<Appointment>, today: LocalDate, nowMinutes: Int): Appointment? =
        upcoming(appointments, today, nowMinutes).firstOrNull()

    fun openCount(questions: List<AppointmentQuestion>): Int = questions.count { !it.asked }

    fun isUpcoming(appointment: Appointment, today: LocalDate, nowMinutes: Int): Boolean {
        val date = dateOf(appointment) ?: return false
        if (date.isAfter(today)) return true
        if (date.isBefore(today)) return false
        val time = clockMinute(appointment) ?: return true
        return time >= nowMinutes
    }

    /** Blank titles are dropped. A time outside the day is stored as no time. */
    fun normalize(appointment: Appointment): Appointment? {
        val title = appointment.title.trim().replace(whitespace, " ").take(APPOINTMENT_TITLE_MAX)
            .takeIf { it.isNotEmpty() } ?: return null
        val date = dateOf(appointment)?.toString() ?: return null
        val note = appointment.note?.trim()?.take(APPOINTMENT_NOTE_MAX)?.takeIf { it.isNotEmpty() }
        return appointment.copy(title = title, date = date, timeMinutes = clockMinute(appointment), note = note)
    }

    fun normalize(question: AppointmentQuestion): AppointmentQuestion? {
        val text = question.text.trim().replace(whitespace, " ").take(APPOINTMENT_QUESTION_MAX)
            .takeIf { it.isNotEmpty() } ?: return null
        return question.copy(text = text)
    }

    /** "Dec 20, 2026, 3:00 PM", or the date alone when there is no time. */
    fun scheduleLabel(appointment: Appointment, locale: Locale = Locale.getDefault()): String {
        val date = dateOf(appointment) ?: return appointment.date
        val dateText = date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
        val minutes = clockMinute(appointment) ?: return dateText
        val time = LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern("h:mm a", locale))
        return "$dateText, $time"
    }

    private fun dateOf(appointment: Appointment): LocalDate? =
        runCatching { LocalDate.parse(appointment.date) }.getOrNull()

    /** Null when the visit has no time, or the stored minute is not a real time of day. */
    private fun clockMinute(appointment: Appointment): Int? =
        appointment.timeMinutes?.takeIf { it in 0 until MINUTES_PER_DAY }

    private fun sortMinute(appointment: Appointment): Int = clockMinute(appointment) ?: Int.MAX_VALUE
}
