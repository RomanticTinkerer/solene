package com.solene.app.data.healthconnect

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class TrendMetric { RESTING_HEART_RATE, BASAL_TEMPERATURE, SKIN_TEMPERATURE }

/**
 * One metric across the current cycle. [values] index 0 is cycle day 1; null means no reading that day.
 * [baseline] is the user's own first-half mean, never a population value.
 */
data class CycleTrend(
    val metric: TrendMetric,
    val values: List<Double?>,
    val baseline: Double?,
    val secondHalfDifference: Double?,
    val lastReadingAt: Instant?,
)

const val MIN_TREND_POINTS = 3

/**
 * Lines [history] up by cycle day, where day 1 is [cycleStart] and the last day is [cycleToday].
 * The first half is days 1..cycleLength/2 (or half the days so far when the length is unknown).
 * Returns null with fewer than [MIN_TREND_POINTS] readings in the cycle.
 */
fun buildCycleTrend(
    history: List<DailyWearableSummary>,
    cycleStart: LocalDate,
    cycleToday: LocalDate,
    cycleLength: Int,
    metric: TrendMetric,
): CycleTrend? {
    if (cycleToday.isBefore(cycleStart)) return null
    val byDate = history.associateBy { it.date }
    val days = ChronoUnit.DAYS.between(cycleStart, cycleToday).toInt() + 1
    val readings = (0 until days).map { byDate[cycleStart.plusDays(it.toLong())]?.reading(metric) }
    val values = readings.map { it?.first }
    if (values.count { it != null } < MIN_TREND_POINTS) return null

    val half = (cycleLength.takeIf { it > 0 } ?: days) / 2
    val baseline = values.take(half).meanOrNull()
    val secondHalf = values.drop(half).meanOrNull()
    return CycleTrend(
        metric = metric,
        values = values,
        baseline = baseline,
        secondHalfDifference = if (baseline != null && secondHalf != null) secondHalf - baseline else null,
        lastReadingAt = readings.mapNotNull { it?.second }.maxOrNull(),
    )
}

private fun List<Double?>.meanOrNull(): Double? =
    filterNotNull().takeIf { it.size >= MIN_TREND_POINTS }?.average()

private fun DailyWearableSummary.reading(metric: TrendMetric): Pair<Double, Instant?>? = when (metric) {
    TrendMetric.RESTING_HEART_RATE -> restingHeartRateBpm?.let { it.toDouble() to restingHeartRateAt }
    TrendMetric.BASAL_TEMPERATURE -> basalTemperatureCelsius?.let { it to basalTemperatureAt }
    TrendMetric.SKIN_TEMPERATURE -> skinTemperatureDeltaCelsius?.let { it to skinTemperatureAt }
}
