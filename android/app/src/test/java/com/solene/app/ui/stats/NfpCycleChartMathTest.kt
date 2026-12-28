package com.solene.app.ui.stats

import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.fertility.NfpChartCycle
import com.solene.app.data.fertility.NfpChartDay
import com.solene.app.data.fertility.SecondarySymptom
import com.solene.app.data.fertility.Sympto
import com.solene.app.data.fertility.SymptoDay
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class NfpCycleChartMathTest {

    @Test
    fun identicalAndSingleTemperaturesStayFinite() {
        val single = temperatureBounds(listOf(36.5), null)
        assertSpread(single)
        assertFinite(yOnChart(36.5, single.first, single.second, 400f, 24f))

        val flat = temperatureBounds(List(10) { 36.50 }, 36.50)
        assertSpread(flat)
        assertFinite(yOnChart(36.50, flat.first, flat.second, 400f, 24f))

        // Equal bounds would divide by zero without the span guard.
        assertFinite(yOnChart(36.5, 36.5, 36.5, 400f, 24f))

        val wide = temperatureBounds(listOf(35.0, 42.0), null)
        val ticks = temperatureTicks(wide.first, wide.second)
        assertTrue(ticks.size in 2..40)
        assertTrue(ticks.all { it.isFinite() })
        assertFinite(yOnChart(35.0, wide.first, wide.second, 400f, 24f))
        assertFinite(yOnChart(42.0, wide.first, wide.second, 400f, 24f))

        val empty = temperatureBounds(emptyList(), null)
        assertEquals(36.2, empty.first, 0.001)
        assertEquals(37.0, empty.second, 0.001)
        assertTrue(temperatureTicks(empty.first, empty.second).all { it.isFinite() })
    }

    @Test
    fun bleedingAlphaStaysOpaqueAndHeavierIsDarker() {
        val alphas = BleedingIntensity.entries.map { bleedingBarAlpha(it) }
        assertTrue(alphas.all { it in 0f..1f })
        assertTrue(alphas.zipWithNext().all { (lighter, heavier) -> heavier > lighter })
    }

    @Test
    fun narrowAndLongCyclesKeepAPositivePlot() {
        assertEquals(16.dp, chartPlotWidth(40.dp, 1))
        assertEquals(1920.dp, chartPlotWidth(360.dp, 120))
        assertTrue(chartPlotWidth(400.dp, 1) > 16.dp)
    }

    @Test
    fun formatTempDoesNotThrowForACommaLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("36.5", formatTemp(36.5))
            assertEquals("36.55", formatTemp(36.55))
            Locale.setDefault(Locale.GERMANY)
            assertTrue(formatTemp(36.5).any { it.isDigit() })
            assertTrue(formatTemp(36.55).any { it.isDigit() })
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun fahrenheitChartScalesTicksAndDescriptionInFahrenheit() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            val cycle = chart(SecondarySymptom.MUCUS, listOf(day())).copy(coverline = 36.5)
            val shown = cycle.inTemperatureUnit(TemperatureUnit.FAHRENHEIT)
            assertEquals(97.7, shown.days.single().temperature!!, 0.05)
            assertEquals(97.7, shown.coverline!!, 0.05)
            val bounds = temperatureBounds(shown.days.mapNotNull { it.temperature }, shown.coverline)
            assertTrue(bounds.first > 90.0)
            assertTrue(temperatureTicks(bounds.first, bounds.second).all { it > 90.0 })
            val spoken = chartSpeech(shown, TemperatureUnit.FAHRENHEIT)
            assertTrue(spoken.low!!.contains("97.7"))
            assertEquals("°F", spoken.symbol)
            val celsius = chartSpeech(cycle)
            assertEquals("°C", celsius.symbol)
            assertTrue(celsius.low!!.contains("36.5"))

            val flatDays = List(3) { offset -> day().copy(cycleDay = offset + 1, temperature = 36.5) }
            val flat = chart(SecondarySymptom.MUCUS, flatDays).copy(coverline = 36.5)
                .inTemperatureUnit(TemperatureUnit.FAHRENHEIT)
            assertCharted(flat)

            val tinyDays = listOf(
                day().copy(temperature = 36.50),
                day().copy(cycleDay = 2, temperature = 36.51),
            )
            val tiny = chart(SecondarySymptom.MUCUS, tinyDays).copy(coverline = 36.50)
                .inTemperatureUnit(TemperatureUnit.FAHRENHEIT)
            assertCharted(tiny)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun signRowFollowsTheTrackedSignWhenBothAreLogged() {
        val dryOpen = day(mucus = MucusQuality.DRY, cervix = CervixState(CervixOpening.OPEN, CervixFirmness.SOFT))
        val eggClosed = day(
            mucus = MucusQuality.EGG_WHITE,
            cervix = CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM),
        )
        val cervixOnly = day(cervix = CervixState(CervixOpening.OPEN, CervixFirmness.SOFT))
        val mucusOnly = day(mucus = MucusQuality.EGG_WHITE)

        val cervixChart = chart(SecondarySymptom.CERVIX, listOf(dryOpen, eggClosed, cervixOnly))
        assertEquals(listOf(R.string.stats_chart_bleed, R.string.stats_chart_cervix), chartRowRes(cervixChart))
        assertEquals(3, signScore(dryOpen, SecondarySymptom.CERVIX))
        assertEquals(1, signScore(eggClosed, SecondarySymptom.CERVIX))
        assertEquals(3, signScore(cervixOnly, SecondarySymptom.CERVIX))
        assertEquals(0, signScore(mucusOnly, SecondarySymptom.CERVIX))

        val mucusChart = chart(SecondarySymptom.MUCUS, listOf(dryOpen, eggClosed, mucusOnly))
        assertEquals(listOf(R.string.stats_chart_bleed, R.string.stats_chart_mucus), chartRowRes(mucusChart))
        assertEquals(1, signScore(dryOpen, SecondarySymptom.MUCUS))
        assertEquals(3, signScore(eggClosed, SecondarySymptom.MUCUS))
        assertEquals(0, signScore(cervixOnly, SecondarySymptom.MUCUS))

        val emptyCervix = chart(SecondarySymptom.CERVIX, listOf(day()))
        assertEquals(listOf(R.string.stats_chart_bleed, R.string.stats_chart_cervix), chartRowRes(emptyCervix))
    }

    @Test
    fun unconfirmedRiseNamesTheSignThatIsMissing() {
        val mucus = chart(SecondarySymptom.MUCUS, listOf(day())).copy(coverline = 36.5)
        val cervix = chart(SecondarySymptom.CERVIX, listOf(day())).copy(coverline = 36.5)
        assertEquals(R.string.stats_coverline_unconfirmed_mucus, shiftRes(mucus))
        assertEquals(R.string.stats_coverline_unconfirmed_cervix, shiftRes(cervix))
        assertEquals(R.string.stats_chart_shift_unconfirmed_cervix, chartSpeech(cervix).shiftRes)
        val confirmed = mucus.copy(shiftConfirmed = true)
        assertEquals(R.string.stats_coverline, shiftRes(confirmed))
        assertEquals(R.string.stats_chart_shift, chartSpeech(confirmed.inTemperatureUnit(TemperatureUnit.FAHRENHEIT)).shiftRes)
    }

    @Test
    fun finishedCycleWithTooFewTemperaturesSaysSo() {
        // The rule itself: one temperature short of the minimum finds no rise, the minimum does.
        val rising = List(Sympto.MIN_TEMPERATURES) { i ->
            SymptoDay(LocalDate.of(2026, 8, 1).plusDays(i.toLong()), temperature = if (i < 6) 36.4 else 36.8)
        }
        assertEquals(null, Sympto.temperatureShift(rising.drop(1)))
        assertTrue(Sympto.temperatureShift(rising) != null)

        val days = List(Sympto.MIN_TEMPERATURES) { i -> day().copy(cycleDay = i + 1, date = LocalDate.of(2026, 8, 1).plusDays(i.toLong())) }
        val enough = chart(SecondarySymptom.MUCUS, days)
        assertEquals(R.string.stats_no_shift, noShiftRes(enough, finished = true))
        assertEquals(R.string.stats_no_shift_yet, noShiftRes(enough, finished = false))
        val oneLeftOut = enough.copy(days = days.mapIndexed { i, d -> if (i == 0) d.copy(temperatureExcluded = true) else d })
        assertEquals(R.string.stats_too_few_temps, noShiftRes(oneLeftOut, finished = true))
        assertEquals(R.string.stats_chart_too_few_temps, chartSpeech(oneLeftOut, finished = true).noShiftRes)
        assertEquals(R.string.stats_chart_no_shift_yet, chartSpeech(oneLeftOut).noShiftRes)
    }

    @Test
    fun legendOnlyExplainsWhatTheChartShows() {
        val plain = chart(SecondarySymptom.MUCUS, listOf(day().copy(bleeding = null)))
        assertEquals(listOf(R.string.stats_legend_temps), legendRes(plain))
        val full = chart(SecondarySymptom.CERVIX, listOf(day(cervix = CervixState(CervixOpening.OPEN)).copy(temperatureExcluded = true)))
            .copy(coverline = 36.4, firstHighMeasurementDay = 1, peakDay = 1)
        assertEquals(
            listOf(
                R.string.stats_legend_coverline,
                R.string.stats_legend_left_out,
                R.string.stats_legend_first_high,
                R.string.stats_legend_peak_cervix,
                R.string.stats_legend_bleed,
                R.string.stats_legend_cervix,
            ),
            legendRes(full),
        )
    }

    private fun assertCharted(cycle: NfpChartCycle) {
        val temps = cycle.days.mapNotNull { it.temperature }
        val cover = cycle.coverline
        val bounds = temperatureBounds(temps, cover)
        assertTrue(bounds.second > bounds.first)
        temps.forEach { assertTrue(it in bounds.first..bounds.second) }
        cover?.let { assertTrue(it in bounds.first..bounds.second) }
        val ticks = temperatureTicks(bounds.first, bounds.second)
        assertTrue(ticks.size in 2..20)
        assertTrue(ticks.all { it.isFinite() && it in bounds.first - 0.05..bounds.second + 0.05 })
        temps.forEach { assertFinite(yOnChart(it, bounds.first, bounds.second, 400f, 24f)) }
        val spoken = chartSpeech(cycle, TemperatureUnit.FAHRENHEIT)
        assertEquals("°F", spoken.symbol)
        cover?.let { assertEquals(formatTemp(it), spoken.coverline) }
    }

    private fun assertSpread(bounds: Pair<Double, Double>) {
        assertTrue(bounds.second - bounds.first >= 0.39)
        assertTrue(bounds.first.isFinite() && bounds.second.isFinite())
    }

    private fun assertFinite(y: Float) {
        assertTrue(y.isFinite())
    }

    private fun day(
        mucus: MucusQuality? = null,
        cervix: CervixState? = null,
    ) = NfpChartDay(
        cycleDay = 1,
        date = LocalDate.of(2026, 8, 1),
        temperature = 36.5,
        temperatureExcluded = false,
        bleeding = BleedingIntensity.LIGHT,
        mucus = mucus,
        cervix = cervix,
        ovulationTest = null,
    )

    private fun chart(secondary: SecondarySymptom, days: List<NfpChartDay>) = NfpChartCycle(
        start = days.first().date,
        dayCount = days.size,
        days = days,
        coverline = null,
        firstHighMeasurementDay = null,
        temperatureEvaluationCompleteDay = null,
        peakDay = null,
        secondary = secondary,
    )
}
