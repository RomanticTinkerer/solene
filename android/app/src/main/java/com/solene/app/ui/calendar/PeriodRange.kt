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
 * [toSave] skips days that already have bleeding.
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
        val day = byDate[date]
        if (day?.bleeding != null) continue
        toSave += (day ?: CycleDay(date = date)).copy(bleeding = flow, bleedingExcluded = false)
        undo += day ?: CycleDay(date = date)
    }
    return PeriodRangePlan(dates, toSave, undo, capped, droppedFuture)
}

/**
 * Undo for one day of a period log: takes off the [added] bleeding and nothing else. [before] is the day as it
 * was before that. Bleeding she changed herself since then stays.
 */
internal fun CycleDay.withoutAddedBleeding(added: BleedingIntensity, before: CycleDay): CycleDay =
    if (bleeding != added || bleedingExcluded) {
        this
    } else {
        copy(bleeding = before.bleeding, bleedingExcluded = before.bleedingExcluded, periodStarted = before.periodStarted)
    }
