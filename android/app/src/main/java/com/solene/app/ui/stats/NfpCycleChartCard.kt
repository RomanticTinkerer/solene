package com.solene.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.solene.app.data.fertility.NfpChartCycle
import com.solene.app.data.fertility.NfpChartData
import com.solene.app.data.fertility.NfpChartDay
import com.solene.app.data.fertility.SecondarySymptom
import com.solene.app.data.fertility.Sympto
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.celsiusToFahrenheit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val ChartHeight = 156.dp
private val DayLabelHeight = 16.dp
private val MarkerRowHeight = 18.dp
private val AxisWidth = 52.dp
private val AxisGap = 4.dp
private val MinDayWidth = 16.dp

private fun monthDayFormat(pattern: String) = DateTimeFormatter.ofPattern(pattern)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NfpCycleChartCard(
    cycles: List<NfpChartCycle>,
    modifier: Modifier = Modifier,
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
) {
    if (cycles.isEmpty()) return
    val cycleKey = cycles.joinToString(",") { it.start.toEpochDay().toString() }
    val defaultIndex = cycles.indexOfLast { cycle -> cycle.days.any { it.temperature != null } }.coerceAtLeast(0)
    var selected by rememberSaveable(cycleKey) { mutableIntStateOf(defaultIndex) }
    val index = selected.coerceIn(0, cycles.lastIndex)
    val cycle = cycles[index].inTemperatureUnit(temperatureUnit)
    val end = cycle.start.plusDays((cycle.dayCount - 1).toLong())
    val monthDay = monthDayFormat(stringResource(R.string.stats_date_month_day))
    val monthDayYear = monthDayFormat(stringResource(R.string.stats_date_month_day_year))
    val startText = if (cycle.start.year == end.year) cycle.start.format(monthDay) else cycle.start.format(monthDayYear)
    val range = stringResource(R.string.stats_chart_range, startText, end.format(monthDayYear), cycle.dayCount)
    val coverline = cycle.coverline
    val finished = end.isBefore(LocalDate.now())
    val shiftLine = when {
        coverline != null -> stringResource(shiftRes(cycle), formatTemp(coverline), temperatureUnit.symbol)
        cycle.days.none { it.temperature != null } -> stringResource(R.string.stats_no_temps_logged)
        else -> stringResource(noShiftRes(cycle, finished), Sympto.MIN_TEMPERATURES)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatsShapeIcon(
                    icon = Icons.Outlined.Thermostat,
                    shape = MaterialShapes.Sunny.toShape(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.stats_chart_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (cycles.size > 1) {
                    FilledTonalIconButton(
                        onClick = { selected = index - 1 },
                        enabled = index > 0,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.stats_previous_cycle))
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = range,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = shiftLine,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (cycles.size > 1) {
                    FilledTonalIconButton(
                        onClick = { selected = index + 1 },
                        enabled = index < cycles.lastIndex,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.stats_next_cycle))
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
            ) {
                NfpChart(
                    cycle = cycle,
                    unit = temperatureUnit,
                    finished = finished,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            }
            if (coverline != null && !cycle.shiftConfirmed) {
                Text(
                    text = stringResource(
                        if (cycle.secondary == SecondarySymptom.CERVIX) R.string.stats_unconfirmed_cervix else R.string.stats_unconfirmed_mucus,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            val legend = legendRes(cycle).map { res ->
                when (res) {
                    R.string.stats_legend_first_high -> stringResource(res, cycle.firstHighMeasurementDay!!)
                    R.string.stats_legend_peak_mucus, R.string.stats_legend_peak_cervix -> stringResource(res, cycle.peakDay!!)
                    else -> stringResource(res)
                }
            }
            if (legend.isNotEmpty()) {
                Text(
                    text = legend.joinToString(" "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NfpChart(
    cycle: NfpChartCycle,
    unit: TemperatureUnit,
    finished: Boolean,
    modifier: Modifier = Modifier,
) {
    if (cycle.days.isEmpty()) return
    val temps = cycle.days.mapNotNull { it.temperature }
    val (low, high) = temperatureBounds(temps, cycle.coverline)
    val ticks = temperatureTicks(low, high)
    val description = chartDescription(chartSpeech(cycle, unit, stringResource(R.string.stats_date_spoken), finished))
    val emptyPlot = stringResource(R.string.stats_chart_empty_plot)
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val coverStyle = axisStyle.copy(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
    val lineColor = MaterialTheme.colorScheme.primary
    val coverColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val fhmColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val peakColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)
    val excludedColor = MaterialTheme.colorScheme.outline
    val plotBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val fertileColor = MaterialTheme.colorScheme.tertiary
    val infertileColor = MaterialTheme.colorScheme.outline
    val lhColor = MaterialTheme.colorScheme.secondary
    val rows = chartRowRes(cycle).map { stringResource(it) }
    // Each cycle opens at its newest day: the scroll stops at the end once the chart is laid out.
    val scroll = rememberSaveable(cycle.start, saver = ScrollState.Saver) { ScrollState(Int.MAX_VALUE) }

    // Wide enough for its longest label, also with large text.
    val axisWidth = with(LocalDensity.current) {
        maxOf(AxisWidth, rows.maxOf { measurer.measure(it, axisStyle).size.width }.toDp() + AxisGap)
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val plotWidth = chartPlotWidth(maxWidth, cycle.dayCount, axisWidth)
        val totalHeight = ChartHeight + DayLabelHeight + MarkerRowHeight * rows.size
        val scrolls = plotWidth > maxWidth - axisWidth
        Column {
            Row(Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .width(axisWidth)
                        .height(totalHeight)
                        .clearAndSetSemantics {},
                ) {
                    val chartPx = ChartHeight.toPx()
                    val labelPx = DayLabelHeight.toPx()
                    val rowPx = MarkerRowHeight.toPx()
                    fun y(value: Double): Float = yOnChart(value, low, high, chartPx, 12.dp.toPx())
                    if (temps.isNotEmpty()) {
                        ticks.forEach { tick ->
                            drawAxisLabel(measurer, formatTemp(tick), axisStyle, y(tick))
                        }
                        cycle.coverline?.let { cover ->
                            val coverY = y(cover)
                            val crowded = ticks.any { abs(y(it) - coverY) < 14.dp.toPx() }
                            if (!crowded) drawAxisLabel(measurer, formatTemp(cover), coverStyle, coverY)
                        }
                    }
                    rows.forEachIndexed { row, label ->
                        val center = chartPx + labelPx + rowPx * (row + 0.5f)
                        drawAxisLabel(measurer, label, axisStyle, center)
                    }
                }
                Column(Modifier.weight(1f).horizontalScroll(scroll)) {
                    Canvas(
                        modifier = Modifier
                            .width(plotWidth)
                            .height(totalHeight)
                            .semantics { contentDescription = description },
                    ) {
                        val chartPx = ChartHeight.toPx()
                        val labelPx = DayLabelHeight.toPx()
                        val rowPx = MarkerRowHeight.toPx()
                        val slot = size.width / cycle.days.size
                        val inset = 12.dp.toPx()
                        fun x(day: Int) = slot * (day - 0.5f)
                        fun y(value: Double) = yOnChart(value, low, high, chartPx, inset)

                        cycle.firstHighMeasurementDay?.let { day ->
                            drawRect(fhmColor, Offset(slot * (day - 1), 0f), Size(slot, size.height))
                        }
                        cycle.peakDay?.let { day ->
                            drawRect(peakColor, Offset(slot * (day - 1), 0f), Size(slot, size.height))
                        }
                        val coverline = cycle.coverline
                        if (temps.isEmpty()) {
                            val message = measurer.measure(emptyPlot, axisStyle)
                            drawText(
                                message,
                                topLeft = Offset((size.width - message.size.width) / 2f, (chartPx - message.size.height) / 2f),
                            )
                        } else {
                            ticks.forEach { tick ->
                                val onCover = coverline != null && abs(tick - coverline) < 0.03
                                if (!onCover) {
                                    drawLine(gridColor, Offset(0f, y(tick)), Offset(size.width, y(tick)), 1.dp.toPx())
                                }
                            }
                            drawLine(gridColor, Offset(0f, chartPx), Offset(size.width, chartPx), 1.dp.toPx())
                            coverline?.let { cover ->
                                drawLine(
                                    color = coverColor,
                                    start = Offset(0f, y(cover)),
                                    end = Offset(size.width, y(cover)),
                                    strokeWidth = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())),
                                )
                            }
                            val dot = 4.dp.toPx()
                            NfpChartData.validTemperatureRuns(cycle.days).forEach { run ->
                                for (i in 1 until run.size) {
                                    val a = run[i - 1]
                                    val b = run[i]
                                    drawLine(
                                        lineColor,
                                        Offset(x(a.cycleDay), y(a.temperature!!)),
                                        Offset(x(b.cycleDay), y(b.temperature!!)),
                                        2.5.dp.toPx(),
                                        StrokeCap.Round,
                                    )
                                }
                                run.forEach { day ->
                                    drawCircle(lineColor, dot, Offset(x(day.cycleDay), y(day.temperature!!)))
                                }
                            }
                            cycle.days.forEach { day ->
                                val temp = day.temperature
                                if (temp != null && day.temperatureExcluded) {
                                    val center = Offset(x(day.cycleDay), y(temp))
                                    drawCircle(plotBackground, dot, center)
                                    drawCircle(excludedColor, dot, center, style = Stroke(2.dp.toPx()))
                                }
                            }
                        }

                        val showEveryDay = slot >= 28.dp.toPx()
                        cycle.days.forEach { day ->
                            // The number right before the last day would run into it.
                            val show = showEveryDay || day.cycleDay == 1 || day.cycleDay == cycle.dayCount ||
                                (day.cycleDay % 5 == 0 && day.cycleDay != cycle.dayCount - 1)
                            if (!show) return@forEach
                            val layout = measurer.measure(day.cycleDay.toString(), axisStyle)
                            drawText(
                                layout,
                                topLeft = Offset(
                                    (x(day.cycleDay) - layout.size.width / 2f).coerceAtMost(size.width - layout.size.width),
                                    chartPx + (labelPx - layout.size.height) / 2f,
                                ),
                            )
                        }

                        cycle.days.forEach { day ->
                            val cx = x(day.cycleDay)
                            day.bleeding?.let { bleeding ->
                                val barW = (slot * 0.42f).coerceIn(3.dp.toPx(), 8.dp.toPx())
                                val fraction = when (bleeding) {
                                    BleedingIntensity.SPOTTING -> 0.35f
                                    BleedingIntensity.LIGHT -> 0.55f
                                    BleedingIntensity.MEDIUM -> 0.78f
                                    BleedingIntensity.HEAVY -> 1f
                                }
                                val barH = (rowPx - 2.dp.toPx()) * fraction
                                val top = chartPx + labelPx + rowPx - barH - 1.dp.toPx()
                                drawRoundRect(
                                    color = lineColor.copy(alpha = bleedingBarAlpha(bleeding)),
                                    topLeft = Offset(cx - barW / 2f, top),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                                )
                            }
                            val score = signScore(day, cycle.secondary)
                            if (score > 0) {
                                val cy = chartPx + labelPx + rowPx * 1.5f
                                val radius = if (score >= 3) 5.dp.toPx() else 3.5.dp.toPx()
                                if (score == 1) {
                                    drawCircle(infertileColor, radius, Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
                                } else {
                                    drawCircle(fertileColor.copy(alpha = if (score == 2) 0.7f else 1f), radius, Offset(cx, cy))
                                }
                            }
                            if (day.ovulationTest == TestResult.POSITIVE) {
                                val cy = chartPx + labelPx + rowPx * 2.5f
                                val arm = 3.5.dp.toPx()
                                drawLine(lhColor, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.5.dp.toPx(), StrokeCap.Round)
                                drawLine(lhColor, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.5.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }
            }
            if (scrolls) {
                Text(
                    text = stringResource(R.string.stats_chart_swipe),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = axisWidth, top = 4.dp),
                )
            }
        }
    }
}

internal fun chartPlotWidth(maxWidth: Dp, dayCount: Int, axisWidth: Dp = AxisWidth): Dp {
    val available = maxWidth - axisWidth
    return maxOf(available, MinDayWidth * dayCount.coerceAtLeast(1))
}

/** Heavier bleeding is darker. Capped so a new intensity can't push the colour past opaque. */
internal fun bleedingBarAlpha(bleeding: BleedingIntensity): Float =
    (0.45f + 0.18f * bleeding.ordinal).coerceIn(0f, 1f)

internal fun chartRowRes(cycle: NfpChartCycle): List<Int> = buildList {
    add(R.string.stats_chart_bleed)
    add(if (cycle.secondary == SecondarySymptom.CERVIX) R.string.stats_chart_cervix else R.string.stats_chart_mucus)
    if (cycle.days.any { it.ovulationTest == TestResult.POSITIVE }) add(R.string.stats_chart_lh)
}

/** The legend lines for what [cycle]'s chart draws, nothing it doesn't. */
internal fun legendRes(cycle: NfpChartCycle): List<Int> = buildList {
    if (cycle.coverline != null) add(R.string.stats_legend_coverline)
    if (cycle.days.any { it.temperature != null && !it.temperatureExcluded }) add(R.string.stats_legend_temps)
    if (cycle.days.any { it.temperatureExcluded }) add(R.string.stats_legend_left_out)
    if (cycle.firstHighMeasurementDay != null) add(R.string.stats_legend_first_high)
    if (cycle.peakDay != null) {
        add(if (cycle.secondary == SecondarySymptom.CERVIX) R.string.stats_legend_peak_cervix else R.string.stats_legend_peak_mucus)
    }
    if (cycle.days.any { it.bleeding != null }) add(R.string.stats_legend_bleed)
    if (cycle.days.any { signScore(it, cycle.secondary) > 0 }) {
        add(if (cycle.secondary == SecondarySymptom.CERVIX) R.string.stats_legend_cervix else R.string.stats_legend_mucus)
    }
    if (cycle.days.any { it.ovulationTest == TestResult.POSITIVE }) add(R.string.stats_legend_lh)
}

/** 0 nothing logged, 1 infertile sign, 2 fertile, 3 peak-quality mucus or an open or soft cervix. */
internal fun signScore(day: NfpChartDay, secondary: SecondarySymptom): Int = when (secondary) {
    SecondarySymptom.MUCUS -> when (day.mucus?.nfpValue) {
        null -> 0
        in 0..1 -> 1
        2 -> 2
        else -> 3
    }
    SecondarySymptom.CERVIX -> {
        val cervix = day.cervix
        when {
            cervix == null || cervix.isEmpty() -> 0
            (cervix.opening != null && cervix.opening != CervixOpening.CLOSED) ||
                (cervix.firmness != null && cervix.firmness != CervixFirmness.FIRM) -> 3
            else -> 1
        }
    }
}

private fun DrawScope.drawAxisLabel(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    centerY: Float,
) {
    val layout = measurer.measure(text, style)
    val x = (size.width - layout.size.width - AxisGap.toPx()).coerceAtLeast(0f)
    drawText(layout, topLeft = Offset(x, centerY - layout.size.height / 2f))
}

internal fun yOnChart(value: Double, low: Double, high: Double, chartPx: Float, inset: Float): Float {
    val span = (high - low).takeIf { it > 0.001 } ?: 1.0
    val h = (chartPx - 2 * inset).coerceAtLeast(1f)
    return inset + (h * (1 - (value - low) / span)).toFloat()
}

internal fun temperatureBounds(values: List<Double>, coverline: Double?): Pair<Double, Double> {
    if (values.isEmpty() && coverline == null) return 36.2 to 37.0
    val all = if (coverline == null) values else values + coverline
    val minV = all.min()
    val maxV = all.max()
    val pad = ((maxV - minV) * 0.15).coerceAtLeast(0.1)
    var low = floorTenth(minV - pad)
    var high = ceilTenth(maxV + pad)
    if (high - low < 0.4) {
        val mid = (minV + maxV) / 2.0
        low = floorTenth(mid - 0.2)
        high = ceilTenth(mid + 0.2)
    }
    if (high <= low) high = low + 0.4
    return low to high
}

private fun floorTenth(value: Double) = floor(value * 10 + 1e-6) / 10.0

private fun ceilTenth(value: Double) = ceil(value * 10 - 1e-6) / 10.0

internal fun temperatureTicks(low: Double, high: Double): List<Double> {
    val span = high - low
    val step = when {
        span <= 0.55 -> 0.1
        span <= 1.2 -> 0.2
        else -> 0.5
    }
    val first = ceil(low / step - 1e-9).toInt()
    val last = floor(high / step + 1e-9).toInt()
    if (first > last) return listOf(low, high)
    return (first..last).map { (it * step * 100).roundToInt() / 100.0 }
}

internal fun formatTemp(value: Double): String {
    val hundredths = (value * 100).roundToInt()
    val pattern = if (hundredths % 10 == 0) "%.1f" else "%.2f"
    return pattern.format(Locale.getDefault(), value)
}

internal fun NfpChartCycle.inTemperatureUnit(unit: TemperatureUnit): NfpChartCycle {
    if (unit == TemperatureUnit.CELSIUS) return this
    return copy(
        coverline = coverline?.let(::celsiusToFahrenheit),
        days = days.map { day -> day.copy(temperature = day.temperature?.let(::celsiusToFahrenheit)) },
    )
}

internal data class ChartSpeech(
    val started: String,
    val dayCount: Int,
    val low: String?,
    val high: String?,
    val symbol: String,
    val excluded: Int,
    val coverline: String?,
    val firstHigh: Int?,
    val peak: Int?,
    val shiftRes: Int = R.string.stats_chart_shift,
    val noShiftRes: Int = R.string.stats_chart_no_shift,
)

/** How a rise is worded, on screen or [spoken]. An unconfirmed one says which sign doesn't back it up. */
internal fun shiftRes(cycle: NfpChartCycle, spoken: Boolean = false): Int = when {
    cycle.shiftConfirmed -> if (spoken) R.string.stats_chart_shift else R.string.stats_coverline
    cycle.secondary == SecondarySymptom.CERVIX ->
        if (spoken) R.string.stats_chart_shift_unconfirmed_cervix else R.string.stats_coverline_unconfirmed_cervix
    else -> if (spoken) R.string.stats_chart_shift_unconfirmed_mucus else R.string.stats_coverline_unconfirmed_mucus
}

/**
 * Why a cycle with temperatures has no rise, on screen or [spoken]. A finished one with fewer usable
 * temperatures than the rule needs says so, because then no rise could ever be found.
 */
internal fun noShiftRes(cycle: NfpChartCycle, finished: Boolean, spoken: Boolean = false): Int = when {
    !finished -> if (spoken) R.string.stats_chart_no_shift_yet else R.string.stats_no_shift_yet
    cycle.days.count { it.temperature != null && !it.temperatureExcluded } < Sympto.MIN_TEMPERATURES ->
        if (spoken) R.string.stats_chart_too_few_temps else R.string.stats_too_few_temps
    else -> if (spoken) R.string.stats_chart_no_shift else R.string.stats_no_shift
}

internal fun chartSpeech(
    cycle: NfpChartCycle,
    unit: TemperatureUnit = TemperatureUnit.CELSIUS,
    datePattern: String = "MMMM d, yyyy",
    finished: Boolean = false,
): ChartSpeech {
    val started = cycle.start.format(DateTimeFormatter.ofPattern(datePattern))
    val temps = cycle.days.mapNotNull { it.temperature }
    if (temps.isEmpty()) {
        return ChartSpeech(started, cycle.dayCount, null, null, unit.symbol, 0, null, null, null)
    }
    return ChartSpeech(
        started = started,
        dayCount = cycle.dayCount,
        low = formatTemp(temps.min()),
        high = formatTemp(temps.max()),
        symbol = unit.symbol,
        excluded = cycle.days.count { it.temperatureExcluded },
        coverline = cycle.coverline?.let(::formatTemp),
        firstHigh = cycle.firstHighMeasurementDay,
        peak = cycle.peakDay,
        shiftRes = shiftRes(cycle, spoken = true),
        noShiftRes = noShiftRes(cycle, finished, spoken = true),
    )
}

@Composable
private fun chartDescription(speech: ChartSpeech): String {
    if (speech.low == null || speech.high == null) {
        return stringResource(R.string.stats_chart_spoken_empty, speech.started, speech.dayCount)
    }
    val range = if (speech.low == speech.high) {
        stringResource(R.string.stats_chart_temp_one, speech.low, speech.symbol)
    } else {
        stringResource(R.string.stats_chart_temp_range, speech.low, speech.high, speech.symbol)
    }
    val excluded = if (speech.excluded == 0) {
        ""
    } else {
        pluralStringResource(R.plurals.stats_chart_excluded, speech.excluded, speech.excluded)
    }
    val shift = if (speech.coverline != null) {
        stringResource(speech.shiftRes, speech.coverline, speech.symbol) +
            (speech.firstHigh?.let { stringResource(R.string.stats_chart_first_high, it) } ?: "") +
            (speech.peak?.let { stringResource(R.string.stats_chart_peak, it) } ?: "")
    } else {
        stringResource(speech.noShiftRes, Sympto.MIN_TEMPERATURES)
    }
    return stringResource(R.string.stats_chart_spoken, speech.started, speech.dayCount, range, excluded, shift)
}
