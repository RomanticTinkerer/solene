package com.solene.app.ui.home

import com.solene.app.R
import com.solene.app.data.insights.FertileSign
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.text.ResText
import com.solene.app.text.text
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Which day of the period today is, or null when none is running. Yesterday's bleeding still counts
 * while nothing is logged for today, so the period doesn't seem over every morning.
 */
internal fun runningPeriodDay(days: List<CycleDay>, cycleStart: LocalDate?, today: LocalDate): Int? {
    if (cycleStart == null) return null
    val lastBleed = CycleHistory.mensesRun(days.filter { !it.date.isAfter(today) }, cycleStart).lastOrNull()?.date
    val running = lastBleed == today || (lastBleed == today.minusDays(1) && days.none { it.date == today && it.hasData() })
    return if (running) ChronoUnit.DAYS.between(cycleStart, today).toInt() + 1 else null
}

/**
 * Days "My period started" can pick from, or null when the button makes no sense: one is running, or the
 * last one started less than [CycleHistory.MIN_CYCLE_LENGTH] days ago and a new one wouldn't count.
 */
internal fun periodStartDays(lastStart: LocalDate?, periodDay: Int?, today: LocalDate): ClosedRange<LocalDate>? {
    if (periodDay != null) return null
    val earliest = lastStart?.plusDays(CycleHistory.MIN_CYCLE_LENGTH.toLong()) ?: today.minusYears(1)
    return if (earliest.isAfter(today)) null else earliest..today
}

/** The one line under the circle, the most useful one. Null when there is nothing to say for sure. */
internal fun todayLine(periodDay: Int?, fertility: FertilityStatus?, fertileSign: FertileSign?): ResText? = when {
    periodDay != null -> text(R.string.home_period_day, periodDay)
    fertility?.fertilityTracked != true -> null
    fertileSign != null -> text(R.string.home_fertile_days)
    fertility.status == FertilityLevel.FERTILE -> text(R.string.home_possibly_fertile)
    fertility.status == FertilityLevel.INFERTILE -> text(R.string.home_not_fertile)
    else -> null
}
