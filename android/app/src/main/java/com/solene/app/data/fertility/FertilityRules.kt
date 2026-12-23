package com.solene.app.data.fertility

import com.solene.app.R
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.text.text
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.TestResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The sign read next to temperature. Settings store [label]. */
enum class FertilitySigns(val label: String, val secondary: SecondarySymptom?) {
    MUCUS("Temperature + cervical mucus", SecondarySymptom.MUCUS),
    CERVIX("Temperature + cervix", SecondarySymptom.CERVIX),
    OFF("Off, periods only", null);

    /** Display text. [label] stays the stored settings value. */
    fun labelRes(): Int = when (this) {
        MUCUS -> com.solene.app.R.string.signs_mucus
        CERVIX -> com.solene.app.R.string.signs_cervix
        OFF -> com.solene.app.R.string.signs_off
    }

    companion object {
        /** Earlier builds stored method names (Symptothermal, Sensiplan, …) that were never applied. */
        fun fromSetting(value: String): FertilitySigns =
            entries.find { it.label == value } ?: if (value == "None") OFF else MUCUS
    }
}

/** [phase] is 1 to 3, or 0 when there are no temperatures for the rules to work with. */
data class DayFertility(val phase: Int, val level: FertilityLevel, val text: com.solene.app.text.ResText)

/**
 * drip's adapter between logged days and [Sympto], with drip's status texts.
 *
 * `gaps` are the period starts that don't open a real cycle ([com.solene.app.data.prediction.CycleHistory.gapStarts]).
 * Like in drip, such a cycle counts as missing: nothing is said about its days, and later
 * cycles don't use it as their previous or an earlier one.
 */
object FertilityRules {

    private val RULE_NAMES = listOf(
        com.solene.app.R.string.fertility_rule_regular,
        com.solene.app.R.string.fertility_rule_first,
        com.solene.app.R.string.fertility_rule_second,
    )

    /** Null before the first known period start and inside a gap. */
    fun forDay(
        date: LocalDate,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
        gaps: Set<LocalDate> = emptySet(),
    ): DayFertility? {
        val index = periodStarts.indexOfLast { !it.isAfter(date) }
        if (index < 0) return null
        val cycles = cyclesUpTo(index, loggedDays, periodStarts, gaps)
        val cycle = cycles[index] ?: return null
        return describe(date, statusAt(index, cycle, cycles, secondary), cycle)
    }

