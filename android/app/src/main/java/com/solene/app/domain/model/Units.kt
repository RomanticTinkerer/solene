package com.solene.app.domain.model

import androidx.annotation.StringRes
import com.solene.app.R
import com.solene.app.text.ResText
import com.solene.app.text.UserMessage
import com.solene.app.text.text
import java.util.Locale
import kotlin.math.roundToInt

enum class TemperatureUnit(@StringRes val label: Int, val symbol: String) {
    CELSIUS(R.string.units_celsius, "°C"),
    FAHRENHEIT(R.string.units_fahrenheit, "°F"),
}

enum class BodyUnit(@StringRes val label: Int) {
    METRIC(R.string.units_metric),
    IMPERIAL(R.string.units_imperial),
}

private const val LBS_PER_KG = 1.0 / 0.45359237

fun celsiusToFahrenheit(c: Double): Double = c * 9.0 / 5.0 + 32.0

fun fahrenheitToCelsius(f: Double): Double = (f - 32.0) * 5.0 / 9.0

/** Number only, in [unit]. One decimal when the hundredths digit is 0, otherwise two. */
fun formatTemperatureNumber(celsius: Double, unit: TemperatureUnit): String {
    val shown = when (unit) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> shownFahrenheit(celsius)
    }
    val hundredths = (shown * 100.0).roundToInt()
    val pattern = if (hundredths % 10 == 0) "%.1f" else "%.2f"
    return String.format(Locale.US, pattern, hundredths / 100.0)
}

/**
 * Older readings were typed in °F but kept as Celsius rounded to 0.01, which turned 97.4 into 97.39.
 * When a tenth of a degree would have been kept as this same number, that tenth is what was typed.
 */
private fun shownFahrenheit(celsius: Double): Double {
    val exact = celsiusToFahrenheit(celsius)
    val tenth = (exact * 10.0).roundToInt() / 10.0
    return if ((fahrenheitToCelsius(tenth) * 100.0).roundToInt() / 100.0 == celsius) tenth else exact
}

fun formatTemperature(celsius: Double, unit: TemperatureUnit): ResText {
    val number = formatTemperatureNumber(celsius, unit)
    val id = when (unit) {
        TemperatureUnit.CELSIUS -> R.string.units_temp_c
        TemperatureUnit.FAHRENHEIT -> R.string.units_temp_f
    }
    return text(id, number)
}

/**
 * Blank input is a missing reading. Anything else has to fall in 35.0..42.0 °C,
 * or 95.0..107.6 °F, and comes back as Celsius rounded to 0.01, or to 0.0001 when it was typed
 * in °F, so it shows the same number again.
 */
fun parseTemperatureInput(text: String, unit: TemperatureUnit): Result<Double?> {
    val normalized = text.trim().replace(',', '.')
    if (normalized.isEmpty()) return Result.success(null)
    val value = normalized.toDoubleOrNull()
    val (min, max, message) = when (unit) {
        TemperatureUnit.CELSIUS -> Triple(35.0, 42.0, R.string.units_temp_range_c)
        TemperatureUnit.FAHRENHEIT -> Triple(95.0, 107.6, R.string.units_temp_range_f)
    }
    if (value == null || value !in min..max) {
        return Result.failure(UserMessage(text(message)))
    }
    val celsius = when (unit) {
        TemperatureUnit.CELSIUS -> (value * 100.0).roundToInt() / 100.0
        TemperatureUnit.FAHRENHEIT -> (fahrenheitToCelsius(value) * 10_000.0).roundToInt() / 10_000.0
    }
    return Result.success(celsius)
}

private const val MIN_HEIGHT_CM = 1
private const val MAX_HEIGHT_CM = 300
private val HEIGHT_RANGE_MESSAGE = text(R.string.units_height_range)
private val NUMBER_MESSAGE = text(R.string.units_enter_numbers)

/** Nearest inch, then split so the inch part is 0..11. */
fun cmToFeetInches(cm: Int): Pair<Int, Int> {
    val totalInches = (cm / 2.54).roundToInt()
    return totalInches / 12 to totalInches.mod(12)
}

