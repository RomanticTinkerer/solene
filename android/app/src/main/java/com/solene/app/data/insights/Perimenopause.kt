package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.text.ResText
import com.solene.app.text.plural
import com.solene.app.text.text
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TrackingGoal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What the Home "Perimenopause" card shows. Built from logs only, never a diagnosis. */
data class PerimenopauseSummary(
    val daysSinceLastPeriod: Int?,
    val monthsSinceLastPeriod: Int?,
    /** Shortest and longest of the last 6 finished cycles; null with fewer than 3. */
    val shortestCycle: Int?,
    val longestCycle: Int?,
    val cyclesCounted: Int,
    /** Cycles over 60 days among the last 6, likely a skipped period. */
    val skippedCycles: Int,
    /** Symptoms and moods logged in the last 30 days, most logged first. */
    val symptoms: List<SymptomTrend>,
) {
    /** 12 months in a row without a period is the usual definition of menopause. */
    val reachedTwelveMonths: Boolean get() = (monthsSinceLastPeriod ?: 0) >= 12

    fun lines(): List<ResText> = buildList {
        daysSinceLastPeriod?.let { add(plural(R.plurals.insight_days_since, it, it)) }
        if (shortestCycle != null && longestCycle != null) {
            add(
                if (skippedCycles > 0) {
                    text(R.string.insight_cycles_span_skipped, cyclesCounted, shortestCycle, longestCycle, skippedCycles)
                } else {
                    text(R.string.insight_cycles_span, cyclesCounted, shortestCycle, longestCycle)
                },
            )
        }
        symptoms.take(3).forEach {
            val label = if (it.label == "Moods logged") text(R.string.insight_moods_logged) else it.label
            add(text(R.string.insight_symptom_line, label, plural(R.plurals.insight_days, it.count, it.count), it.trendText()))
        }
        if (reachedTwelveMonths) {
            add(text(R.string.insight_twelve_months))
        } else {
            add(text(R.string.insight_can_still_conceive))
        }
    }
}

data class SymptomTrend(val label: String, val count: Int, val previousCount: Int) {
    fun trendText(): ResText = text(
        when {
            abs(count - previousCount) <= maxOf(1, previousCount / 5) -> R.string.insight_trend_same
            count > previousCount -> R.string.insight_trend_more
            else -> R.string.insight_trend_fewer
        },
    )
}

private val TRACKED = listOf(
    Symptom.HOT_FLASHES,
    Symptom.NIGHT_SWEATS,
    Symptom.INSOMNIA,
    Symptom.VAGINAL_DRYNESS,
    Symptom.BRAIN_FOG,
    Symptom.JOINT_PAIN,
    Symptom.HEART_PALPITATIONS,
)

/** Null unless the goal is perimenopause, so Home can pass it straight through. */
fun perimenopauseSummary(
    goal: TrackingGoal,
    days: List<CycleDay>,
    setupStart: LocalDate?,
    today: LocalDate,
): PerimenopauseSummary? =
    if (goal == TrackingGoal.PERIMENOPAUSE) {
        perimenopauseSummary(days, CycleHistory.periodStarts(days, setupStart, today), today)
    } else {
        null
    }

fun perimenopauseSummary(days: List<CycleDay>, periodStarts: List<LocalDate>, today: LocalDate): PerimenopauseSummary {
    val lastStart = periodStarts.filter { !it.isAfter(today) }.maxOrNull()
    val lengths = periodStarts.sorted().zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.takeLast(6)
    val enough = lengths.size >= 3

    val recentFrom = today.minusDays(29)
    val previousFrom = today.minusDays(59)
    val recent = days.filter { !it.date.isBefore(recentFrom) && !it.date.isAfter(today) }
    val previous = days.filter { !it.date.isBefore(previousFrom) && it.date.isBefore(recentFrom) }
    fun trend(label: String, has: (CycleDay) -> Boolean) =
        SymptomTrend(label, recent.count(has), previous.count(has))
    val symptoms = (TRACKED.map { s -> trend(s.displayLabel()) { s in it.symptoms } } + trend("Moods logged") { it.moods.isNotEmpty() })
        .filter { it.count > 0 }
        .sortedByDescending { it.count }

    return PerimenopauseSummary(
        daysSinceLastPeriod = lastStart?.let { ChronoUnit.DAYS.between(it, today).toInt() },
        monthsSinceLastPeriod = lastStart?.let { ChronoUnit.MONTHS.between(it, today).toInt() },
        shortestCycle = lengths.minOrNull()?.takeIf { enough },
        longestCycle = lengths.maxOrNull()?.takeIf { enough },
        cyclesCounted = lengths.size,
        skippedCycles = lengths.count { it > 60 },
        symptoms = symptoms,
    )
}
