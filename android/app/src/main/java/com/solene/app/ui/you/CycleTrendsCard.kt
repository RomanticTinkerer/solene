package com.solene.app.ui.you

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.solene.app.data.healthconnect.CycleTrend
import com.solene.app.data.healthconnect.TrendMetric
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Resting HR or temperature by cycle day against the user's own first-half baseline. */
@Composable
internal fun CycleTrendsCard(restingHeartRate: CycleTrend?, temperature: CycleTrend?) {
    var showTemperature by rememberSaveable { mutableStateOf(restingHeartRate == null) }
    val trend = if (showTemperature) temperature else restingHeartRate

    SectionCard(title = "Cycle trends", icon = Icons.Outlined.Timeline) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrendChip("Resting HR", selected = !showTemperature) { showTemperature = false }
            TrendChip("Temperature", selected = showTemperature) { showTemperature = true }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (trend == null) {
            Text(
                text = "Not enough readings this cycle yet",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TrendDetails(trend)
        }
    }
}

@Composable
private fun TrendDetails(trend: CycleTrend) {
    Text(
        text = "${trend.metric.title} (${trend.metric.unit})",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(8.dp))
    TrendChart(trend)
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = if (trend.baseline != null) {
            "Solid line with dots: your readings. Dashed line: your baseline, the average of the first half of this cycle. Breaks mean no reading that day."
        } else {
            "Solid line with dots: your readings. Breaks mean no reading that day. Your baseline shows once the first half of this cycle has 3 readings."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    trendSummary(trend)?.let {
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = it, style = MaterialTheme.typography.bodyMedium)
    }
    trend.lastReadingAt?.let { ts ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Last reading: ${
                ts.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
            }",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

@Composable
private fun TrendChart(trend: CycleTrend) {
    LineTrendChart(
        values = trend.values,
        baseline = trend.baseline,
        minPadding = trend.metric.minPadding,
        formatAxis = trend.metric::format,
        xStartLabel = "Day 1",
        xEndLabel = "Day ${trend.values.size}",
        description = chartDescription(trend),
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
) {
    val lineColor = MaterialTheme.colorScheme.primary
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
            // Only neighbouring points with readings are joined, so missing buckets stay as gaps.
            for (i in 1 until values.size) {
                val a = values[i - 1] ?: continue
                val b = values[i] ?: continue
                drawLine(lineColor, Offset(x(i - 1), y(a)), Offset(x(i), y(b)), 2.5.dp.toPx(), StrokeCap.Round)
            }
            values.forEachIndexed { i, v -> if (v != null) drawCircle(lineColor, 3.5.dp.toPx(), Offset(x(i), y(v))) }
        }
    }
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

private val TrendMetric.unit: String
    get() = if (this == TrendMetric.RESTING_HEART_RATE) "bpm" else "°C"

private val TrendMetric.minPadding: Double
    get() = if (this == TrendMetric.RESTING_HEART_RATE) 1.0 else 0.05

private fun TrendMetric.format(value: Double): String = when (this) {
    TrendMetric.RESTING_HEART_RATE -> value.roundToInt().toString()
    TrendMetric.BASAL_TEMPERATURE -> String.format(Locale.getDefault(), "%.1f", value)
    TrendMetric.SKIN_TEMPERATURE -> String.format(Locale.getDefault(), "%+.1f", value)
}

private fun trendSummary(trend: CycleTrend): String? {
    val diff = trend.secondHalfDifference ?: return null
    val name = trend.metric.title.removeSuffix(" change").lowercase(Locale.getDefault())
    val amount = if (trend.metric == TrendMetric.RESTING_HEART_RATE) {
        abs(diff).roundToInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", abs(diff))
    }
    if (amount.all { it == '0' || !it.isDigit() }) return "Your $name was about the same in both halves of this cycle."
    val direction = if (diff > 0) "higher" else "lower"
    return "Your $name averaged $amount ${trend.metric.unit} $direction in the second half of this cycle."
}

private fun chartDescription(trend: CycleTrend): String {
    val days = trend.values.size
    val withReadings = trend.values.count { it != null }
    val shown = trend.values.filterNotNull()
    return buildString {
        append("${trend.metric.title} by cycle day, day 1 to $days. ")
        append("$withReadings days have a reading and ${days - withReadings} have none. ")
        append("Lowest ${trend.metric.format(shown.min())}, highest ${trend.metric.format(shown.max())} ${trend.metric.unit}. ")
        trend.baseline?.let { append("Your baseline is ${trend.metric.format(it)} ${trend.metric.unit}. ") }
        trendSummary(trend)?.let { append(it) }
    }.trim()
}
