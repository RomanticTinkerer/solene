package com.solene.app.data.healthconnect

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

data class DailyWearableSummary(
    val date: LocalDate,
    val restingHeartRateBpm: Long? = null,
    val basalTemperatureCelsius: Double? = null,
    val skinTemperatureDeltaCelsius: Double? = null,
    val sleepMinutes: Long? = null,
    val steps: Long? = null,
    val activeCaloriesKcal: Double? = null,
    val restingHeartRateAt: Instant? = null,
    val basalTemperatureAt: Instant? = null,
    val skinTemperatureAt: Instant? = null,
)

data class TemperaturePrefill(
    val celsius: Double,
    val recordedAt: Instant,
    val sourceApp: String? = null,
)

data class InstantVitalSample<T>(
    val time: Instant,
    val zoneOffset: ZoneOffset?,
    val value: T,
    val sourceApp: String? = null,
)

data class IntervalVitalSample<T>(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val value: T,
    val sourceApp: String? = null,
)

const val MIN_BASAL_TEMP_CELSIUS = 35.0
const val MAX_BASAL_TEMP_CELSIUS = 42.0

fun recordDate(
    time: Instant,
    offset: ZoneOffset?,
    fallbackZone: ZoneId = ZoneId.systemDefault(),
): LocalDate = time.atZone(offset ?: fallbackZone).toLocalDate()

fun intervalWakeUpDate(
    endTime: Instant,
    endOffset: ZoneOffset?,
    startOffset: ZoneOffset?,
    fallbackZone: ZoneId = ZoneId.systemDefault(),
): LocalDate = endTime.atZone(endOffset ?: startOffset ?: fallbackZone).toLocalDate()

/**
 * Builds one summary per calendar day for the last [days] days ending at [endDate].
 * Missing metrics stay null; overnight intervals belong to their wake-up date in their own offset.
 */
fun buildDailyWearableHistory(
    days: Int,
    endDate: LocalDate,
    restingHeartRate: List<InstantVitalSample<Long>> = emptyList(),
    basalTemperature: List<InstantVitalSample<Double>> = emptyList(),
    skinTemperatureDelta: List<IntervalVitalSample<Double>> = emptyList(),
    sleepSessions: List<IntervalVitalSample<Long>> = emptyList(),
    stepsByDate: Map<LocalDate, Long> = emptyMap(),
    fallbackZone: ZoneId = ZoneId.systemDefault(),
): List<DailyWearableSummary> {
    if (days <= 0) return emptyList()

    val rhrByDate = latestInstantByDate(restingHeartRate, fallbackZone) { it > 0 }
    val basalByDate = latestInstantByDate(basalTemperature, fallbackZone) {
        it.isFinite() && it in MIN_BASAL_TEMP_CELSIUS..MAX_BASAL_TEMP_CELSIUS
    }
    val skinByDate = latestIntervalByDate(skinTemperatureDelta, fallbackZone) { it.isFinite() }
    val sleepByDate = sleepMinutesByDate(sleepSessions, fallbackZone)

    val startOffset = days - 1
    return (startOffset downTo 0).map { daysAgo ->
        val date = endDate.minusDays(daysAgo.toLong())
        DailyWearableSummary(
            date = date,
            restingHeartRateBpm = rhrByDate[date]?.value,
            basalTemperatureCelsius = basalByDate[date]?.value?.let(::roundTwoDecimals),
            skinTemperatureDeltaCelsius = skinByDate[date]?.value,
            sleepMinutes = sleepByDate[date],
            steps = stepsByDate[date]?.takeIf { it > 0 },
            restingHeartRateAt = rhrByDate[date]?.time,
            basalTemperatureAt = basalByDate[date]?.time,
            skinTemperatureAt = skinByDate[date]?.endTime,
        )
    }
}

/**
 * Returns a prefill only when [loggedTemperature] is null and a valid basal reading exists on [targetDate].
 */
fun resolveTemperaturePrefill(
    loggedTemperature: Double?,
    basalRecords: List<InstantVitalSample<Double>>,
    targetDate: LocalDate,
    fallbackZone: ZoneId = ZoneId.systemDefault(),
): TemperaturePrefill? {
    if (loggedTemperature != null) return null
    val latest = basalRecords
        .asSequence()
        .filter { it.value.isFinite() && it.value in MIN_BASAL_TEMP_CELSIUS..MAX_BASAL_TEMP_CELSIUS }
        .filter { recordDate(it.time, it.zoneOffset, fallbackZone) == targetDate }
        .maxWithOrNull(compareBy<InstantVitalSample<Double>> { it.time }.thenBy { it.sourceApp.orEmpty() })
        ?: return null
    return TemperaturePrefill(
        celsius = roundTwoDecimals(latest.value),
        recordedAt = latest.time,
        sourceApp = latest.sourceApp,
    )
}

private fun <T> latestInstantByDate(
    samples: List<InstantVitalSample<T>>,
    fallbackZone: ZoneId,
    isValid: (T) -> Boolean,
): Map<LocalDate, InstantVitalSample<T>> {
    return samples
        .asSequence()
        .filter { isValid(it.value) }
        .groupBy { recordDate(it.time, it.zoneOffset, fallbackZone) }
        .mapValues { (_, daySamples) ->
            daySamples
                .maxWith(compareBy<InstantVitalSample<T>> { it.time }.thenBy { it.sourceApp.orEmpty() })
        }
}

private fun <T> latestIntervalByDate(
    samples: List<IntervalVitalSample<T>>,
    fallbackZone: ZoneId,
    isValid: (T) -> Boolean,
): Map<LocalDate, IntervalVitalSample<T>> {
    return samples
        .asSequence()
        .filter { isValid(it.value) }
        .groupBy { intervalWakeUpDate(it.endTime, it.endZoneOffset, it.startZoneOffset, fallbackZone) }
        .mapValues { (_, daySamples) ->
            daySamples
                .maxWith(compareBy<IntervalVitalSample<T>> { it.endTime }.thenBy { it.sourceApp.orEmpty() })
        }
}

/** Picks one deterministic source per wake-up date so overlapping apps do not double-count sleep. */
private fun sleepMinutesByDate(
    sessions: List<IntervalVitalSample<Long>>,
    fallbackZone: ZoneId,
): Map<LocalDate, Long> {
    return sessions
        .asSequence()
        .filter { it.value > 0 }
        .groupBy { intervalWakeUpDate(it.endTime, it.endZoneOffset, it.startZoneOffset, fallbackZone) }
        .mapNotNull { (date, daySessions) ->
            val primarySource = daySessions
                .maxWith(compareBy<IntervalVitalSample<Long>> { it.endTime }.thenBy { it.sourceApp.orEmpty() })
                .sourceApp
            val totalMinutes = daySessions
                .filter { it.sourceApp == primarySource }
                .sumOf { it.value }
            if (totalMinutes > 0) date to totalMinutes else null
        }
        .toMap()
}

private fun roundTwoDecimals(value: Double): Double = (value * 100.0).roundToInt() / 100.0
