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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import com.solene.app.R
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
        title = stringResource(R.string.you_trends),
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
                        stringResource(R.string.you_resting_hr_short),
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
                        stringResource(R.string.you_temperature),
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
                    text = stringResource(R.string.you_not_enough),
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
        text = stringResource(R.string.you_trend_title, trend.metric.title(), trend.metric.unitLabel(temperatureUnit)),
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
        text = stringResource(
            if (trend.baseline != null) R.string.you_trend_legend_baseline else R.string.you_trend_legend_wait,
        ),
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
            text = stringResource(
                R.string.you_trend_last,
                ts.atZone(ZoneId.systemDefault()).format(
                    DateTimeFormatter.ofPattern(stringResource(R.string.you_trend_time)),
                ),
            ),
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
        xStartLabel = stringResource(R.string.you_trend_day_start),
        xEndLabel = stringResource(R.string.you_trend_day_end, trend.values.size),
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

@Composable
private fun TrendMetric.title(): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> stringResource(R.string.you_trend_hr)
    TrendMetric.BASAL_TEMPERATURE -> stringResource(R.string.you_trend_basal)
    TrendMetric.SKIN_TEMPERATURE -> stringResource(R.string.you_trend_skin)
}

@Composable
private fun TrendMetric.summaryName(): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> stringResource(R.string.you_trend_name_hr)
    TrendMetric.BASAL_TEMPERATURE -> stringResource(R.string.you_trend_name_basal)
    TrendMetric.SKIN_TEMPERATURE -> stringResource(R.string.you_trend_name_skin)
}

@Composable
private fun TrendMetric.unitLabel(unit: TemperatureUnit): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> stringResource(R.string.you_bpm)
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

@Composable
private fun trendSummary(trend: CycleTrend, temperatureUnit: TemperatureUnit): String? {
    val diff = trend.secondHalfDifference ?: return null
    val name = trend.metric.summaryName()
    val amount = if (trend.metric == TrendMetric.RESTING_HEART_RATE) {
        abs(diff).roundToInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", abs(diff))
    }
    if (amount.all { it == '0' || !it.isDigit() }) return stringResource(R.string.you_trend_same, name)
    val direction = stringResource(if (diff > 0) R.string.you_trend_higher else R.string.you_trend_lower)
    return stringResource(
        R.string.you_trend_direction,
        name,
        amount,
        trend.metric.unitLabel(temperatureUnit),
        direction,
    )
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

@Composable
private fun chartDescription(trend: CycleTrend, temperatureUnit: TemperatureUnit): String {
    val days = trend.values.size
    val withReadings = trend.values.count { it != null }
    val shown = trend.values.filterNotNull()
    val unit = trend.metric.unitLabel(temperatureUnit)
    val spoken = stringResource(
        R.string.you_trend_spoken,
        trend.metric.title(),
        days,
        withReadings,
        days - withReadings,
        trend.metric.format(shown.min()),
        trend.metric.format(shown.max()),
        unit,
    )
    val baseline = trend.baseline?.let {
        stringResource(R.string.you_trend_baseline, trend.metric.format(it), unit)
    }.orEmpty()
    val summary = trendSummary(trend, temperatureUnit).orEmpty()
    return listOf(spoken, baseline, summary).filter { it.isNotBlank() }.joinToString(" ")
}
