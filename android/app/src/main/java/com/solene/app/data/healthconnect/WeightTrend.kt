package com.solene.app.data.healthconnect

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

private const val DAYS_30 = 30L
private const val MIN_SPAN_30 = 25L
private const val DAYS_90 = 90L
private const val MIN_SPAN_90 = 80L
private const val WEEKLY_BUCKETS = 12
private const val PREGNANCY_MATCH_WINDOW_DAYS = 14L
private const val KG_TO_LB = 1.0 / 0.45359237

enum class WeightUnit(val label: Int, val kgFactor: Double) {
    KG(com.solene.app.R.string.units_kg, 1.0),
    LB(com.solene.app.R.string.units_lb, KG_TO_LB),
}

fun weightUnitForLocale(locale: Locale = Locale.getDefault()): WeightUnit =
    if (locale.country.uppercase(Locale.ROOT) in setOf("US", "LR", "MM")) {
        WeightUnit.LB
    } else {
        WeightUnit.KG
    }

fun formatWeightValue(kg: Double, unit: WeightUnit, locale: Locale = Locale.getDefault()): com.solene.app.text.ResText =
    com.solene.app.text.text(
        if (unit == WeightUnit.KG) com.solene.app.R.string.units_weight_kg else com.solene.app.R.string.units_weight_lb,
        String.format(locale, "%.1f", kg * unit.kgFactor),
    )

fun formatWeightDelta(deltaKg: Double, unit: WeightUnit, locale: Locale = Locale.getDefault()): com.solene.app.text.ResText {
    val rounded = round(deltaKg * unit.kgFactor * 10.0) / 10.0
    val safe = if (rounded == 0.0) 0.0 else rounded
    val id = if (unit == WeightUnit.KG) com.solene.app.R.string.units_weight_kg else com.solene.app.R.string.units_weight_lb
    return com.solene.app.text.text(id, String.format(locale, "%+.1f", safe))
}

data class WeightTrend(
    val latestKg: Double,
    val latestDate: LocalDate,
    val change30DaysKg: Double?,
    val change90DaysKg: Double?,
    val changeSincePregnancyStartKg: Double?,
    val weeklyAveragesKg: List<Double?>,
)

/**
 * Summarizes Health Connect weight [readings] (`(Instant, kg)`): latest value and date,
 * 30/90-day changes when readings span at least 25/80 days before the latest, change since
 * [pregnancyStart] using the closest reading within 14 days, and 12 weekly averages ending at
 * the latest reading's date (null for weeks with no readings).
 */
fun buildWeightTrend(
    readings: List<Pair<Instant, Double>>,
    pregnancyStart: LocalDate? = null,
    zone: ZoneId = ZoneId.systemDefault(),
): WeightTrend? {
    val latest = readings.maxByOrNull { it.first } ?: return null
    val dated = readings.map { (time, kg) -> Triple(time, time.atZone(zone).toLocalDate(), kg) }
    val latestTime = latest.first
    val latestDate = latestTime.atZone(zone).toLocalDate()
    val latestKg = latest.second

    fun periodChange(targetDays: Long, minSpanDays: Long): Double? {
        val targetTime = latestTime.minus(targetDays, ChronoUnit.DAYS)
        val baseline = dated
            .filter { ChronoUnit.DAYS.between(it.second, latestDate) >= minSpanDays }
            .minByOrNull { abs(Duration.between(it.first, targetTime).seconds) }
            ?: return null
        return latestKg - baseline.third
    }

    val changeSincePregnancyStart = pregnancyStart?.let { start ->
        if (latestDate.isBefore(start)) return@let null
        val startMidday = start.atTime(12, 0).atZone(zone).toInstant()
        val baseline = dated
            .filter { abs(ChronoUnit.DAYS.between(start, it.second)) <= PREGNANCY_MATCH_WINDOW_DAYS }
            .minWithOrNull(
                compareBy<Triple<Instant, LocalDate, Double>>(
                    { abs(ChronoUnit.DAYS.between(start, it.second)) },
                    { abs(Duration.between(it.first, startMidday).seconds) },
                ),
            )
            ?: return@let null
        if (baseline.first == latestTime) null else latestKg - baseline.third
    }

    val weeklyBuckets = Array(WEEKLY_BUCKETS) { mutableListOf<Double>() }
    for ((_, date, kg) in dated) {
        val daysAgo = ChronoUnit.DAYS.between(date, latestDate)
        if (daysAgo in 0L until (WEEKLY_BUCKETS * 7L)) {
            val index = WEEKLY_BUCKETS - 1 - (daysAgo / 7L).toInt()
            weeklyBuckets[index].add(kg)
        }
    }
    val weeklyAverages = weeklyBuckets.map { bucket ->
        if (bucket.isEmpty()) null else bucket.average()
    }

    return WeightTrend(
        latestKg = latestKg,
        latestDate = latestDate,
        change30DaysKg = periodChange(DAYS_30, MIN_SPAN_30),
        change90DaysKg = periodChange(DAYS_90, MIN_SPAN_90),
        changeSincePregnancyStartKg = changeSincePregnancyStart,
        weeklyAveragesKg = weeklyAverages,
    )
}
