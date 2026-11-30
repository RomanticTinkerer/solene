package com.solene.app.data.prediction

import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** One past cycle, predicted on its first day from the cycles before it. */
data class PredictionCheck(
    val start: LocalDate,
    val predictedNextPeriod: LocalDate,
    val actualNextStart: LocalDate,
    val lengthSource: PredictionSource,
) {
    val missDays: Int get() = abs(ChronoUnit.DAYS.between(actualNextStart, predictedNextPeriod).toInt())
}

/** How close the engine would have been on the user's own recent cycles. */
data class PredictionBacktest(
    /** At most [RECENT_CHECKS], newest last. */
    val checks: List<PredictionCheck>,
) {
    val withinTwoDays: Int get() = checks.count { it.missDays <= 2 }
    val meanAbsoluteError: Double get() = checks.map { it.missDays }.average()

    companion object {
        const val RECENT_CHECKS = 7
        /** Stats shows the card from this many checks, so three completed cycles are enough. */
        const val MIN_CHECKS_TO_SHOW = 2

        /**
         * Replays the engine on each logged cycle as it stood on that cycle's day 1:
         * logged days are cut at the start, history is the cycles before it.
         * Cycles entered at setup feed history but are never scored.
         */
        fun run(
            cycles: List<CompletedCycle>,
            profile: UserProfile,
            loggedDays: List<CycleDay>,
            engine: CyclePredictionEngine,
        ): PredictionBacktest {
            val targets = cycles.indices.filter { it >= 1 && !cycles[it].enteredAtSetup }.takeLast(RECENT_CHECKS)
            val checks = targets.mapNotNull { i ->
                val cycle = cycles[i]
                val earlier = cycles.take(i)
                val prediction = engine.predict(
                    profile = profile,
                    loggedDays = loggedDays.filter { !it.date.isAfter(cycle.start) },
                    cycleStart = cycle.start,
                    today = cycle.start,
                    history = earlier.map { it.length },
                    periodStarts = earlier.map { it.start } + cycle.start,
                ) ?: return@mapNotNull null
                PredictionCheck(
                    start = cycle.start,
                    predictedNextPeriod = prediction.predictedNextPeriod,
                    actualNextStart = cycle.start.plusDays(cycle.length.toLong()),
                    lengthSource = prediction.lengthSource,
                )
            }
            return PredictionBacktest(checks)
        }
    }
}
