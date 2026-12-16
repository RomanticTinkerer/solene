package com.solene.app.domain.model

import java.util.Locale
import kotlin.math.roundToInt

enum class TemperatureUnit(val label: String, val symbol: String) {
    CELSIUS("Celsius (°C)", "°C"),
    FAHRENHEIT("Fahrenheit (°F)", "°F"),
}

enum class BodyUnit(val label: String) {
    METRIC("Metric (cm, kg)"),
    IMPERIAL("Imperial (ft/in, lb)"),
}

private const val LBS_PER_KG = 1.0 / 0.45359237

fun celsiusToFahrenheit(c: Double): Double = c * 9.0 / 5.0 + 32.0

fun fahrenheitToCelsius(f: Double): Double = (f - 32.0) * 5.0 / 9.0

/** Number only, in [unit]. One decimal when the hundredths digit is 0, otherwise two. */
fun formatTemperatureNumber(celsius: Double, unit: TemperatureUnit): String {
    val shown = when (unit) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> celsiusToFahrenheit(celsius)
    }
    val hundredths = (shown * 100.0).roundToInt()
    val pattern = if (hundredths % 10 == 0) "%.1f" else "%.2f"
    return String.format(Locale.US, pattern, hundredths / 100.0)
}

fun formatTemperature(celsius: Double, unit: TemperatureUnit): String =
    "${formatTemperatureNumber(celsius, unit)} ${unit.symbol}"

/**
 * Blank input is a missing reading. Anything else has to fall in 35.0..42.0 °C,
 * or 95.0..107.6 °F, and comes back as Celsius rounded to 0.01.
 */
fun parseTemperatureInput(text: String, unit: TemperatureUnit): Result<Double?> {
    val normalized = text.trim().replace(',', '.')
    if (normalized.isEmpty()) return Result.success(null)
    val value = normalized.toDoubleOrNull()
    val (min, max, range) = when (unit) {
        TemperatureUnit.CELSIUS -> Triple(35.0, 42.0, "35.0 and 42.0 °C")
        TemperatureUnit.FAHRENHEIT -> Triple(95.0, 107.6, "95.0 and 107.6 °F")
    }
    if (value == null || value !in min..max) {
        return Result.failure(IllegalArgumentException("Enter a temperature between $range"))
    }
    val celsius = when (unit) {
        TemperatureUnit.CELSIUS -> value
        TemperatureUnit.FAHRENHEIT -> fahrenheitToCelsius(value)
    }
    return Result.success((celsius * 100.0).roundToInt() / 100.0)
}

/** Nearest inch, then split so the inch part is 0..11. */
fun cmToFeetInches(cm: Int): Pair<Int, Int> {
    val totalInches = (cm / 2.54).roundToInt()
    return totalInches / 12 to totalInches.mod(12)
}

fun feetInchesToCm(feet: Int, inches: Int): Int =
    ((feet * 12 + inches) * 2.54).roundToInt()

fun kgToLbs(kg: Float): Float = (kg * LBS_PER_KG).toFloat()

fun lbsToKg(lbs: Float): Float = (lbs / LBS_PER_KG).toFloat()

fun formatHeight(cm: Int, unit: BodyUnit): String = when (unit) {
    BodyUnit.METRIC -> "$cm cm"
    BodyUnit.IMPERIAL -> {
        val (feet, inches) = cmToFeetInches(cm)
        "$feet' $inches\""
    }
}

fun formatWeight(kg: Float, unit: BodyUnit): String = when (unit) {
    BodyUnit.METRIC -> String.format(Locale.US, "%.1f kg", kg)
    BodyUnit.IMPERIAL -> String.format(Locale.US, "%.1f lb", kgToLbs(kg))
}