/** Whole inches to centimetres. Values that don't fit in an Int clamp instead of wrapping negative. */
fun feetInchesToCm(feet: Int, inches: Int): Int {
    val cm = (feet.toLong() * 12L + inches.toLong()).toDouble() * 2.54
    if (!cm.isFinite() || cm <= Int.MIN_VALUE.toDouble() || cm >= Int.MAX_VALUE.toDouble()) {
        return if (cm < 0) Int.MIN_VALUE else Int.MAX_VALUE
    }
    return cm.roundToInt()
}

/**
 * Blank is a missing height. A blank feet or inches field counts as 0.
 * 12 inches rolls into the next foot. 0 and anything over 300 cm are rejected.
 */
fun parseMetricHeight(text: String): Result<Int?> = parseHeightCm(text)

fun parseImperialHeight(feetText: String, inchesText: String): Result<Int?> {
    val feetRaw = feetText.trim()
    val inchesRaw = inchesText.trim()
    if (feetRaw.isEmpty() && inchesRaw.isEmpty()) return Result.success(null)
    val feet = if (feetRaw.isEmpty()) 0 else feetRaw.roundedOrNull()
    val inches = if (inchesRaw.isEmpty()) 0 else inchesRaw.roundedOrNull()
    if (feet == null || inches == null) return Result.failure(UserMessage(NUMBER_MESSAGE))
    if (feet < 0 || inches < 0) return Result.failure(UserMessage(HEIGHT_RANGE_MESSAGE))
    return parseHeightCm(feetInchesToCm(feet, inches))
}

private fun parseHeightCm(text: String): Result<Int?> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return Result.success(null)
    val cm = trimmed.roundedOrNull() ?: return Result.failure(UserMessage(NUMBER_MESSAGE))
    return parseHeightCm(cm)
}

/** The nearest whole number. One too big for an Int comes back as the biggest Int, so the range check names the range. */
private fun String.roundedOrNull(): Int? = replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()

private fun parseHeightCm(cm: Int): Result<Int?> =
    if (cm in MIN_HEIGHT_CM..MAX_HEIGHT_CM) Result.success(cm)
    else Result.failure(UserMessage(HEIGHT_RANGE_MESSAGE))

fun kgToLbs(kg: Float): Float = (kg * LBS_PER_KG).toFloat()

fun lbsToKg(lbs: Float): Float = (lbs / LBS_PER_KG).toFloat()

/** Blank is a missing weight. Comes back as kilograms. */
fun parseWeightInput(text: String, unit: BodyUnit): Result<Float?> {
    val trimmed = text.trim().replace(',', '.')
    if (trimmed.isEmpty()) return Result.success(null)
    val value = trimmed.toFloatOrNull()
    if (value == null || !value.isFinite()) return Result.failure(UserMessage(NUMBER_MESSAGE))
    if (value < 0f) return Result.failure(UserMessage(text(R.string.units_weight_non_negative)))
    val kg = when (unit) {
        BodyUnit.METRIC -> value
        BodyUnit.IMPERIAL -> lbsToKg(value)
    }
    return Result.success(kg)
}

fun formatHeight(cm: Int, unit: BodyUnit): ResText = when (unit) {
    BodyUnit.METRIC -> text(R.string.units_height_cm, cm)
    BodyUnit.IMPERIAL -> {
        val (feet, inches) = cmToFeetInches(cm)
        text(R.string.units_height_imperial, feet, inches)
    }
}

fun formatWeightNumber(kg: Float, unit: BodyUnit): String = when (unit) {
    BodyUnit.METRIC -> String.format(Locale.US, "%.1f", kg)
    BodyUnit.IMPERIAL -> String.format(Locale.US, "%.1f", kgToLbs(kg))
}

fun formatWeight(kg: Float, unit: BodyUnit): ResText {
    val id = when (unit) {
        BodyUnit.METRIC -> R.string.units_weight_kg
        BodyUnit.IMPERIAL -> R.string.units_weight_lb
    }
    return text(id, formatWeightNumber(kg, unit))
}
