package com.solene.app.data.prediction

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Derives periods and completed cycles from logged days, the way drip does:
 * bleeding days separated by at most one dry day form one period, and a
 * period made only of spotting does not start a cycle. Bleeding marked
 * [CycleDay.bleedingExcluded] is ignored here.
 */
object CycleHistory {
    const val MAX_BREAK_IN_BLEEDING = 1
    const val MIN_CYCLE_LENGTH = 18

    /**
     * First day of every period, oldest first, ignoring future days.
     * [setupStart] (the last period entered during onboarding) is kept only
     * when it comes before every logged period, so logged data wins.
     */
    fun periodStarts(days: List<CycleDay>, setupStart: LocalDate?, today: LocalDate): List<LocalDate> {
        val starts = loggedPeriodStarts(days, today)
        val first = starts.firstOrNull()
        val keepSetupStart = setupStart != null && !setupStart.isAfter(today) &&
            (first == null || setupStart.isBefore(first.minusDays(MAX_BREAK_IN_BLEEDING + 1L)))
        return if (keepSetupStart) listOf(setupStart!!) + starts else starts
    }

    /**
     * Cycles between consecutive period starts, preceded by the lengths entered
     * at setup (oldest first, ending at [setupStart]). Entered cycles that end
     * after the first logged period overlap logged data and are dropped; a
     * logged start moved a day or two from [setupStart] is not an overlap.
     * Any interval overlapping a [PregnancyRecord] is skipped so pregnancies
     * never enter cycle averages or predictions.
     */
    fun completedCycles(
        starts: List<LocalDate>,
        setupLengths: List<Int>,
        setupStart: LocalDate?,
        pregnancies: List<PregnancyRecord> = emptyList(),
    ): List<CompletedCycle> {
        val logged = starts.zipWithNext { from, to ->
            CompletedCycle(from, ChronoUnit.DAYS.between(from, to).toInt())
        }
        val combined = if (setupStart == null) {
            logged
        } else {
            val latestAllowedEnd = starts.firstOrNull()?.plusDays(MAX_BREAK_IN_BLEEDING + 1L)
            val entered = mutableListOf<CompletedCycle>()
            var end: LocalDate = setupStart
            for (length in setupLengths.asReversed()) {
                val start = end.minusDays(length.toLong())
                if (latestAllowedEnd == null || !end.isAfter(latestAllowedEnd)) {
                    entered += CompletedCycle(start, length, enteredAtSetup = true)
                }
                end = start
            }
            entered.asReversed() + logged
        }
        if (pregnancies.isEmpty()) return combined
        return combined.filterNot { overlapsAnyPregnancy(it, pregnancies) }
    }

    private fun overlapsAnyPregnancy(cycle: CompletedCycle, pregnancies: List<PregnancyRecord>): Boolean {
        val cycleEndExclusive = cycle.start.plusDays(cycle.length.toLong())
        return pregnancies.any { record ->
            val pregStart = runCatching { LocalDate.parse(record.lastPeriodDate) }.getOrNull() ?: return@any false
            val pregEnd = record.endedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val endsAfterPregStart = cycleEndExclusive.isAfter(pregStart)
            val startsBeforePregEnd = pregEnd == null ||
                cycle.start.isBefore(pregEnd) ||
                (pregStart == pregEnd && !cycle.start.isAfter(pregEnd))
            endsAfterPregStart && startsBeforePregEnd
        }
    }

    /**
     * The run of bleeding days that opens the cycle at [cycleStart],
     * allowing one dry day inside the period like drip does.
     */
    fun mensesRun(loggedDays: List<CycleDay>, cycleStart: LocalDate): List<CycleDay> {
        val bleeding = loggedDays
            .filter { it.bleeding != null && !it.bleedingExcluded && !it.date.isBefore(cycleStart) }
            .sortedBy { it.date }
        if (bleeding.firstOrNull()?.date != cycleStart) return emptyList()

        val run = mutableListOf<CycleDay>()
        for (day in bleeding) {
            val previous = run.lastOrNull()
            if (previous != null && daysBetween(previous.date, day.date) > MAX_BREAK_IN_BLEEDING + 1) break
            run += day
        }
        return run
    }

    /**
     * Length in days of each logged period, keyed by its start. A period that
     * could still continue (bleeding within the allowed break of [today]) is left out.
     */
    fun periodLengths(days: List<CycleDay>, starts: List<LocalDate>, today: LocalDate): Map<LocalDate, Int> =
        starts.mapNotNull { start ->
            val run = mensesRun(days, start)
            val last = run.lastOrNull() ?: return@mapNotNull null
            if (daysBetween(last.date, today) <= MAX_BREAK_IN_BLEEDING + 1) return@mapNotNull null
            start to daysBetween(start, last.date) + 1
        }.toMap()

    private fun loggedPeriodStarts(days: List<CycleDay>, today: LocalDate): List<LocalDate> {
        val bleeding = days
            .filter { it.bleeding != null && !it.bleedingExcluded && !it.date.isAfter(today) }
            .sortedBy { it.date }

        val starts = mutableListOf<LocalDate>()
        var runStart: LocalDate? = null
        var runHasFlow = false
        var previous: LocalDate? = null

        fun commitRun() {
            val start = runStart ?: return
            val prevStart = starts.lastOrNull()
            if (runHasFlow && (prevStart == null || daysBetween(prevStart, start) >= MIN_CYCLE_LENGTH)) {
                starts += start
            }
        }

        for (day in bleeding) {
            if (previous == null || daysBetween(previous, day.date) > MAX_BREAK_IN_BLEEDING + 1) {
                commitRun()
                runStart = day.date
                runHasFlow = false
            }
            if (day.bleeding != BleedingIntensity.SPOTTING) runHasFlow = true
            previous = day.date
        }
        commitRun()
        return starts
    }

    private fun daysBetween(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt()
}
