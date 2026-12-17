package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Pure date calculations for pregnancy mode.
 *
 * Uses a 280-day (40-week) default from last period to estimated due date
 * (Naegele's estimate; exact clinical wording and calculation notes to verify
 * against NHS / WHO / ACOG).
 */
object PregnancyDates {
    const val GESTATION_DAYS = 280L
    const val MAX_GESTATION_WEEKS = 42

    data class GestationalAge(
        val weeks: Int,
        val days: Int,
    ) {
        fun format(): com.solene.app.text.ResText =
            com.solene.app.text.text(com.solene.app.R.string.preg_week_day, weeks, days)
        fun weekLabel(): com.solene.app.text.ResText =
            com.solene.app.text.text(com.solene.app.R.string.preg_week_short, weeks)
    }

    /** Trimester (1, 2 or 3) for a gestational week: weeks 0 to 13, 14 to 27, then 28 on. */
    fun trimester(week: Int): Int = when {
        week <= 13 -> 1
        week <= 27 -> 2
        else -> 3
    }

    fun parseDate(iso: String?): LocalDate? =
        iso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Estimated due date using the 280-day (40-week) calculation from last period. */
    fun dueDateFromLastPeriod(lastPeriodDate: LocalDate): LocalDate =
        lastPeriodDate.plusDays(GESTATION_DAYS)

    /** Estimated last period start derived from a 280-day calculation before [dueDate]. */
    fun lastPeriodFromDueDate(dueDate: LocalDate): LocalDate =
        dueDate.minusDays(GESTATION_DAYS)

    /** Effective gestational start date implied by [dueDate] (handles due-date overrides). */
    fun effectiveStartDate(dueDate: LocalDate): LocalDate =
        dueDate.minusDays(GESTATION_DAYS)

    /**
     * Gestational age on [on] counted from [effectiveStartDate] of [dueDate],
     * or null if [on] is before that start date.
     */
    fun gestationalAge(dueDate: LocalDate, on: LocalDate): GestationalAge? {
        val totalDays = ChronoUnit.DAYS.between(effectiveStartDate(dueDate), on).toInt()
        if (totalDays < 0) return null
        return GestationalAge(weeks = totalDays / 7, days = totalDays % 7)
    }

    fun gestationalAge(record: PregnancyRecord, on: LocalDate): GestationalAge? {
        val due = parseDate(record.dueDate) ?: return null
        return gestationalAge(due, on)
    }

    /**
     * Maps week-start dates in [year]/[month] to their gestational week number (0..[MAX_GESTATION_WEEKS]).
     * Ended pregnancies with [PregnancyRecord.hideAfterEnd] are omitted; other ended pregnancies
     * stop at their [PregnancyRecord.endedDate].
     */
    fun weekStartsInMonth(
        records: List<PregnancyRecord>,
        year: Int,
        month: Int,
        today: LocalDate,
    ): Map<LocalDate, Int> {
        if (records.isEmpty()) return emptyMap()
        val yearMonth = YearMonth.of(year, month)
        val firstOfMonth = yearMonth.atDay(1)
        val lastOfMonth = yearMonth.atEndOfMonth()
        val result = mutableMapOf<LocalDate, Int>()

        for (record in records) {
            if (record.endedDate != null && record.hideAfterEnd) continue
            val due = parseDate(record.dueDate) ?: continue
            val start = effectiveStartDate(due)
            val endLimit = record.endedDate?.let(::parseDate)
                ?: maxOf(today, start.plusWeeks(MAX_GESTATION_WEEKS.toLong()))

            val windowStart = maxOf(firstOfMonth, start)
            val windowEnd = minOf(lastOfMonth, endLimit)
            if (windowStart.isAfter(windowEnd)) continue

            var day = windowStart
            while (!day.isAfter(windowEnd)) {
                val totalDays = ChronoUnit.DAYS.between(start, day).toInt()
                if (totalDays >= 0 && totalDays % 7 == 0) {
                    val week = totalDays / 7
                    if (week <= MAX_GESTATION_WEEKS) {
                        result[day] = week
                    }
                }
                day = day.plusDays(1)
            }
        }
        return result
    }
}
