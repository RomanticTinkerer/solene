package com.solene.app.data.insights

import com.solene.app.domain.model.FertilityLevel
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
): List<String> = buildList {
    when {
        onHormonalBirthControl -> add("Turn off hormonal birth control in Settings to see fertile days.")
        signsOff -> add("Turn on fertility signs in Settings to see fertile days.")
        windowStart == null || windowEnd == null || ovulation == null ->
            add("Log your last period to see your fertile days.")
        else -> {
            add("Fertile window: ${windowStart.short()} to ${windowEnd.short()} (estimated)")
            val mostFertileStart = ovulation.minusDays(MOST_FERTILE_DAYS_BEFORE_OVULATION)
            add("Most fertile: ${mostFertileStart.short()} to ${ovulation.short()} (estimated ovulation ${ovulation.short()})")
            val inWindow = !today.isBefore(windowStart) && !today.isAfter(windowEnd)
            if (signsSay == FertilityLevel.FERTILE || (inWindow && signsSay != FertilityLevel.INFERTILE)) {
                add("Today is a fertile day.")
            }
        }
    }
    val testDate = nextPeriod ?: ovulation?.plusDays(TEST_DAYS_AFTER_OVULATION)
    when {
        positiveTest -> add("You logged a positive test. You can start pregnancy mode in Settings.")
        isLate -> add("Your period is late. You could take a pregnancy test.")
        testDate != null -> add("Earliest reliable pregnancy test: ${testDate.short()}")
    }
}

/** Reads [repository] and builds the card lines for [today]. */
fun tryingToConceiveLines(
    repository: CycleRepository,
    today: LocalDate,
    onHormonalBirthControl: Boolean,
    signsOff: Boolean,
): List<String> {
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
