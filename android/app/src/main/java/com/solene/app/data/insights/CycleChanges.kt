package com.solene.app.data.insights

import com.solene.app.domain.model.TrackingGoal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Short notices about cycle changes worth knowing about, oldest cycle first in [cycleLengths].
 *
 * Thresholds follow common guidance from ACOG and the NHS: adult cycles usually last
 * 21 to 35 days, a cycle-to-cycle swing of more than 7 to 9 days counts as irregular,
 * a period usually lasts up to 7 days, and no period for 90 days (about 3 missed
 * cycles) is a reason to check in with a doctor.
 *
 * In perimenopause mode irregular and missed cycles are expected, so the range,
 * swing, spread and 90 day notices are skipped and only the long period notice
 * stays. Any bleeding after a year without one gets a notice, because
 * the NHS and ACOG say bleeding after menopause should always be checked.
 * [bleedingDates] is only read in that mode.
 */
fun cycleChangeNotices(
    cycleLengths: List<Int>,
    lastPeriodLength: Int?,
    daysSinceLastStart: Int?,
    goal: TrackingGoal = TrackingGoal.CYCLE,
    bleedingDates: List<LocalDate> = emptyList(),
): List<String> = buildList {
    val perimenopause = goal == TrackingGoal.PERIMENOPAUSE
    val last = cycleLengths.lastOrNull()
    val previous = cycleLengths.dropLast(1)
    if (perimenopause) {
        // Irregular and missed cycles are expected here, so the range, swing and spread notices are skipped.
    } else if (last != null && (last < 21 || last > 35)) {
        val side = if (last < 21) "shorter" else "longer"
        add("Your last cycle was $last days, $side than the usual 21 to 35.")
    } else if (last != null && previous.size >= 4) {
        val usual = median(previous)
        val diff = last - usual
        if (abs(diff) >= 8) {
            val side = if (diff > 0) "longer" else "shorter"
            add("Your last cycle was ${abs(diff)} days $side than your usual $usual.")
        }
    }
    val recent = cycleLengths.takeLast(6)
    if (!perimenopause && recent.size >= 4 && recent.max() - recent.min() > 9) {
        add("Your cycle length has varied by ${recent.max() - recent.min()} days over your last ${recent.size} cycles.")
    }
    if (lastPeriodLength != null && lastPeriodLength > 7) {
        add("Your last period lasted $lastPeriodLength days. Periods usually last up to 7.")
    }
    if (!perimenopause && daysSinceLastStart != null && daysSinceLastStart >= 90) {
        add("It has been $daysSinceLastStart days since your last period started.")
    }
    if (perimenopause && bleedingAfterAYear(bleedingDates)) {
        add("You logged bleeding after a year without periods. Please see a doctor about this.")
    }
}

/**
 * True when bleeding came after more than 365 days without any, and that bleed was
 * within a year of the latest one. So a long gap years ago (like a pregnancy) is not flagged.
 */
private fun bleedingAfterAYear(dates: List<LocalDate>): Boolean {
    val sorted = dates.distinct().sorted()
    val latest = sorted.lastOrNull() ?: return false
    return sorted.zipWithNext().any { (before, after) ->
        ChronoUnit.DAYS.between(before, after) > 365 && ChronoUnit.DAYS.between(after, latest) <= 365
    }
}

private fun median(values: List<Int>): Int {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
}
