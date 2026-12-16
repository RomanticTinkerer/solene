package com.solene.app.domain.model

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
        assertEquals("36.5 °C", formatTemperature(36.5, TemperatureUnit.CELSIUS))
        assertEquals("97.7 °F", formatTemperature(36.5, TemperatureUnit.FAHRENHEIT))
        assertEquals("36.55 °C", formatTemperature(36.55, TemperatureUnit.CELSIUS))
        assertEquals("97.79 °F", formatTemperature(36.55, TemperatureUnit.FAHRENHEIT))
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
        val message = parseTemperatureInput("warm", TemperatureUnit.FAHRENHEIT).exceptionOrNull()!!.message!!
        assertTrue(message.contains("95.0"))
        assertTrue(message.contains("107.6 °F"))
        assertTrue(parseTemperatureInput("98.6", TemperatureUnit.CELSIUS).exceptionOrNull()!!.message!!.contains("35.0 and 42.0 °C"))

        val shown = formatTemperatureNumber(36.5, TemperatureUnit.FAHRENHEIT)
        assertEquals(36.5, parseTemperatureInput(shown, TemperatureUnit.FAHRENHEIT).getOrThrow()!!, 0.0)
    }

    @Test
    fun heightUsesWholeInchesAndTwelveInchesRollsOver() {
        assertEquals(5 to 5, cmToFeetInches(165))
        assertEquals("165 cm", formatHeight(165, BodyUnit.METRIC))
        assertEquals("5' 5\"", formatHeight(165, BodyUnit.IMPERIAL))
        assertEquals(165, feetInchesToCm(5, 5))
        assertEquals(feetInchesToCm(6, 0), feetInchesToCm(5, 12))
        assertEquals(1 to 0, cmToFeetInches(30))
        assertTrue(cmToFeetInches(165).second in 0..11)
        assertTrue(cmToFeetInches(183).second in 0..11)
    }

    @Test
    fun weightConvertsAndRoundsBack() {
        assertEquals("60.0 kg", formatWeight(60f, BodyUnit.METRIC))
        assertEquals("132.3 lb", formatWeight(60f, BodyUnit.IMPERIAL))
        assertTrue(abs(lbsToKg(kgToLbs(60f)) - 60f) < 0.05f)
        assertTrue(abs(kgToLbs(lbsToKg(132.3f)) - 132.3f) < 0.05f)
    }
}
