package com.solene.app.data.fertility

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class NfpChartDataTest {

    /** Low temperatures through [ovulation], egg white on its last three days, then dry and high. */
    private fun cycle(start: LocalDate, days: Int, ovulation: Int = 14) = (1..days).map { day ->
        CycleDay(
            date = start.plusDays(day - 1L),
            bleeding = BleedingIntensity.MEDIUM.takeIf { day <= 4 },
            temperature = if (day <= ovulation) 36.4 else 36.8,
            mucus = when {
                day <= 4 -> null
                day in ovulation - 2..ovulation -> MucusQuality.EGG_WHITE
                else -> MucusQuality.DRY
            },
            ovulationTest = TestResult.POSITIVE.takeIf { day == ovulation - 1 },
        )
    }

    @Test
    fun confirmedShiftExposesCoverlineFhmAndPeak() {
        val older = LocalDate.of(2026, 1, 1)
        val newer = LocalDate.of(2026, 1, 29)
        val charts = NfpChartData.cycles(
            cycle(older, 28) + cycle(newer, 21),
            listOf(older, newer),
            newer.plusDays(20),
            SecondarySymptom.MUCUS,
        )

        assertEquals(listOf(older, newer), charts.map { it.start })
        assertEquals(listOf(28, 21), charts.map { it.dayCount })
        charts.forEach { chart ->
            assertEquals(36.4, chart.coverline!!, 0.001)
            assertEquals(15, chart.firstHighMeasurementDay)
            assertEquals(17, chart.temperatureEvaluationCompleteDay)
            assertEquals(14, chart.peakDay)
            assertTrue(chart.shiftConfirmed)
            assertEquals(BleedingIntensity.MEDIUM, chart.days.first().bleeding)
            assertEquals(MucusQuality.EGG_WHITE, chart.days.first { it.cycleDay == 14 }.mucus)
            assertEquals(TestResult.POSITIVE, chart.days.first { it.cycleDay == 13 }.ovulationTest)
        }
    }

    @Test
    fun cervixPeakFollowsTheSelectedSign() {
        val start = LocalDate.of(2026, 5, 1)
        val days = (1..28).map { n ->
            val open = n in 12..14
            CycleDay(
                date = start.plusDays(n - 1L),
                bleeding = BleedingIntensity.MEDIUM.takeIf { n <= 4 },
                temperature = if (n <= 14) 36.4 else 36.8,
                cervix = CervixState(
                    opening = if (open) CervixOpening.OPEN else CervixOpening.CLOSED,
                    firmness = if (open) CervixFirmness.SOFT else CervixFirmness.FIRM,
                ),
            )
        }
        val today = start.plusDays(27)
        val withCervix = NfpChartData.cycles(days, listOf(start), today, SecondarySymptom.CERVIX).single()
        assertEquals(14, withCervix.peakDay)
        assertEquals(36.4, withCervix.coverline!!, 0.001)
        assertEquals(15, withCervix.firstHighMeasurementDay)

        assertTrue(withCervix.shiftConfirmed)

        // The rise still shows when the other sign doesn't confirm it, but counts for nothing else.
        val mucusMisses = NfpChartData.cycles(days, listOf(start), today, SecondarySymptom.MUCUS).single()
        assertEquals(36.4, mucusMisses.coverline!!, 0.001)
        assertEquals(15, mucusMisses.firstHighMeasurementDay)
        assertFalse(mucusMisses.shiftConfirmed)
        assertNull(mucusMisses.peakDay)
        assertTrue(FertilityRules.measuredOvulationDays(days, listOf(start), SecondarySymptom.MUCUS).isEmpty())
        val status = FertilityRules.cycleStatuses(days, listOf(start), SecondarySymptom.MUCUS).single()!!
        assertNull(status.temperatureShift)
        assertNull(status.postOvulatory)
    }

    @Test
    fun excludedTemperaturesStayOnTheChartAndOutOfTheShift() {
        val start = LocalDate.of(2026, 3, 1)
        val today = start.plusDays(27)
        val allHighExcluded = cycle(start, 28).map { day ->
            val n = ChronoUnit.DAYS.between(start, day.date).toInt() + 1
            if (n >= 15) day.copy(temperatureExcluded = true) else day
        }
        val blocked = NfpChartData.cycles(allHighExcluded, listOf(start), today, SecondarySymptom.MUCUS).single()
        assertNull(blocked.coverline)
        val excluded = blocked.days.first { it.cycleDay == 16 }
        assertEquals(36.8, excluded.temperature!!, 0.001)
        assertTrue(excluded.temperatureExcluded)
        val kept = blocked.days.first { it.cycleDay == 10 }
        assertEquals(36.4, kept.temperature!!, 0.001)
        assertFalse(kept.temperatureExcluded)

        val oneHole = cycle(start, 28).map { day ->
            val n = ChronoUnit.DAYS.between(start, day.date).toInt() + 1
            if (n == 16) day.copy(temperatureExcluded = true) else day
        }
        val chart = NfpChartData.cycles(oneHole, listOf(start), today, SecondarySymptom.MUCUS).single()
        assertEquals(36.4, chart.coverline!!, 0.001)
        assertTrue(chart.days.first { it.cycleDay == 16 }.temperatureExcluded)
        val runs = NfpChartData.validTemperatureRuns(chart.days).map { run -> run.map { it.cycleDay } }
        assertFalse(runs.any { 15 in it && 17 in it })
    }

    @Test
    fun validLineBreaksOnALongGapAndOnAnExcludedReading() {
        fun day(n: Int, temp: Double? = null, excluded: Boolean = false) = NfpChartDay(
            cycleDay = n,
            date = LocalDate.of(2026, 1, 1).plusDays(n - 1L),
            temperature = temp,
            temperatureExcluded = excluded && temp != null,
            bleeding = null,
            mucus = null,
            cervix = null,
            ovulationTest = null,
        )
        val runs = NfpChartData.validTemperatureRuns(
            listOf(
                day(1, 36.4),
                day(2),
                day(3),
                day(4, 36.5),
                day(5, 36.6, excluded = true),
                day(6, 36.7),
                day(7),
                day(8),
                day(9),
                day(10, 36.8),
            ),
        ).map { run -> run.map { it.cycleDay } }
        assertEquals(listOf(listOf(1, 4), listOf(6), listOf(10)), runs)
    }

    @Test
    fun cycleWithNoTemperaturesHasNoShift() {
        val start = LocalDate.of(2026, 2, 1)
        val days = (1..6).map { n ->
            CycleDay(
                date = start.plusDays(n - 1L),
                bleeding = BleedingIntensity.LIGHT.takeIf { n <= 3 },
                mucus = MucusQuality.DRY.takeIf { n > 3 },
            )
        }
        val chart = NfpChartData.cycles(
            days,
            listOf(start),
            start.plusDays(9),
            SecondarySymptom.MUCUS,
        ).single()
        assertEquals(10, chart.dayCount)
        assertTrue(chart.days.all { it.temperature == null && !it.temperatureExcluded })
        assertNull(chart.coverline)
        assertNull(chart.firstHighMeasurementDay)
        assertNull(chart.temperatureEvaluationCompleteDay)
        assertNull(chart.peakDay)
        assertEquals(BleedingIntensity.LIGHT, chart.days.first().bleeding)
        assertEquals(MucusQuality.DRY, chart.days.first { it.cycleDay == 6 }.mucus)
    }

    @Test
    fun ongoingCycleStopsAtToday() {
        val start = LocalDate.of(2026, 4, 1)
        val logged = cycle(start, 40)
        val early = NfpChartData.cycles(
            logged,
            listOf(start),
            start.plusDays(9),
            SecondarySymptom.MUCUS,
        ).single()
        assertEquals(10, early.dayCount)
        assertEquals(start.plusDays(9), early.days.last().date)
        assertTrue(early.days.none { it.date.isAfter(start.plusDays(9)) })
        assertNull(early.coverline)

        val today = start.plusDays(19)
        val later = NfpChartData.cycles(logged, listOf(start), today, SecondarySymptom.MUCUS).single()
        assertEquals(20, later.dayCount)
        assertEquals(today, later.days.last().date)
        assertEquals(36.4, later.coverline!!, 0.001)
        assertEquals(15, later.firstHighMeasurementDay)
        assertEquals(14, later.peakDay)
    }

    @Test
    fun skipsSetupCyclesWithNoLoggedDays() {
        val setup = LocalDate.of(2025, 12, 1)
        val start = LocalDate.of(2026, 1, 1)
        val charts = NfpChartData.cycles(
            cycle(start, 28),
            listOf(setup, start),
            start.plusDays(27),
            SecondarySymptom.MUCUS,
        )
        assertEquals(listOf(start), charts.map { it.start })

        val onlySetup = NfpChartData.cycles(
            listOf(CycleDay(date = setup.plusDays(10), temperature = 36.5)),
            listOf(setup),
            setup.plusDays(20),
            SecondarySymptom.MUCUS,
        ).single()
        assertEquals(setup, onlySetup.start)
        assertEquals(21, onlySetup.dayCount)
        assertEquals(36.5, onlySetup.days.first { it.cycleDay == 11 }.temperature!!, 0.001)
        assertNull(onlySetup.coverline)
    }

    @Test
    fun mucusAndCervixPeaksFollowTheSelectedSign() {
        val start = LocalDate.of(2026, 7, 1)
        val days = (1..28).map { n ->
            val open = n in 12..14
            CycleDay(
                date = start.plusDays(n - 1L),
                bleeding = BleedingIntensity.MEDIUM.takeIf { n <= 4 },
                temperature = if (n <= 14) 36.4 else 36.8,
                mucus = when {
                    n <= 4 -> null
                    n in 10..12 -> MucusQuality.EGG_WHITE
                    else -> MucusQuality.DRY
                },
                cervix = CervixState(
                    opening = if (open) CervixOpening.OPEN else CervixOpening.CLOSED,
                    firmness = if (open) CervixFirmness.SOFT else CervixFirmness.FIRM,
                ),
            )
        }
        val today = start.plusDays(27)
        val mucus = NfpChartData.cycles(days, listOf(start), today, SecondarySymptom.MUCUS).single()
        val cervix = NfpChartData.cycles(days, listOf(start), today, SecondarySymptom.CERVIX).single()
        assertEquals(12, mucus.peakDay)
        assertEquals(14, cervix.peakDay)
        assertEquals(36.4, mucus.coverline!!, 0.001)
        assertEquals(mucus.coverline, cervix.coverline)
        assertEquals(SecondarySymptom.MUCUS, mucus.secondary)
        assertEquals(SecondarySymptom.CERVIX, cervix.secondary)
    }

    @Test
    fun shortLongFutureAndDuplicateStarts() {
        val today = LocalDate.of(2026, 6, 1)
        val one = NfpChartData.cycles(
            listOf(CycleDay(date = today, bleeding = BleedingIntensity.MEDIUM, temperature = 36.5)),
            listOf(today, today),
            today,
            SecondarySymptom.MUCUS,
        ).single()
        assertEquals(1, one.dayCount)
        assertEquals(today, one.days.single().date)
        assertEquals(36.5, one.days.single().temperature!!, 0.001)

        val start = today.minusDays(119)
        val long = NfpChartData.cycles(
            listOf(
                CycleDay(date = start, bleeding = BleedingIntensity.HEAVY, temperature = 36.4),
                CycleDay(date = today, temperature = 36.7),
                CycleDay(date = today.plusDays(3), temperature = 40.0),
            ),
            listOf(today.plusDays(10), start),
            today,
            SecondarySymptom.CERVIX,
        ).single()
        assertEquals(120, long.dayCount)
        assertEquals(today, long.days.last().date)
        assertTrue(long.days.none { it.date.isAfter(today) || it.temperature == 40.0 })
        assertEquals(SecondarySymptom.CERVIX, long.secondary)

        val older = LocalDate.of(2026, 1, 1)
        val newer = LocalDate.of(2026, 2, 1)
        val charts = NfpChartData.cycles(
            listOf(
                CycleDay(date = newer, bleeding = BleedingIntensity.LIGHT, temperature = 36.6),
                CycleDay(date = older, bleeding = BleedingIntensity.MEDIUM, temperature = 36.4),
            ),
            listOf(newer, older, older, today.plusMonths(2)),
            newer.plusDays(10),
            SecondarySymptom.MUCUS,
        )
        assertEquals(listOf(older, newer), charts.map { it.start })

        assertTrue(
            NfpChartData.cycles(
                listOf(CycleDay(date = older, temperature = 36.4)),
                listOf(older),
                newer,
                SecondarySymptom.MUCUS,
                gaps = setOf(older),
            ).isEmpty(),
        )
        assertTrue(
            NfpChartData.cycles(
                listOf(CycleDay(date = today.plusDays(1), temperature = 36.5)),
                listOf(today.minusDays(5)),
                today,
                SecondarySymptom.MUCUS,
            ).isEmpty(),
        )
        assertTrue(
            NfpChartData.cycles(
                listOf(CycleDay(date = today, temperature = 36.5)),
                emptyList(),
                today,
                SecondarySymptom.MUCUS,
            ).isEmpty(),
        )
    }

    @Test
    fun allExcludedTemperaturesStayOnTheChartAndFormNoRun() {
        val start = LocalDate.of(2026, 3, 1)
        val days = cycle(start, 28).map { it.copy(temperatureExcluded = true) }
        val chart = NfpChartData.cycles(days, listOf(start), start.plusDays(27), SecondarySymptom.MUCUS).single()
        assertNull(chart.coverline)
        assertNull(chart.peakDay)
        assertTrue(chart.days.all { it.temperature != null && it.temperatureExcluded })
        assertTrue(NfpChartData.validTemperatureRuns(chart.days).isEmpty())
    }

    @Test
    fun gapOfThreeCycleDaysStaysJoinedAndFourSplits() {
        fun day(n: Int, temp: Double? = 36.5, excluded: Boolean = false) = NfpChartDay(
            cycleDay = n,
            date = LocalDate.of(2026, 1, 1).plusDays(n - 1L),
            temperature = temp,
            temperatureExcluded = excluded && temp != null,
            bleeding = null,
            mucus = null,
            cervix = null,
            ovulationTest = null,
        )
        fun runs(days: List<NfpChartDay>) = NfpChartData.validTemperatureRuns(days).map { run -> run.map { it.cycleDay } }

        assertEquals(listOf(listOf(1, 4)), runs(listOf(day(1), day(2, null), day(3, null), day(4))))
        assertEquals(listOf(listOf(1), listOf(5)), runs(listOf(day(1), day(2, null), day(3, null), day(4, null), day(5))))
        assertEquals(listOf(listOf(1), listOf(3)), runs(listOf(day(1), day(2, excluded = true), day(3))))
        assertEquals(listOf(listOf(1)), runs(listOf(day(1))))
        assertTrue(runs(listOf(day(1, excluded = true), day(2, excluded = true))).isEmpty())
    }
}
