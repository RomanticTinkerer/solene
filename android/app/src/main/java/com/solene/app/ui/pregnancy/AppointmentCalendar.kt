package com.solene.app.ui.pregnancy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.pregnancy.Appointments
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private const val EVENT_DIR = "vnd.android.cursor.dir/event"
private const val HOUR_MS = 60L * 60L * 1000L

/**
 * Hands the visit to the calendar app. No calendar permission: the app inserts the event itself.
 * An all-day visit uses UTC midnight, which is how calendar apps keep the day from shifting.
 */
fun appointmentCalendarIntent(appointment: Appointment, zone: ZoneId): Intent {
    val date = LocalDate.parse(appointment.date)
    val minutes = appointment.timeMinutes?.takeIf { it in 0 until 24 * 60 }
    val start: Long
    val end: Long
    val allDay: Boolean
    if (minutes == null) {
        start = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        end = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        allDay = true
    } else {
        start = date.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
        end = start + HOUR_MS
        allDay = false
    }
    return Intent(Intent.ACTION_INSERT).apply {
        setDataAndType(CalendarContract.Events.CONTENT_URI, EVENT_DIR)
        putExtra(CalendarContract.Events.TITLE, appointment.title)
        appointment.note?.let { putExtra(CalendarContract.Events.DESCRIPTION, it) }
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
    }
}

/** Opens the calendar app, or leaves a short message when the phone has none. */
fun addAppointmentToCalendar(context: Context, appointment: Appointment, zone: ZoneId): String? =
    try {
        context.startActivity(appointmentCalendarIntent(appointment, zone))
        null
    } catch (_: ActivityNotFoundException) {
        "No calendar app on this phone."
    }

/** "2 questions still to ask", or a quiet line when they are all ticked. */
fun openQuestionLabel(count: Int): String = when (count) {
    0 -> "All questions asked"
    1 -> "1 question still to ask"
    else -> "$count questions still to ask"
}

/** Date line used on the cards. Kept here so the screen and the home card match. */
fun appointmentWhen(appointment: Appointment): String = Appointments.scheduleLabel(appointment)
