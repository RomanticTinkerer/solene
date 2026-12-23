package com.solene.app.domain.model

import androidx.core.text.util.LocalePreferences
import java.time.DayOfWeek

/** The first column of the calendar. [PHONE] goes by the phone's region settings. */
enum class WeekStart(private val day: DayOfWeek?) {
    PHONE(null),
    MONDAY(DayOfWeek.MONDAY),
    SATURDAY(DayOfWeek.SATURDAY),
    SUNDAY(DayOfWeek.SUNDAY),
    ;

    fun firstDay(): DayOfWeek = day
        ?: LocalePreferences.getFirstDayOfWeek().let { short -> DayOfWeek.entries.find { it.name.startsWith(short, ignoreCase = true) } }
        ?: DayOfWeek.MONDAY
}

/** How many columns [day] is from the first one, when the week starts on this day. */
fun DayOfWeek.columnsTo(day: DayOfWeek): Int = (day.value - value + 7) % 7
