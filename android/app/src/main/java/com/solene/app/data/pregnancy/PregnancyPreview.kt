package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import java.time.LocalDate

/** Gestational day is the remainder after whole weeks, so it runs 0 to 6. */
internal const val GESTATION_DAY_MAX = 6

internal data class PregnancySpan(val lastPeriod: LocalDate, val due: LocalDate)

/**
 * Last period and due date that make [PregnancyDates.gestationalAge] return [week] and [day] on [today].
 * Weeks outside the Home card (4 to 42) and days outside 0 to 6 are pulled back into range.
 */
internal fun pregnancySpanFor(today: LocalDate, week: Int, day: Int): PregnancySpan {
    val safeWeek = week.coerceIn(PregnancyWeekGuide.MIN_WEEK, PregnancyWeekGuide.MAX_WEEK)
    val safeDay = day.coerceIn(0, GESTATION_DAY_MAX)
    val lastPeriod = today.minusDays(safeWeek * 7L + safeDay)
    return PregnancySpan(lastPeriod, lastPeriod.plusDays(PregnancyDates.GESTATION_DAYS))
}

/** Active pregnancy gets [week] and [day]. Other records stay. A new one is added when none is active. */
internal fun recordsForWeek(
    records: List<PregnancyRecord>,
    today: LocalDate,
    week: Int,
    day: Int,
    newId: String,
): List<PregnancyRecord> {
    val span = pregnancySpanFor(today, week, day)
    val lastPeriod = span.lastPeriod.toString()
    val due = span.due.toString()
    val index = records.indexOfLast { it.endedDate == null }
    return if (index >= 0) {
        records.mapIndexed { i, record ->
            if (i == index) record.copy(lastPeriodDate = lastPeriod, dueDate = due) else record
        }
    } else {
        records + PregnancyRecord(id = newId, lastPeriodDate = lastPeriod, dueDate = due)
    }
}

/**
 * One ended record so [Postpartum.info] shows the birth or loss card.
 * Postpartum uses the latest ended date and stops if that one is hidden, so other records
 * are left out until the saved copy is written back.
 */
internal fun recordsForEnding(
    records: List<PregnancyRecord>,
    today: LocalDate,
    outcome: String,
    daysSince: Int,
    newId: String,
): List<PregnancyRecord> {
    require(outcome == Postpartum.BIRTH || outcome == Postpartum.LOSS)
    val maxDays = if (outcome == Postpartum.BIRTH) Postpartum.BIRTH_DAYS else Postpartum.LOSS_DAYS
    val days = daysSince.coerceIn(0, maxDays.toInt())
    val ended = today.minusDays(days.toLong())
    val active = records.lastOrNull { it.endedDate == null }
    val record = if (active != null) {
        active.copy(endedDate = ended.toString(), hideAfterEnd = false, outcome = outcome)
    } else {
        val start = ended.minusDays(PregnancyDates.GESTATION_DAYS)
        PregnancyRecord(
            id = newId,
            lastPeriodDate = start.toString(),
            dueDate = ended.toString(),
            endedDate = ended.toString(),
            hideAfterEnd = false,
            outcome = outcome,
        )
    }
    return listOf(record)
}
