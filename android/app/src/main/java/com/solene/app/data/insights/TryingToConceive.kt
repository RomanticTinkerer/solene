package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.MucusQuality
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

/** Why today counts as a fertile day. */
enum class FertileSign { OVULATION_TEST, MUCUS, WINDOW }

/**
 * Whether today really is a fertile day, and why. Null when it isn't, or when nobody knows.
 *
 * The rules call a day fertile whenever they can't rule it out ([signsSay] is FERTILE), so that alone
 * isn't enough. INFERTILE does settle it. Otherwise today has to be in the window before the
 * predicted [ovulation], or [log] has a positive ovulation test or creamy or egg white mucus.
 */
fun fertileToday(today: LocalDate, ovulation: LocalDate?, signsSay: FertilityLevel, log: CycleDay?): FertileSign? = when {
    signsSay == FertilityLevel.INFERTILE -> null
    log?.ovulationTest == TestResult.POSITIVE -> FertileSign.OVULATION_TEST
    log?.mucus == MucusQuality.CREAMY || log?.mucus == MucusQuality.EGG_WHITE -> FertileSign.MUCUS
    ovulation != null && today in ovulation.minusDays(FERTILE_DAYS_BEFORE_OVULATION)..ovulation -> FertileSign.WINDOW
    else -> null
}

/** [fertileToday] with what [repository] knows. */
fun fertileToday(repository: CycleRepository, today: LocalDate): FertileSign? = fertileToday(
    today = today,
    ovulation = predictedOvulation(repository, today),
    signsSay = repository.getFertilityStatus().status,
    log = repository.getTodayCycleDay(),
)

/** Text lines for the Home "Trying to conceive" card. [fertile] is today's [fertileToday]. */
fun tryingToConceiveLines(
    ovulation: LocalDate?,
    nextPeriod: LocalDate?,
    isLate: Boolean,
    onHormonalBirthControl: Boolean,
    positiveTest: Boolean,
    fertile: FertileSign? = null,
    signsOff: Boolean = false,
): List<ResText> = buildList {
    when {
        onHormonalBirthControl -> add(text(R.string.insight_ttc_hormonal))
        signsOff -> add(text(R.string.insight_ttc_signs))
        else -> {
            if (ovulation == null) {
                add(text(R.string.insight_ttc_log_period))
            } else {
                val windowStart = ovulation.minusDays(FERTILE_DAYS_BEFORE_OVULATION)
                add(text(R.string.insight_ttc_window, windowStart.short(), ovulation.short()))
                val mostFertileStart = ovulation.minusDays(MOST_FERTILE_DAYS_BEFORE_OVULATION)
                add(text(R.string.insight_ttc_most, mostFertileStart.short(), ovulation.short(), ovulation.short()))
            }
            when (fertile) {
                FertileSign.OVULATION_TEST -> add(text(R.string.insight_ttc_today_test))
                FertileSign.MUCUS -> add(text(R.string.insight_ttc_today_mucus))
                FertileSign.WINDOW -> add(text(R.string.insight_ttc_today))
                null -> Unit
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
    val positiveTest = cycleStart != null && repository.getLoggedDays().any {
        !it.date.isBefore(cycleStart) && it.pregnancyTest == TestResult.POSITIVE
    }
    return tryingToConceiveLines(
        ovulation = predictedOvulation(repository, today),
        nextPeriod = status.predictedNextPeriod,
        isLate = (status.daysUntilNextPeriod ?: 0) <= -1,
        onHormonalBirthControl = onHormonalBirthControl,
        positiveTest = positiveTest,
        fertile = fertileToday(repository, today),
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
