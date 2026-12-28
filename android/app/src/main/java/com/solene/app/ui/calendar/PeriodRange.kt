package com.solene.app.ui.calendar

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Longest period this flow will write in one go. */
internal const val MAX_PERIOD_DAYS = 15

/**
 * What a calendar period log would change.
 * [dates] is the range that will be saved, earliest first.
 * [toSave] skips days that already have bleeding, except a first day with only spotting: that one gets
 * [CycleDay.periodStarted], so her period starts where she said.
 * [undo] is those days as they were, or an empty day when nothing was logged. See [withoutAddedBleeding].
 */
internal data class PeriodRangePlan(
    val dates: List<LocalDate>,
    val toSave: List<CycleDay>,
    val undo: List<CycleDay>,
    val capped: Boolean,
    val droppedFuture: Boolean,
)

/**
 * Days to log between the two taps.
 * Existing bleeding stays as it was. Other logged fields stay, and bleeding is added.
 * Days after [today] are left out. More than [maxDays] loggable days keeps the earliest ones.
 */
internal fun planPeriodRange(
    first: LocalDate,
    second: LocalDate,
    flow: BleedingIntensity,
    today: LocalDate,
    existing: List<CycleDay>,
    maxDays: Int = MAX_PERIOD_DAYS,
): PeriodRangePlan {
    val earlier = minOf(first, second)
    val later = maxOf(first, second)
    val droppedFuture = later.isAfter(today)
    val lastLoggable = minOf(later, today)
    if (lastLoggable.isBefore(earlier)) {
        return PeriodRangePlan(emptyList(), emptyList(), emptyList(), capped = false, droppedFuture = true)
    }
    val loggableCount = ChronoUnit.DAYS.between(earlier, lastLoggable) + 1
    val capped = loggableCount > maxDays
    val count = loggableCount.coerceAtMost(maxDays.toLong()).toInt()
    val dates = List(count) { earlier.plusDays(it.toLong()) }
    val byDate = existing.associateBy { it.date }
    val toSave = ArrayList<CycleDay>(count)
    val undo = ArrayList<CycleDay>(count)
    for (date in dates) {
        val day = byDate[date] ?: CycleDay(date = date)
        val started = date == earlier && (day.bleeding ?: flow) == BleedingIntensity.SPOTTING &&
            (day.bleeding == null || !day.bleedingExcluded)
        toSave += when {
            day.bleeding == null -> day.copy(bleeding = flow, bleedingExcluded = false, periodStarted = started)
            started && !day.periodStarted -> day.copy(periodStarted = true)
            else -> continue
        }
        undo += day
    }
    return PeriodRangePlan(dates, toSave, undo, capped, droppedFuture)
}

/**
 * Undo for one day of a period log: takes off the [added] bleeding, or only the period start when the day kept its
 * bleeding, and nothing else. [before] is the day as it was before that. Bleeding she changed herself since then stays.
 */
internal fun CycleDay.withoutAddedBleeding(added: BleedingIntensity, before: CycleDay): CycleDay = when {
    bleedingExcluded -> this
    bleeding == before.bleeding -> copy(periodStarted = before.periodStarted)
    bleeding == added -> copy(bleeding = before.bleeding, bleedingExcluded = before.bleedingExcluded, periodStarted = before.periodStarted)
    else -> this
}
