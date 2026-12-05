package com.solene.app.data.healthconnect

import androidx.health.connect.client.records.MenstruationFlowRecord
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

data class MenstruationFlowSample(
    val time: Instant,
    val zoneOffset: ZoneOffset?,
    val flow: Int,
)

data class MenstruationPeriodSample(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
)

data class MenstruationImportPreview(
    val daysToImport: List<CycleDay>,
    val skippedCount: Int,
    val totalFoundCount: Int,
    val periodCount: Int,
    val earliestDate: LocalDate?,
    val latestDate: LocalDate?,
)

fun mapMenstruationFlow(flow: Int): BleedingIntensity = when (flow) {
    MenstruationFlowRecord.FLOW_LIGHT -> BleedingIntensity.LIGHT
    MenstruationFlowRecord.FLOW_MEDIUM -> BleedingIntensity.MEDIUM
    MenstruationFlowRecord.FLOW_HEAVY -> BleedingIntensity.HEAVY
    else -> BleedingIntensity.MEDIUM
}

/**
 * Reverse of [mapMenstruationFlow], so a written day reads back as the same intensity.
 * Spotting and excluded bleeds are not period flow, so they have no record (null).
 */
fun menstruationFlowFor(day: CycleDay?): Int? {
    if (day == null || day.bleedingExcluded) return null
    return when (day.bleeding) {
        BleedingIntensity.LIGHT -> MenstruationFlowRecord.FLOW_LIGHT
        BleedingIntensity.MEDIUM -> MenstruationFlowRecord.FLOW_MEDIUM
        BleedingIntensity.HEAVY -> MenstruationFlowRecord.FLOW_HEAVY
        BleedingIntensity.SPOTTING, null -> null
    }
}

/** One Health Connect change after a day is saved. A null [flow] deletes Solene's record for [date]. */
data class MenstruationWriteBack(val date: LocalDate, val flow: Int?)

/** Null when write-back is off or the day's flow did not change. */
fun planMenstruationWriteBack(enabled: Boolean, previous: CycleDay?, updated: CycleDay): MenstruationWriteBack? {
    if (!enabled) return null
    val flow = menstruationFlowFor(updated)
    if (flow == menstruationFlowFor(previous)) return null
    return MenstruationWriteBack(updated.date, flow)
}

/**
 * Maps Health Connect flow and period records into candidate [CycleDay] entries
 * without overwriting any date that already has logged data in [existingDays].
 */
fun planMenstruationImport(
    flowRecords: List<MenstruationFlowSample>,
    periodRecords: List<MenstruationPeriodSample>,
    existingDays: List<CycleDay>,
    fallbackZone: ZoneId = ZoneId.systemDefault(),
): MenstruationImportPreview {
    val flowByDate = flowRecords
        .groupBy { recordDate(it.time, it.zoneOffset, fallbackZone) }
        .mapValues { (_, samples) ->
            val chosen = samples.maxWith(
                compareBy<MenstruationFlowSample> { it.flow != MenstruationFlowRecord.FLOW_UNKNOWN }
                    .thenBy { it.time }
                    .thenBy { it.flow },
            )
            mapMenstruationFlow(chosen.flow)
        }

    val mergedByDate = flowByDate.toMutableMap()
    for (period in periodRecords) {
        val startDate = recordDate(period.startTime, period.startZoneOffset, fallbackZone)
        val endInstant = if (period.endTime.isAfter(period.startTime)) {
            period.endTime.minusNanos(1)
        } else {
            period.startTime
        }
        val endDate = recordDate(endInstant, period.endZoneOffset ?: period.startZoneOffset, fallbackZone)
        if (endDate.isBefore(startDate)) continue
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            mergedByDate.putIfAbsent(cursor, BleedingIntensity.MEDIUM)
            cursor = cursor.plusDays(1)
        }
    }

    val sortedDates = mergedByDate.keys.sorted()
    val existingDates = existingDays.filter { it.hasData() }.mapTo(hashSetOf()) { it.date }
    val daysToImport = mutableListOf<CycleDay>()
    var skippedCount = 0
    for (date in sortedDates) {
        if (date in existingDates) {
            skippedCount++
        } else {
            daysToImport += CycleDay(date = date, bleeding = mergedByDate.getValue(date))
        }
    }

    return MenstruationImportPreview(
        daysToImport = daysToImport,
        skippedCount = skippedCount,
        totalFoundCount = sortedDates.size,
        periodCount = countPeriods(sortedDates),
        earliestDate = sortedDates.firstOrNull(),
        latestDate = sortedDates.lastOrNull(),
    )
}

fun formatMenstruationImportSummary(
    preview: MenstruationImportPreview,
    dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM),
): String {
    val earliest = preview.earliestDate?.format(dateFormatter)
    val latest = preview.latestDate?.format(dateFormatter)
    val rangeText = when {
        earliest == null -> ""
        earliest == latest -> " ($earliest)"
        else -> " ($earliest to $latest)"
    }
    if (preview.daysToImport.isEmpty()) {
        return "Found ${preview.totalFoundCount} bleeding ${dayWord(preview.totalFoundCount)} " +
            "across ${preview.periodCount} ${periodWord(preview.periodCount)}$rangeText. " +
            "All ${preview.skippedCount} already have logged data, so nothing will be overwritten."
    }
    val importCount = preview.daysToImport.size
    val skippedNote = if (preview.skippedCount > 0) {
        "${preview.skippedCount} already-logged ${dayWord(preview.skippedCount)} will be skipped, not overwritten."
    } else {
        "None skipped. Days you already logged won't be overwritten."
    }
    return "Ready to import $importCount bleeding ${dayWord(importCount)} " +
        "across ${preview.periodCount} ${periodWord(preview.periodCount)}$rangeText. $skippedNote"
}

private fun countPeriods(sortedDates: List<LocalDate>): Int {
    if (sortedDates.isEmpty()) return 0
    var periods = 0
    var previous: LocalDate? = null
    for (date in sortedDates) {
        if (previous == null || ChronoUnit.DAYS.between(previous, date) > CycleHistory.MAX_BREAK_IN_BLEEDING + 1) {
            periods++
        }
        previous = date
    }
    return periods
}

private fun dayWord(count: Int): String = if (count == 1) "day" else "days"

private fun periodWord(count: Int): String = if (count == 1) "period" else "periods"
