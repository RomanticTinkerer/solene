package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.text.ResText
import com.solene.app.text.text
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

private const val MIN_CYCLES = 3
private const val MAX_PATTERNS = 5
private const val FALLBACK_PERIOD_DAYS = 5

data class SymptomPattern(
    val label: String,
    val cycleCount: Int,
    val totalCycles: Int,
    val text: ResText,
)

private data class Occurrence(
    val cycleIndex: Int,
    val cycleDay: Int,
    val daysBeforeNext: Int,
    val inPeriod: Boolean,
    val periodEndDay: Int,
)

@JvmName("findSymptomPatternsFromPeriodStarts")
fun findSymptomPatterns(
    loggedDays: List<CycleDay>,
    periodStarts: List<LocalDate>,
): List<SymptomPattern> = findSymptomPatterns(
    loggedDays = loggedDays,
    cycles = CycleHistory.completedCycles(periodStarts.distinct().sorted(), emptyList(), null),
)

fun findSymptomPatterns(
    loggedDays: List<CycleDay>,
    cycles: List<CompletedCycle>,
): List<SymptomPattern> {
    val completeCycles = cycles.filter { it.length > 0 }
    if (completeCycles.size < MIN_CYCLES || loggedDays.isEmpty()) return emptyList()

    val cyclesWithLogs = completeCycles.mapNotNull { cycle ->
        val nextStart = cycle.start.plusDays(cycle.length.toLong())
        val daysInCycle = loggedDays.filter { !it.date.isBefore(cycle.start) && it.date.isBefore(nextStart) }
        val symptomDays = daysInCycle.filter {
            it.moods.isNotEmpty() || it.pain.isNotEmpty() || it.symptoms.isNotEmpty()
        }
        if (symptomDays.isEmpty()) null else Triple(cycle, nextStart, symptomDays)
    }

    val totalCycles = cyclesWithLogs.size
    if (totalCycles < MIN_CYCLES) return emptyList()

    val occurrencesByItem = linkedMapOf<Enum<*>, MutableList<Occurrence>>()

    cyclesWithLogs.forEachIndexed { cycleIndex, (cycle, nextStart, symptomDays) ->
        val periodEndDay = CycleHistory.mensesRun(loggedDays, cycle.start)
            .lastOrNull()
            ?.let { ChronoUnit.DAYS.between(cycle.start, it.date).toInt() + 1 }
            ?: 0

        for (day in symptomDays) {
            val cycleDay = ChronoUnit.DAYS.between(cycle.start, day.date).toInt() + 1
            val daysBeforeNext = ChronoUnit.DAYS.between(day.date, nextStart).toInt()
            val inPeriod = cycleDay <= periodEndDay ||
                (periodEndDay == 0 && day.bleeding != null && !day.bleedingExcluded && cycleDay <= FALLBACK_PERIOD_DAYS)
            val occurrence = Occurrence(cycleIndex, cycleDay, daysBeforeNext, inPeriod, periodEndDay)

            for (item in loggedItems(day)) {
                occurrencesByItem.getOrPut(item) { mutableListOf() }.add(occurrence)
            }
        }
    }

    // Report items logged in at least 3 cycles and at least half of complete cycles with symptom, mood, or pain logs.
    return occurrencesByItem.mapNotNull { (item, occurrences) ->
        val cycleCount = occurrences.mapTo(hashSetOf()) { it.cycleIndex }.size
        if (cycleCount < MIN_CYCLES || cycleCount * 2 < totalCycles) return@mapNotNull null

        val cycleDays = occurrences.map { it.cycleDay }.sorted()
        val duringPeriodCount = occurrences.count { it.inPeriod }
        val maxPeriodEnd = occurrences.maxOf { maxOf(it.periodEndDay, FALLBACK_PERIOD_DAYS) }
        val duringPeriod = duringPeriodCount * 2 >= occurrences.size &&
            percentileRounded(cycleDays, 0.75) <= maxPeriodEnd

        val offsets = if (duringPeriod) cycleDays else occurrences.map { it.daysBeforeNext }.sorted()
        val low = percentileRounded(offsets, 0.25)
        val high = percentileRounded(offsets, 0.75)

        val timing = if (duringPeriod) {
            if (low == high) text(R.string.insight_during_day, low) else text(R.string.insight_during_span, low, high)
        } else {
            when {
                low == high && low == 1 -> text(R.string.insight_one_day_before)
                low == high -> text(R.string.insight_days_before, low)
                else -> text(R.string.insight_day_span_before, low, high)
            }
        }

        val label = item.displayLabel()
        SymptomPattern(
            label = label,
            cycleCount = cycleCount,
            totalCycles = totalCycles,
            text = text(R.string.insight_pattern, label, timing, cycleCount, totalCycles),
        )
    }
        .sortedWith(compareByDescending<SymptomPattern> { it.cycleCount }.thenBy { it.label })
        .take(MAX_PATTERNS)
}

private fun loggedItems(day: CycleDay): List<Enum<*>> = buildList {
    addAll(day.moods.distinct())
    addAll(day.pain.distinct())
    addAll(day.symptoms.distinct())
}

private fun percentileRounded(sorted: List<Int>, p: Double): Int {
    if (sorted.size == 1) return sorted[0]
    val pos = p * (sorted.size - 1)
    val lo = pos.toInt()
    val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
    val frac = pos - lo
    return (sorted[lo] + frac * (sorted[hi] - sorted[lo])).roundToInt()
}

internal fun Enum<*>.displayLabel(): String = when (this) {
    Mood.UNMOTIVATED -> "Low motivation"
    else -> name.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }
}
