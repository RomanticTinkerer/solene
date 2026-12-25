package com.solene.app.domain.model

import java.time.LocalDate

/**
 * Fertility status for a given day, derived from symptothermal analysis.
 *
 * Mirrors the original drip. fertility status system with phase tracking
 * and predicted menstruation dates.
 */
data class FertilityStatus(
    val phase: Int,
    val status: FertilityLevel,
    val statusText: com.solene.app.text.ResText,
    val predictedNextPeriod: LocalDate? = null,
    /** Negative once the predicted start has passed without a new period logged. */
    val daysUntilNextPeriod: Int? = null,
    val usedOnDeviceModel: Boolean = false,
    /** True when a measured late ovulation moved [predictedNextPeriod]. */
    val movedByOvulation: Boolean = false,
    /** False when the user turned fertility signs off and only tracks periods. */
    val fertilityTracked: Boolean = true,
    /** True when fertility estimates are off because the user is on hormonal birth control. */
    val pausedForBirthControl: Boolean = false,
    /** True once the running cycle is too long to predict anything from; [statusText] says so. */
    val longGap: Boolean = false,
)

/** Only the symptothermal rules decide INFERTILE; predictions never do. */
enum class FertilityLevel {
    INFERTILE,
    FERTILE,
    UNKNOWN,
}
