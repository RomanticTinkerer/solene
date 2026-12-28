package com.solene.app.data.fertility

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One day on the cycle chart. Excluded temperatures are kept so the chart can draw them hollow. */
data class NfpChartDay(
    val cycleDay: Int,
    val date: LocalDate,
    val temperature: Double?,
    val temperatureExcluded: Boolean,
    val bleeding: BleedingIntensity?,
    val mucus: MucusQuality?,
    val cervix: CervixState?,
    val ovulationTest: TestResult?,
)

/**
 * A logged cycle for the chart.
 * [coverline] and [firstHighMeasurementDay] are set when the temperature rule found a rise,
 * [shiftConfirmed] when the other sign backs it up, as sympto needs. [peakDay] only comes with a confirmed rise.
 * Day numbers are 1-based cycle days.
 */
data class NfpChartCycle(
    val start: LocalDate,
    val dayCount: Int,
    val days: List<NfpChartDay>,
    val coverline: Double?,
    val firstHighMeasurementDay: Int?,
    val temperatureEvaluationCompleteDay: Int?,
    val peakDay: Int?,
    val shiftConfirmed: Boolean = false,
    /** The sign the user tracks. The chart scores this one, not whichever was also logged. */
    val secondary: SecondarySymptom,
)

object NfpChartData {

    /**
     * One entry per logged cycle, oldest first.
     * A period start with no logged days in its span (a setup placeholder) is left out, and so are [gaps].
     * The last cycle stops at [today].
     */
    fun cycles(
        loggedDays: List<CycleDay>,
        periodStarts: List<LocalDate>,
        today: LocalDate,
        secondary: SecondarySymptom,
        gaps: Set<LocalDate> = emptySet(),
    ): List<NfpChartCycle> {
        val logged = loggedDays.filter { !it.date.isAfter(today) }
        val starts = periodStarts.filter { !it.isAfter(today) }.distinct().sorted()
        if (starts.isEmpty()) return emptyList()
        val byDate = logged.associateBy { it.date }
        val statuses = FertilityRules.cycleStatuses(logged, starts, secondary, gaps)
        return starts.mapIndexedNotNull { index, start ->
            if (start in gaps) return@mapIndexedNotNull null
            val endExclusive = starts.getOrNull(index + 1) ?: today.plusDays(1)
            val dayCount = ChronoUnit.DAYS.between(start, endExclusive).toInt()
            if (dayCount <= 0) return@mapIndexedNotNull null
            val hasLog = byDate.keys.any { !it.isBefore(start) && it.isBefore(endExclusive) }
            if (!hasLog) return@mapIndexedNotNull null
            val days = List(dayCount) { offset ->
                val date = start.plusDays(offset.toLong())
                val day = byDate[date]
                NfpChartDay(
                    cycleDay = offset + 1,
                    date = date,
                    temperature = day?.temperature,
                    temperatureExcluded = day?.temperature != null && day.temperatureExcluded,
                    bleeding = day?.bleeding,
                    mucus = day?.mucus,
                    cervix = day?.cervix,
                    ovulationTest = day?.ovulationTest,
                )
            }
            val status = statuses.getOrNull(index)
            val shift = status?.temperatureShift ?: status?.unconfirmedTemperatureShift
            val secondaryShift = status?.secondaryShift
            NfpChartCycle(
                start = start,
                dayCount = dayCount,
                days = days,
                coverline = shift?.ltl,
                firstHighMeasurementDay = shift?.let { cycleDay(start, it.firstHighMeasurementDay.date, dayCount) },
                temperatureEvaluationCompleteDay = shift?.let { cycleDay(start, it.evaluationCompleteDay.date, dayCount) },
                peakDay = secondaryShift?.let { cycleDay(start, it.peakDay.date, dayCount) },
                shiftConfirmed = status?.temperatureShift != null,
                secondary = secondary,
            )
        }
    }

    /**
     * Valid temperatures joined until the next valid reading is more than 3 cycle days away,
     * or an excluded reading sits between them.
     */
    internal fun validTemperatureRuns(days: List<NfpChartDay>): List<List<NfpChartDay>> {
        val runs = mutableListOf<List<NfpChartDay>>()
        var run = mutableListOf<NfpChartDay>()
        fun close() {
            if (run.isNotEmpty()) {
                runs += run.toList()
                run = mutableListOf()
            }
        }
        for (day in days) {
            if (day.temperature == null) continue
            if (day.temperatureExcluded) {
                close()
                continue
            }
            val previous = run.lastOrNull()
            if (previous != null && day.cycleDay - previous.cycleDay > 3) close()
            run += day
        }
        close()
        return runs
    }

    private fun cycleDay(start: LocalDate, date: LocalDate, dayCount: Int): Int? {
        val day = ChronoUnit.DAYS.between(start, date).toInt() + 1
        return day.takeIf { it in 1..dayCount }
    }
}
