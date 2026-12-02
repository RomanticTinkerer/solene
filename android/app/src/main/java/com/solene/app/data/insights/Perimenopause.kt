package com.solene.app.data.insights

import com.solene.app.data.prediction.CycleHistory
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

    fun lines(): List<String> = buildList {
        daysSinceLastPeriod?.let { add("It has been $it ${if (it == 1) "day" else "days"} since your last period started.") }
        if (shortestCycle != null && longestCycle != null) {
            add(
                "Your last $cyclesCounted cycles were $shortestCycle to $longestCycle days long." +
                    if (skippedCycles > 0) " $skippedCycles of them went over 60 days." else "",
            )
        }
        symptoms.take(3).forEach { add("${it.label}: ${it.count} ${if (it.count == 1) "day" else "days"} in the last 30, ${it.trend}.") }
        if (reachedTwelveMonths) {
            add("You have gone 12 months in a row without a period. That is the usual sign of menopause. Talk to your doctor to confirm.")
        } else {
            add("You can still get pregnant until you have gone 12 months without a period.")
        }
    }
}

data class SymptomTrend(val label: String, val count: Int, val previousCount: Int) {
    val trend: String
        get() = when {
            abs(count - previousCount) <= maxOf(1, previousCount / 5) -> "about the same as the 30 days before"
            count > previousCount -> "more than the 30 days before"
            else -> "fewer than the 30 days before"
        }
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
