package com.solene.app.ui.you

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.solene.app.data.healthconnect.CycleTrend
import com.solene.app.data.healthconnect.TrendMetric
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.celsiusToFahrenheit
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Resting HR or temperature by cycle day against the user's own first-half baseline. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CycleTrendsCard(
    restingHeartRate: CycleTrend?,
    temperature: CycleTrend?,
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
) {
    var showTemperature by rememberSaveable { mutableStateOf(restingHeartRate == null) }
    val trend = if (showTemperature) temperature?.inTemperatureUnit(temperatureUnit) else restingHeartRate

    SectionCard(
        title = "Cycle trends",
        icon = Icons.Outlined.Timeline,
        badgeShape = MaterialShapes.Sunny.toShape(),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        badgeContainerColor = MaterialTheme.colorScheme.secondary,
        badgeContentColor = MaterialTheme.colorScheme.onSecondary,
    ) {
        Column(
            modifier = Modifier.animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.6f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        ) {
            val shape = RoundedCornerShape(percent = 50)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ToggleButton(
                    checked = !showTemperature,
                    onCheckedChange = { showTemperature = false },
                    shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
                    colors = ToggleButtonDefaults.toggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        checkedContainerColor = MaterialTheme.colorScheme.secondary,
                        checkedContentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        "Resting HR",
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
                ToggleButton(
                    checked = showTemperature,
                    onCheckedChange = { showTemperature = true },
                    shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
                    colors = ToggleButtonDefaults.toggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        checkedContainerColor = MaterialTheme.colorScheme.secondary,
                        checkedContentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        "Temperature",
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            if (trend == null) {
                Text(
                    text = "Not enough readings this cycle yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            } else {
                TrendDetails(trend, temperatureUnit)
            }
        }
    }
}

@Composable
private fun TrendDetails(trend: CycleTrend, temperatureUnit: TemperatureUnit) {
    Text(
        text = "${trend.metric.title} (${trend.metric.unitLabel(temperatureUnit)})",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            TrendChart(trend, temperatureUnit)
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = if (trend.baseline != null) {
            "Solid line with dots: your readings. Dashed line: your baseline, the average of the first half of this cycle. Breaks mean no reading that day."
        } else {
            "Solid line with dots: your readings. Breaks mean no reading that day. Your baseline shows once the first half of this cycle has 3 readings."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
    )
    trendSummary(trend, temperatureUnit)?.let {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    trend.lastReadingAt?.let { ts ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Last reading: ${
                ts.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
            }",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
        )
    }
}

@Composable
private fun TrendChart(trend: CycleTrend, temperatureUnit: TemperatureUnit) {
    LineTrendChart(
        values = trend.values,
        baseline = trend.baseline,
        minPadding = trend.metric.minPadding(temperatureUnit),
        formatAxis = trend.metric::format,
        xStartLabel = "Day 1",
        xEndLabel = "Day ${trend.values.size}",
        description = chartDescription(trend, temperatureUnit),
        strokeColor = MaterialTheme.colorScheme.primary,
        fillColor = MaterialTheme.colorScheme.primaryContainer,
    )
}

@Composable
internal fun LineTrendChart(
    values: List<Double?>,
    baseline: Double?,
    minPadding: Double,
    formatAxis: (Double) -> String,
    xStartLabel: String,
    xEndLabel: String,
    description: String,
    chartHeight: Dp = 160.dp,
    strokeColor: Color = MaterialTheme.colorScheme.primary,
    fillColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    val baselineColor = MaterialTheme.colorScheme.onSurfaceVariant
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    val shown = values.filterNotNull() + listOfNotNull(baseline)
    val pad = ((shown.max() - shown.min()) * 0.1).coerceAtLeast(minPadding)
    val low = shown.min() - pad
    val high = shown.max() + pad

    Row(modifier = Modifier.fillMaxWidth().height(chartHeight)) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(end = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            AxisLabel(formatAxis(high))
            AxisLabel(formatAxis(low))
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics { contentDescription = description },
        ) {
            val inset = 6.dp.toPx()
            val width = size.width - 2 * inset
            val height = size.height - 2 * inset
            fun x(i: Int) = inset + if (values.size == 1) width / 2 else i * width / (values.size - 1)
            fun y(v: Double) = inset + (height * (1 - (v - low) / (high - low))).toFloat()

            drawLine(axisColor, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            baseline?.let { b ->
                drawLine(
                    color = baselineColor,
                    start = Offset(0f, y(b)),
                    end = Offset(size.width, y(b)),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                )
            }

            // Fill under each contiguous run of readings, keeping gaps empty.
            var runStart = -1
            for (i in 0..values.size) {
                val hasValue = i < values.size && values[i] != null
                if (hasValue && runStart < 0) {
                    runStart = i
                } else if (!hasValue && runStart >= 0) {
                    val runEnd = i - 1
                    if (runEnd > runStart) {
                        val areaPath = Path().apply {
                            moveTo(x(runStart), size.height)
                            for (k in runStart..runEnd) {
                                lineTo(x(k), y(values[k]!!))
                            }
                            lineTo(x(runEnd), size.height)
                            close()
                        }
                        drawPath(
                            path = areaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    fillColor.copy(alpha = 0.65f),
                                    fillColor.copy(alpha = 0.1f),
                                ),
                            ),
                        )
                    }
                    runStart = -1
                }
            }

            // Only neighbouring points with readings are joined, so missing buckets stay as gaps.
            for (i in 1 until values.size) {
                val a = values[i - 1] ?: continue
                val b = values[i] ?: continue
                drawLine(strokeColor, Offset(x(i - 1), y(a)), Offset(x(i), y(b)), 3.dp.toPx(), StrokeCap.Round)
            }
            values.forEachIndexed { i, v ->
                if (v != null) {
                    drawCircle(strokeColor, 4.dp.toPx(), Offset(x(i), y(v)))
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AxisLabel(xStartLabel)
        AxisLabel(xEndLabel)
    }
}

@Composable
private fun AxisLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val TrendMetric.title: String
    get() = when (this) {
        TrendMetric.RESTING_HEART_RATE -> "Resting heart rate"
        TrendMetric.BASAL_TEMPERATURE -> "Basal temperature"
        TrendMetric.SKIN_TEMPERATURE -> "Skin temperature change"
    }

private fun TrendMetric.unitLabel(unit: TemperatureUnit): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> "bpm"
    TrendMetric.BASAL_TEMPERATURE, TrendMetric.SKIN_TEMPERATURE -> unit.symbol
}

private fun TrendMetric.minPadding(unit: TemperatureUnit): Double {
    val base = if (this == TrendMetric.RESTING_HEART_RATE) 1.0 else 0.05
    return if (this != TrendMetric.RESTING_HEART_RATE && unit == TemperatureUnit.FAHRENHEIT) {
        base * 9.0 / 5.0
    } else {
        base
    }
}

private fun TrendMetric.format(value: Double): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> value.roundToInt().toString()
    TrendMetric.BASAL_TEMPERATURE -> String.format(Locale.getDefault(), "%.1f", value)
    TrendMetric.SKIN_TEMPERATURE -> String.format(Locale.getDefault(), "%+.1f", value)
}

private fun trendSummary(trend: CycleTrend, temperatureUnit: TemperatureUnit): String? {
    val diff = trend.secondHalfDifference ?: return null
    val name = trend.metric.title.removeSuffix(" change").lowercase(Locale.getDefault())
    val amount = if (trend.metric == TrendMetric.RESTING_HEART_RATE) {
        abs(diff).roundToInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", abs(diff))
    }
    if (amount.all { it == '0' || !it.isDigit() }) return "Your $name was about the same in both halves of this cycle."
    val direction = if (diff > 0) "higher" else "lower"
    return "Your $name averaged $amount ${trend.metric.unitLabel(temperatureUnit)} $direction in the second half of this cycle."
}

internal fun CycleTrend.inTemperatureUnit(unit: TemperatureUnit): CycleTrend {
    if (unit == TemperatureUnit.CELSIUS || metric == TrendMetric.RESTING_HEART_RATE) return this
    val convert: (Double) -> Double = when (metric) {
        TrendMetric.BASAL_TEMPERATURE -> ::celsiusToFahrenheit
        TrendMetric.SKIN_TEMPERATURE -> { celsius -> celsiusToFahrenheit(celsius) - 32.0 }
        TrendMetric.RESTING_HEART_RATE -> return this
    }
    return copy(
        values = values.map { it?.let(convert) },
        baseline = baseline?.let(convert),
        secondHalfDifference = secondHalfDifference?.let { celsiusToFahrenheit(it) - 32.0 },
    )
}

private fun chartDescription(trend: CycleTrend, temperatureUnit: TemperatureUnit): String {
    val days = trend.values.size
    val withReadings = trend.values.count { it != null }
    val shown = trend.values.filterNotNull()
    return buildString {
        append("${trend.metric.title} by cycle day, day 1 to $days. ")
        append("$withReadings days have a reading and ${days - withReadings} have none. ")
        append("Lowest ${trend.metric.format(shown.min())}, highest ${trend.metric.format(shown.max())} ${trend.metric.unitLabel(temperatureUnit)}. ")
        trend.baseline?.let { append("Your baseline is ${trend.metric.format(it)} ${trend.metric.unitLabel(temperatureUnit)}. ") }
        trendSummary(trend, temperatureUnit)?.let { append(it) }
    }.trim()
}
