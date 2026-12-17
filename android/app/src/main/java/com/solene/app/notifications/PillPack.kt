package com.solene.app.notifications

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Where a date falls in a pill pack. [number] counts from 1 across the whole pack. */
data class PillPackDay(val number: Int, val activeDays: Int, val breakDays: Int) {
    val isActive: Boolean get() = number <= activeDays
    val breakNumber: Int get() = number - activeDays
}

/** Packs repeat back to back from [start]. Null before [start] or for a pack with no active days. */
fun pillPackDay(start: LocalDate, activeDays: Int, breakDays: Int, date: LocalDate): PillPackDay? {
    if (activeDays < 1 || breakDays < 0 || date.isBefore(start)) return null
    val length = activeDays + breakDays
    val offset = ChronoUnit.DAYS.between(start, date) % length
    return PillPackDay(number = offset.toInt() + 1, activeDays = activeDays, breakDays = breakDays)
}

/** The short status shown in Settings, e.g. "Pill 12 of 21 today, taken". */
fun pillStatusText(day: PillPackDay?, taken: Boolean): com.solene.app.text.ResText = when {
    day == null -> com.solene.app.text.text(com.solene.app.R.string.pill_starts_later)
    !day.isActive -> com.solene.app.text.text(com.solene.app.R.string.pill_break_day, day.breakNumber, day.breakDays)
    taken -> com.solene.app.text.text(com.solene.app.R.string.pill_taken_today, day.number, day.activeDays)
    else -> com.solene.app.text.text(com.solene.app.R.string.pill_today, day.number, day.activeDays)
}
