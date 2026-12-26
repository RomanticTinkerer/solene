package com.solene.app.domain.model

import com.solene.app.R
import com.solene.app.text.UserMessage
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class UnitsTest {

    @Test
    fun temperatureConvertsAndFormatsBothWays() {
        assertEquals(97.7, celsiusToFahrenheit(36.5), 0.001)
        assertEquals(36.5, fahrenheitToCelsius(97.7), 0.001)
        assertEquals(95.0, celsiusToFahrenheit(35.0), 0.001)
        assertEquals(107.6, celsiusToFahrenheit(42.0), 0.001)
        assertEquals(text(R.string.units_temp_c, "36.5"), formatTemperature(36.5, TemperatureUnit.CELSIUS))
        assertEquals(text(R.string.units_temp_f, "97.7"), formatTemperature(36.5, TemperatureUnit.FAHRENHEIT))
        assertEquals(text(R.string.units_temp_c, "36.55"), formatTemperature(36.55, TemperatureUnit.CELSIUS))
        assertEquals(text(R.string.units_temp_f, "97.79"), formatTemperature(36.55, TemperatureUnit.FAHRENHEIT))
    }

    @Test
    fun temperatureInputRoundTripsAndRejectsTheEdges() {
        assertNull(parseTemperatureInput("  ", TemperatureUnit.CELSIUS).getOrThrow())
        assertEquals(36.65, parseTemperatureInput(" 36,654 ", TemperatureUnit.CELSIUS).getOrThrow()!!, 0.0)
        assertEquals(36.5, parseTemperatureInput("97.7", TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.0)
        assertEquals(35.0, parseTemperatureInput("95", TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.0)
        assertEquals(42.0, parseTemperatureInput("107.6", TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.001)
        assertEquals(36.55, parseTemperatureInput("97.79", TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.0)

        assertTrue(parseTemperatureInput("34.9", TemperatureUnit.CELSIUS).isFailure)
        assertTrue(parseTemperatureInput("42.1", TemperatureUnit.CELSIUS).isFailure)
        assertTrue(parseTemperatureInput("94.9", TemperatureUnit.FAHRENHEIT).isFailure)
        assertTrue(parseTemperatureInput("107.61", TemperatureUnit.FAHRENHEIT).isFailure)
        assertEquals(text(R.string.units_temp_range_f), parseTemperatureInput("warm", TemperatureUnit.FAHRENHEIT).reason())
        assertEquals(text(R.string.units_temp_range_c), parseTemperatureInput("98.6", TemperatureUnit.CELSIUS).reason())

        val shown = formatTemperatureNumber(36.5, TemperatureUnit.FAHRENHEIT)
        assertEquals(36.5, parseTemperatureInput(shown, TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.0)
    }

    @Test
    fun aFahrenheitReadingComesBackAsTyped() {
        listOf("95.0", "97.39", "97.4", "97.45", "97.79", "98.0", "98.5", "98.6", "107.6").forEach { typed ->
            val stored = parseTemperatureInput(typed, TemperatureUnit.FAHRENHEIT).getOrThrow()!!
            assertEquals(typed, formatTemperatureNumber(stored, TemperatureUnit.FAHRENHEIT))
        }
        // Kept before °F got two more decimals.
        assertEquals("97.4", formatTemperatureNumber(36.33, TemperatureUnit.FAHRENHEIT))
        assertEquals("98.0", formatTemperatureNumber(36.67, TemperatureUnit.FAHRENHEIT))
        assertEquals("98.5", formatTemperatureNumber(36.94, TemperatureUnit.FAHRENHEIT))
    }

    @Test
    fun heightUsesWholeInchesAndTwelveInchesRollsOver() {
        assertEquals(5 to 5, cmToFeetInches(165))
        assertEquals(text(R.string.units_height_cm, 165), formatHeight(165, BodyUnit.METRIC))
        assertEquals(text(R.string.units_height_imperial, 5, 5), formatHeight(165, BodyUnit.IMPERIAL))
        assertEquals(165, feetInchesToCm(5.0, 5.0))
        assertEquals(feetInchesToCm(6.0, 0.0), feetInchesToCm(5.0, 12.0))
        assertEquals(1 to 0, cmToFeetInches(30))
        assertTrue(cmToFeetInches(165).second in 0..11)
        assertTrue(cmToFeetInches(183).second in 0..11)
        assertTrue(feetInchesToCm(200_000_000.0, 0.0) > 0)

        val fiveSix = parseImperialHeight("5", "6").getOrThrow()!!
        val (feet, inches) = cmToFeetInches(fiveSix)
        assertEquals(5, feet)
        assertEquals(6, inches)
        assertEquals(fiveSix, parseImperialHeight(feet.toString(), inches.toString()).getOrThrow())
        assertEquals(parseImperialHeight("6", "0").getOrThrow(), parseImperialHeight("5", "12").getOrThrow())
        assertEquals(parseImperialHeight("5", "0").getOrThrow(), parseImperialHeight("5", "").getOrThrow())
        assertEquals(parseImperialHeight("0", "6").getOrThrow(), parseImperialHeight("", "6").getOrThrow())
        assertNull(parseImperialHeight("  ", "").getOrThrow())
        assertNull(parseMetricHeight("").getOrThrow())
        assertEquals(167, parseMetricHeight(" 167 ").getOrThrow())
        assertTrue(parseImperialHeight("0", "0").isFailure)
        assertTrue(parseImperialHeight("1000", "0").isFailure)
        assertTrue(parseImperialHeight("-1", "0").isFailure)
        assertTrue(parseImperialHeight("five", "6").isFailure)
        assertTrue(parseMetricHeight("0").isFailure)
        assertTrue(parseMetricHeight("301").isFailure)
        assertEquals(text(R.string.units_enter_numbers), parseMetricHeight("tall").reason())
        assertEquals(text(R.string.units_height_range), parseMetricHeight("0").reason())
        assertEquals(166, parseMetricHeight("165.5").getOrThrow())
        assertEquals(166, parseMetricHeight("165,5").getOrThrow())
        assertEquals(text(R.string.units_height_range), parseMetricHeight("99999999999").reason())
        assertEquals(text(R.string.units_height_range), parseImperialHeight("99999999999", "0").reason())
        assertEquals(fiveSix, parseImperialHeight("5.5", "").getOrThrow())
    }

    @Test
    fun weightConvertsAndRoundsBack() {
        assertEquals(text(R.string.units_weight_kg, "60.0"), formatWeight(60f, BodyUnit.METRIC))
        assertEquals(text(R.string.units_weight_lb, "132.3"), formatWeight(60f, BodyUnit.IMPERIAL))
        assertTrue(abs(lbsToKg(kgToLbs(60f)) - 60f) < 0.05f)
        assertTrue(abs(kgToLbs(lbsToKg(132.3f)) - 132.3f) < 0.05f)

        var pounds = parseWeightInput("150", BodyUnit.IMPERIAL).getOrThrow()!!
        repeat(8) {
            val text = formatWeightNumber(pounds, BodyUnit.IMPERIAL)
            assertEquals("150.0", text)
            pounds = parseWeightInput(text, BodyUnit.IMPERIAL).getOrThrow()!!
        }
        assertEquals(pounds, parseWeightInput(" 150,0 ", BodyUnit.IMPERIAL).getOrThrow()!!, 0.0f)
        assertEquals(text(R.string.units_weight_non_negative), parseWeightInput("-3", BodyUnit.IMPERIAL).reason())
        assertNull(parseWeightInput("  ", BodyUnit.METRIC).getOrThrow())
    }

    private fun Result<*>.reason() = (exceptionOrNull() as UserMessage).text
}
