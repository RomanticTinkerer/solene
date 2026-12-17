package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.text.ResText
import com.solene.app.text.text
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.repository.CycleRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val ttcDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

/** Days before ovulation an egg can still be reached: sperm live up to 5 days. */
internal const val FERTILE_DAYS_BEFORE_OVULATION = 5L

/** The 2 days before ovulation and the day itself give the best chance. */
private const val MOST_FERTILE_DAYS_BEFORE_OVULATION = 2L

/** A pregnancy test before the period is due often misses a pregnancy; ovulation + 14 is the usual stand-in. */
private const val TEST_DAYS_AFTER_OVULATION = 14L

/**
 * Text lines for the Home "Trying to conceive" card.
 *
 * [signsSay] is today's level from the fertility rules: INFERTILE overrides the
 * predicted window (ovulation already confirmed), FERTILE marks today as fertile.
 */
fun tryingToConceiveLines(
    today: LocalDate,
    windowStart: LocalDate?,
    windowEnd: LocalDate?,
    ovulation: LocalDate?,
    nextPeriod: LocalDate?,
    isLate: Boolean,
    onHormonalBirthControl: Boolean,
    positiveTest: Boolean,
    signsSay: FertilityLevel = FertilityLevel.UNKNOWN,
    signsOff: Boolean = false,
): List<ResText> = buildList {
    when {
        onHormonalBirthControl -> add(text(R.string.insight_ttc_hormonal))
        signsOff -> add(text(R.string.insight_ttc_signs))
        windowStart == null || windowEnd == null || ovulation == null ->
            add(text(R.string.insight_ttc_log_period))
        else -> {
            add(text(R.string.insight_ttc_window, windowStart.short(), windowEnd.short()))
            val mostFertileStart = ovulation.minusDays(MOST_FERTILE_DAYS_BEFORE_OVULATION)
            add(text(R.string.insight_ttc_most, mostFertileStart.short(), ovulation.short(), ovulation.short()))
            val inWindow = !today.isBefore(windowStart) && !today.isAfter(windowEnd)
            if (signsSay == FertilityLevel.FERTILE || (inWindow && signsSay != FertilityLevel.INFERTILE)) {
                add(text(R.string.insight_ttc_today))
            }
        }
    }
    val testDate = nextPeriod ?: ovulation?.plusDays(TEST_DAYS_AFTER_OVULATION)
    when {
        positiveTest -> add(text(R.string.insight_ttc_positive))
        isLate -> add(text(R.string.insight_ttc_late))
        testDate != null -> add(text(R.string.insight_ttc_test, testDate.short()))
    }
}

/** Reads [repository] and builds the card lines for [today]. */
fun tryingToConceiveLines(
    repository: CycleRepository,
    today: LocalDate,
    onHormonalBirthControl: Boolean,
    signsOff: Boolean,
): List<ResText> {
    val status = repository.getFertilityStatus()
    val cycleStart = repository.getCurrentCycleDayNumber()?.let { today.minusDays(it - 1L) }
    val ovulation = predictedOvulation(repository, today)
    val positiveTest = cycleStart != null && repository.getLoggedDays().any {
        !it.date.isBefore(cycleStart) && it.pregnancyTest == TestResult.POSITIVE
    }
    return tryingToConceiveLines(
        today = today,
        windowStart = ovulation?.minusDays(FERTILE_DAYS_BEFORE_OVULATION),
        windowEnd = ovulation,
        ovulation = ovulation,
        nextPeriod = status.predictedNextPeriod,
        isLate = (status.daysUntilNextPeriod ?: 0) <= -1,
        onHormonalBirthControl = onHormonalBirthControl,
        positiveTest = positiveTest,
        signsSay = status.status,
        signsOff = signsOff,
    )
}

/**
 * The day the prediction expects ovulation in the current cycle, or null without a prediction
 * or while fertility estimates are hidden (signs off or hormonal birth control).
 */
fun predictedOvulation(repository: CycleRepository, today: LocalDate): LocalDate? {
    if (!repository.getFertilityStatus().fertilityTracked) return null
    val cycleStart = repository.getCurrentCycleDayNumber()?.let { today.minusDays(it - 1L) } ?: return null
    return repository.getPredictionInternals()?.prediction?.predictedOvulationDay?.let { cycleStart.plusDays(it - 1L) }
}

private fun LocalDate.short(): String = format(ttcDateFormatter)
