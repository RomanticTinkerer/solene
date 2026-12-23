package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.text.ResText
import com.solene.app.text.text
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
 * [bleedingDates] and [pregnancies] are only read in that mode.
 *
 * Hormonal birth control can change or stop bleeding, so there too only the
 * long period notice stays.
 */
fun cycleChangeNotices(
    cycleLengths: List<Int>,
    lastPeriodLength: Int?,
    daysSinceLastStart: Int?,
    goal: TrackingGoal = TrackingGoal.CYCLE,
    bleedingDates: List<LocalDate> = emptyList(),
    pregnancies: List<PregnancyRecord> = emptyList(),
    onHormonalBirthControl: Boolean = false,
): List<ResText> = buildList {
    val perimenopause = goal == TrackingGoal.PERIMENOPAUSE
    val changesExpected = perimenopause || onHormonalBirthControl
    val last = cycleLengths.lastOrNull()
    val previous = cycleLengths.dropLast(1)
    if (changesExpected) {
        // Irregular and missed cycles are expected here, so the range, swing and spread notices are skipped.
    } else if (last != null && (last < 21 || last > 35)) {
        val id = if (last < 21) R.string.insight_cycle_shorter else R.string.insight_cycle_longer
        add(text(id, last))
    } else if (last != null && previous.size >= 4) {
        val usual = median(previous)
        val diff = last - usual
        if (abs(diff) >= 8) {
            val id = if (diff > 0) R.string.insight_cycle_longer_than_usual else R.string.insight_cycle_shorter_than_usual
            add(text(id, abs(diff), usual))
        }
    }
    val recent = cycleLengths.takeLast(6)
    if (!changesExpected && recent.size >= 4 && recent.max() - recent.min() > 9) {
        add(text(R.string.insight_cycle_varied, recent.max() - recent.min(), recent.size))
    }
    if (lastPeriodLength != null && lastPeriodLength > 7) {
        add(text(R.string.insight_period_long, lastPeriodLength))
    }
    if (!changesExpected && daysSinceLastStart != null && daysSinceLastStart >= 90) {
        add(text(R.string.insight_days_since_start, daysSinceLastStart))
    }
    if (perimenopause && !onHormonalBirthControl && bleedingAfterAYear(bleedingDates, pregnancies)) {
        add(text(R.string.insight_bleeding_after_year))
    }
}

/**
 * True when bleeding came after more than 365 days without any, and that bleed was
 * within a year of the latest one. So a long gap years ago is not flagged, and neither is one
 * with a pregnancy in it.
 */
private fun bleedingAfterAYear(dates: List<LocalDate>, pregnancies: List<PregnancyRecord>): Boolean {
    val sorted = dates.distinct().sorted()
    val latest = sorted.lastOrNull() ?: return false
    return sorted.zipWithNext().any { (before, after) ->
        ChronoUnit.DAYS.between(before, after) > 365 && ChronoUnit.DAYS.between(after, latest) <= 365 &&
            pregnancies.none { record ->
                val began = PregnancyDates.parseDate(record.lastPeriodDate) ?: return@none false
                val ended = PregnancyDates.parseDate(record.endedDate) ?: after
                !began.isAfter(after) && !ended.isBefore(before)
            }
    }
}

private fun median(values: List<Int>): Int {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
}