    /**
     * [DayFertility.phase] for every day of [year]/[month] on or after the first period
     * start, as [forDay] would give it, leaving out phase 0 and gaps. Builds each cycle once for the month.
     */
    fun phasesForMonth(
        year: Int,
        month: Int,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
        gaps: Set<LocalDate> = emptySet(),
    ): Map<LocalDate, Int> {
        val first = LocalDate.of(year, month, 1)
        val last = first.plusMonths(1).minusDays(1)
        val lastIndex = periodStarts.indexOfLast { !it.isAfter(last) }
        if (lastIndex < 0) return emptyMap()
        val cycles = cyclesUpTo(lastIndex, loggedDays, periodStarts, gaps)
        val statuses = mutableMapOf<Int, SymptoStatus>()
        return generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }
            .mapNotNull { date ->
                val index = periodStarts.indexOfLast { !it.isAfter(date) }.takeIf { it >= 0 } ?: return@mapNotNull null
                val cycle = cycles[index] ?: return@mapNotNull null
                val status = statuses.getOrPut(index) { statusAt(index, cycle, cycles, secondary) }
                describe(date, status, cycle).phase.takeIf { it > 0 }?.let { date to it }
            }
            .toMap()
    }

    /**
     * Cycle day (1-based) of the measured ovulation day for each cycle in [periodStarts]
     * that has a confirmed symptothermal shift.
     *
     * Standard Sensiplan convention: the day before the first high temperature
     * measurement (`firstHighMeasurementDay - 1`).
     */
    fun measuredOvulationDays(
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
        gaps: Set<LocalDate> = emptySet(),
    ): Map<LocalDate, Int> {
        val statuses = cycleStatuses(loggedDays, periodStarts, secondary, gaps)
        return buildMap {
            for (i in periodStarts.indices) {
                val shift = statuses[i]?.temperatureShift ?: continue
                // Sensiplan convention: ovulation falls the day before the first high temperature.
                val day = ChronoUnit.DAYS.between(periodStarts[i], shift.firstHighMeasurementDay.date).toInt()
                put(periodStarts[i], day.coerceAtLeast(1))
            }
        }
    }

    /**
     * Cycle day (1-based) of the ovulation day estimated from positive LH tests, for each
     * cycle in [periodStarts] that has one. A run of positives that starts on cycle days 1 to 5
     * is skipped as a whole: those are usually bleeding days and the reading is likely false.
     */
    fun lhOvulationDays(
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        gaps: Set<LocalDate> = emptySet(),
    ): Map<LocalDate, Int> =
        periodStarts.withIndex().mapNotNull { (i, start) ->
            if (start in gaps) return@mapNotNull null
            val next = periodStarts.getOrNull(i + 1)
            val positives = loggedDays
                .filter { it.ovulationTest == TestResult.POSITIVE && !it.date.isBefore(start) }
                .filter { next == null || it.date.isBefore(next) }
                .map { ChronoUnit.DAYS.between(start, it.date).toInt() + 1 }
                .toSet()
            // The surge is the first day of a run of positives. Ovulation usually follows the LH peak
            // by 24 to 36 hours, so it is counted as the next day, which has to fall before the next period.
            val length = next?.let { ChronoUnit.DAYS.between(start, it).toInt() } ?: Int.MAX_VALUE
            val surge = positives.sorted().firstOrNull { it > 5 && it < length && (it - 1) !in positives }
            surge?.let { start to it + 1 }
        }.toMap()

    /** One [Sympto.status] per period start, using the same cycles as [forDay]; null for a gap. */
    internal fun cycleStatuses(
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
        gaps: Set<LocalDate> = emptySet(),
    ): List<SymptoStatus?> {
        val cycles = cyclesUpTo(periodStarts.lastIndex, loggedDays, periodStarts, gaps)
        return cycles.mapIndexed { index, cycle -> cycle?.let { statusAt(index, it, cycles, secondary) } }
    }

    private fun cyclesUpTo(
        lastIndex: Int,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        gaps: Set<LocalDate>,
    ): List<List<SymptoDay>?> = (0..lastIndex).map { i ->
        val start = periodStarts[i]
        if (start in gaps) null else symptoCycle(start, periodStarts.getOrNull(i + 1), loggedDays)
    }

    private fun statusAt(
        index: Int,
        cycle: List<SymptoDay>,
        cycles: List<List<SymptoDay>?>,
        secondary: SecondarySymptom,
    ): SymptoStatus = Sympto.status(
        cycle = cycle,
        previousCycle = cycles.getOrNull(index - 1),
        earlierCycles = cycles.take((index - 1).coerceAtLeast(0)).filterNotNull(),
        secondary = secondary,
    )

    private fun describe(date: LocalDate, status: SymptoStatus, cycle: List<SymptoDay>): DayFertility {
        val pre = status.preOvulatory
        val post = status.postOvulatory
        val rule = status.temperatureShift?.let { text(RULE_NAMES[it.rule]) }
        return when {
            pre != null && pre.end != null && date <= pre.end -> {
                val lastDay = ChronoUnit.DAYS.between(cycle.first().date, pre.end) + 1
                DayFertility(
                    1,
                    FertilityLevel.INFERTILE,
                    text(R.string.fertility_infertile_until, lastDay),
                )
            }
            post != null && date > post.start -> DayFertility(
                3,
                FertilityLevel.INFERTILE,
                text(R.string.fertility_infertile_after, rule!!),
            )
            post != null && date == post.start -> DayFertility(
                2,
                FertilityLevel.FERTILE,
                text(R.string.fertility_shift_evening, rule!!),
            )
            // sympto falls back to the fertile phase from day 1 when it has nothing to go on. Without a
            // single temperature that's a default, not a finding, so don't label the day "Fertile".
            pre == null && cycle.none { it.temperature != null } -> DayFertility(
                0,
                FertilityLevel.UNKNOWN,
                text(R.string.fertility_no_temps),
            )
            else -> DayFertility(
                2,
                FertilityLevel.FERTILE,
                text(
                    if (cycle.none { it.temperature != null }) {
                        R.string.fertility_no_shift_log
                    } else {
                        R.string.fertility_no_shift
                    },
                ),
            )
        }
    }

    /** Logged days from [start] up to [nextStart]; the first day always counts as bleeding. */
    private fun symptoCycle(start: LocalDate, nextStart: LocalDate?, days: List<CycleDay>): List<SymptoDay> {
        val logged = days
            .filter { !it.date.isBefore(start) && (nextStart == null || it.date.isBefore(nextStart)) }
            .sortedBy { it.date }
            .map { it.toSympto() }
        val first = logged.firstOrNull()?.takeIf { it.date == start }
        val head = (first ?: SymptoDay(start)).copy(bleeding = first?.bleeding ?: 0)
        return listOf(head) + logged.drop(if (first != null) 1 else 0)
    }

    private fun CycleDay.toSympto(): SymptoDay {
        val opening = cervix?.opening
        val firmness = cervix?.firmness
        return SymptoDay(
            date = date,
            bleeding = bleeding?.ordinal,
            temperature = temperature?.takeUnless { temperatureExcluded },
            mucus = mucus?.nfpValue,
            // Sensiplan only knows hard and soft, so anything not firm counts as soft.
            cervix = if (opening != null && firmness != null) {
                SymptoCervix(opening.ordinal, if (firmness == CervixFirmness.FIRM) 0 else 1)
            } else {
                null
            },
        )
    }
}
