package com.solene.app.data.insights

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Short notices about cycle changes worth knowing about, oldest cycle first in [cycleLengths].
 *
 * Thresholds follow common guidance from ACOG and the NHS: adult cycles usually last
 * 21 to 35 days, a cycle-to-cycle swing of more than 7 to 9 days counts as irregular,
 * a period usually lasts up to 7 days, and no period for 90 days (about 3 missed
 * cycles) is a reason to check in with a doctor.
 */
fun cycleChangeNotices(
    cycleLengths: List<Int>,
    lastPeriodLength: Int?,
    daysSinceLastStart: Int?,
): List<String> = buildList {
    val last = cycleLengths.lastOrNull()
    val previous = cycleLengths.dropLast(1)
    if (last != null && (last < 21 || last > 35)) {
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
    if (recent.size >= 4 && recent.max() - recent.min() > 9) {
        add("Your cycle length has varied by ${recent.max() - recent.min()} days over your last ${recent.size} cycles.")
    }
    if (lastPeriodLength != null && lastPeriodLength > 7) {
        add("Your last period lasted $lastPeriodLength days. Periods usually last up to 7.")
    }
    if (daysSinceLastStart != null && daysSinceLastStart >= 90) {
        add("It has been $daysSinceLastStart days since your last period started.")
    }
}

private fun median(values: List<Int>): Int {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
}
