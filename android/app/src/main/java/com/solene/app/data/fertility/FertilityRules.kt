package com.solene.app.data.fertility

import com.solene.app.domain.model.CervixFirmness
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

    companion object {
        /** Earlier builds stored method names (Symptothermal, Sensiplan, …) that were never applied. */
        fun fromSetting(value: String): FertilitySigns =
            entries.find { it.label == value } ?: if (value == "None") OFF else MUCUS
    }
}

/** [phase] is 1 to 3, or 0 when there are no temperatures for the rules to work with. */
data class DayFertility(val phase: Int, val level: FertilityLevel, val text: String)

/** drip's adapter between logged days and [Sympto], with drip's status texts. */
object FertilityRules {

    private val RULE_NAMES = listOf("regular", "1st exception", "2nd exception")

    /** Null before the first known period start. */
    fun forDay(
        date: LocalDate,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
    ): DayFertility? {
        val index = periodStarts.indexOfLast { !it.isAfter(date) }
        if (index < 0) return null
        val cycles = cyclesUpTo(index, loggedDays, periodStarts)
        return describe(date, statusAt(index, cycles, secondary), cycles[index])
    }

    /**
     * [DayFertility.phase] for every day of [year]/[month] on or after the first
     * period start, as [forDay] would give it, leaving out phase 0. Builds each cycle once for the month.
     */
    fun phasesForMonth(
        year: Int,
        month: Int,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
    ): Map<LocalDate, Int> {
        val first = LocalDate.of(year, month, 1)
        val last = first.plusMonths(1).minusDays(1)
        val lastIndex = periodStarts.indexOfLast { !it.isAfter(last) }
        if (lastIndex < 0) return emptyMap()
        val cycles = cyclesUpTo(lastIndex, loggedDays, periodStarts)
        val statuses = mutableMapOf<Int, SymptoStatus>()
        return generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }
            .mapNotNull { date ->
                val index = periodStarts.indexOfLast { !it.isAfter(date) }.takeIf { it >= 0 } ?: return@mapNotNull null
                val status = statuses.getOrPut(index) { statusAt(index, cycles, secondary) }
                describe(date, status, cycles[index]).phase.takeIf { it > 0 }?.let { date to it }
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
    ): Map<LocalDate, Int> {
        if (periodStarts.isEmpty()) return emptyMap()
        val cycles = cyclesUpTo(periodStarts.lastIndex, loggedDays, periodStarts)
        return buildMap {
            for (i in periodStarts.indices) {
                val shift = statusAt(i, cycles, secondary).temperatureShift ?: continue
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
    fun lhOvulationDays(loggedDays: List<CycleDay>, periodStarts: List<LocalDate>): Map<LocalDate, Int> =
        periodStarts.withIndex().mapNotNull { (i, start) ->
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

    /** One [Sympto.status] per period start, using the same cycles as [forDay]. */
    internal fun cycleStatuses(
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        secondary: SecondarySymptom,
    ): List<SymptoStatus> {
        if (periodStarts.isEmpty()) return emptyList()
        val cycles = cyclesUpTo(periodStarts.lastIndex, loggedDays, periodStarts)
        return List(periodStarts.size) { index -> statusAt(index, cycles, secondary) }
    }

    private fun cyclesUpTo(
        lastIndex: Int,
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
    ): List<List<SymptoDay>> =
        (0..lastIndex).map { i -> symptoCycle(periodStarts[i], periodStarts.getOrNull(i + 1), loggedDays) }

    private fun statusAt(
        index: Int,
        cycles: List<List<SymptoDay>>,
        secondary: SecondarySymptom,
    ): SymptoStatus = Sympto.status(
        cycle = cycles[index],
        previousCycle = cycles.getOrNull(index - 1),
        earlierCycles = cycles.take((index - 1).coerceAtLeast(0)),
        secondary = secondary,
    )

    private fun describe(date: LocalDate, status: SymptoStatus, cycle: List<SymptoDay>): DayFertility {
        val pre = status.preOvulatory
        val post = status.postOvulatory
        val rule = status.temperatureShift?.let { RULE_NAMES[it.rule] }
        return when {
            pre != null && pre.end != null && date <= pre.end -> {
                val lastDay = ChronoUnit.DAYS.between(cycle.first().date, pre.end) + 1
                DayFertility(
                    1,
                    FertilityLevel.INFERTILE,
                    "By NFP rules, you may assume infertility through cycle day $lastDay, as long as " +
                        "you don't notice any fertile cervical mucus or cervix signs.",
                )
            }
            post != null && date > post.start -> DayFertility(
                3,
                FertilityLevel.INFERTILE,
                "NFP rules found a temperature shift ($rule temperature rule) and a cervical mucus " +
                    "or cervix shift. You may assume infertility, but always double-check it yourself " +
                    "and make sure the data makes sense to you.",
            )
            post != null && date == post.start -> DayFertility(
                2,
                FertilityLevel.FERTILE,
                "Fertile phase ends in the evening. NFP rules found a temperature shift ($rule temperature " +
                    "rule) and a cervical mucus or cervix shift. From this evening you may assume infertility, " +
                    "but always double-check it yourself and make sure the data makes sense to you.",
            )
            // sympto falls back to the fertile phase from day 1 when it has nothing to go on. Without a
            // single temperature that's a default, not a finding, so don't label the day "Fertile".
            pre == null && cycle.none { it.temperature != null } -> DayFertility(
                0,
                FertilityLevel.UNKNOWN,
                "No temperatures logged this cycle, so the NFP rules can't tell fertile from infertile " +
                    "days yet. Until they can, treat every day as possibly fertile. Log your waking " +
                    "temperature each morning, plus cervical mucus or cervix.",
            )
            else -> DayFertility(
                2,
                FertilityLevel.FERTILE,
                "We couldn't detect both a temperature shift and a cervical mucus or cervix shift." +
                    if (cycle.none { it.temperature != null }) {
                        " Log your waking temperature each morning so the rules can find infertile days."
                    } else {
                        ""
                    },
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
