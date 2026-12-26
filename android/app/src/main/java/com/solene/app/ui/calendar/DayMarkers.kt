@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.solene.app.ui.calendar

import androidx.annotation.StringRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solene.app.ui.components.FitText

internal enum class DayMarkerKind {
    PERIOD,
    /** Bleeding that isn't part of a period: spotting, or a day she left out. */
    BLEEDING,
    PREDICTED_PERIOD,
    ESTIMATED_OVULATION,
    FERTILE,
    PLAIN,
}

private val BleedingRingWidth = 1.5.dp

private val ExpressivePressSpring = spring<Float>(
    dampingRatio = 0.6f,
    stiffness = Spring.StiffnessMediumLow,
)

@Composable
internal fun CalendarDayCell(
    day: Int,
    isToday: Boolean,
    isPeriod: Boolean,
    isBleeding: Boolean,
    hasOtherData: Boolean,
    isPredicted: Boolean,
    isFertile: Boolean,
    isOvulation: Boolean,
    weekLabel: String?,
    phase: Int?,
    inRange: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val kind = when {
        isPeriod -> DayMarkerKind.PERIOD
        isBleeding -> DayMarkerKind.BLEEDING
        isPredicted -> DayMarkerKind.PREDICTED_PERIOD
        isOvulation -> DayMarkerKind.ESTIMATED_OVULATION
        isFertile -> DayMarkerKind.FERTILE
        else -> DayMarkerKind.PLAIN
    }

    val accessibilityLabel = buildString {
        append(stringResource(R.string.calendar_day, day))
        if (isToday) append(stringResource(R.string.calendar_day_today))
        when (kind) {
            DayMarkerKind.PERIOD -> append(stringResource(R.string.calendar_day_period))
            DayMarkerKind.BLEEDING -> append(stringResource(R.string.calendar_day_bleeding))
            DayMarkerKind.PREDICTED_PERIOD -> append(stringResource(R.string.calendar_day_predicted))
            DayMarkerKind.ESTIMATED_OVULATION -> append(stringResource(R.string.calendar_day_ovulation))
            DayMarkerKind.FERTILE -> append(stringResource(R.string.calendar_day_fertile))
            DayMarkerKind.PLAIN -> Unit
        }
        if (hasOtherData) append(stringResource(R.string.calendar_day_logged))
        if (weekLabel != null) append(stringResource(R.string.calendar_day_extra, weekLabel))
        if (inRange) append(stringResource(R.string.calendar_day_selected))
    }
    val phaseDescription = phase?.let { stringResource(phaseLabel(it)) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DayMarkerBox(
            day = day,
            kind = kind,
            isToday = isToday,
            hasOtherData = hasOtherData,
            weekLabel = weekLabel,
            phase = phase,
            phaseDescription = phaseDescription,
            inRange = inRange,
            accessibilityLabel = accessibilityLabel,
            onClick = onClick,
        )
        // Reserve the underline space so calendar rows stay aligned.
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .fillMaxWidth(0.55f)
                .height(3.dp)
                .background(phase?.let { phaseColor(it) } ?: Color.Transparent, CircleShape),
        )
    }
}

@Composable
private fun DayMarkerBox(
    day: Int,
    kind: DayMarkerKind,
    isToday: Boolean,
    hasOtherData: Boolean,
    weekLabel: String?,
    phase: Int?,
    phaseDescription: String?,
    inRange: Boolean,
    accessibilityLabel: String,
    onClick: (() -> Unit)?,
) {
    val periodShape = MaterialShapes.Cookie9Sided.toShape()
    val fertileShape = MaterialShapes.Sunny.toShape()
    val ovulationShape = MaterialShapes.SoftBurst.toShape()

    val colors = MaterialTheme.colorScheme
    val markerShape: Shape = when (kind) {
        DayMarkerKind.PERIOD, DayMarkerKind.PREDICTED_PERIOD -> periodShape
        DayMarkerKind.ESTIMATED_OVULATION -> ovulationShape
        DayMarkerKind.FERTILE -> fertileShape
        DayMarkerKind.BLEEDING, DayMarkerKind.PLAIN -> CircleShape
    }

    val fillColor = when (kind) {
        DayMarkerKind.PERIOD -> colors.error
        DayMarkerKind.PREDICTED_PERIOD -> colors.errorContainer.copy(alpha = 0.42f)
        DayMarkerKind.ESTIMATED_OVULATION -> colors.tertiary
        DayMarkerKind.FERTILE -> colors.secondaryContainer
        DayMarkerKind.BLEEDING, DayMarkerKind.PLAIN -> Color.Transparent
    }

    val textColor = when (kind) {
        DayMarkerKind.PERIOD -> colors.onError
        DayMarkerKind.PREDICTED_PERIOD -> colors.onSurface
        DayMarkerKind.ESTIMATED_OVULATION -> colors.onTertiary
        DayMarkerKind.FERTILE -> colors.onSecondaryContainer
        DayMarkerKind.BLEEDING -> colors.error
        DayMarkerKind.PLAIN -> if (isToday) colors.primary else colors.onSurface
    }

    val dotColor = when (kind) {
        DayMarkerKind.ESTIMATED_OVULATION -> colors.onTertiary
        DayMarkerKind.FERTILE -> colors.onSecondaryContainer
        else -> colors.primary
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.96f else 1f,
        animationSpec = ExpressivePressSpring,
        label = "calendar_day_press",
    )

    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    val semanticsModifier = Modifier.semantics {
        contentDescription = accessibilityLabel
        if (phaseDescription != null) stateDescription = phaseDescription
        if (inRange) selected = true
    }

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (inRange) colors.primaryContainer else Color.Transparent)
            .then(clickModifier)
            .then(semanticsModifier)
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Inner marker shape leaves a thin gap when Today also frames the day with a ring.
        val innerInset = if (isToday && kind != DayMarkerKind.PLAIN) 3.dp else 1.dp
        val dashedColor = colors.error
        val strokeWidthPx = 2.dp

        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(innerInset)
                .then(
                    when (kind) {
                        DayMarkerKind.PREDICTED_PERIOD -> Modifier.dashedShapeOutline(markerShape, dashedColor, strokeWidthPx)
                        // A plain red ring: red like a period, but no filled shape like one.
                        DayMarkerKind.BLEEDING -> Modifier.border(BleedingRingWidth, colors.error, markerShape)
                        else -> Modifier
                    },
                )
                .background(fillColor, markerShape),
        )

        if (isToday) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.5.dp, colors.primary, CircleShape),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val dimFuture = onClick == null && kind == DayMarkerKind.PLAIN
            FitText(
                text = "$day",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false),
                fontWeight = if (isToday || kind != DayMarkerKind.PLAIN) FontWeight.Bold else FontWeight.Medium,
                color = if (dimFuture) textColor.copy(alpha = 0.45f) else textColor,
            )
            if (weekLabel != null) {
                FitText(
                    text = weekLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = if (kind == DayMarkerKind.PLAIN) colors.primary else textColor,
                    minFontSize = 6.sp,
                )
            }
        }

        if (hasOtherData) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isToday) 4.dp else 3.dp)
                    .size(4.5.dp)
                    .background(dotColor, CircleShape),
            )
        }
    }
}

private fun Modifier.dashedShapeOutline(
    shape: Shape,
    color: Color,
    strokeWidth: Dp,
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    if (outline is Outline.Generic) {
        val strokePx = strokeWidth.toPx()
        drawPath(
            path = outline.path,
            color = color,
            style = Stroke(
                width = strokePx,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.2f, strokePx * 1.6f), 0f),
            ),
        )
    }
}

/** What the line under a day says. 2 also covers days the rules just can't rule out. */
@StringRes
private fun phaseLabel(phase: Int): Int = when (phase) {
    1 -> R.string.calendar_before_fertile
    2 -> R.string.calendar_possibly_fertile
    else -> R.string.calendar_after_ovulation
}

/** Underline tint for a rule phase; the legend and cell state description carry the meaning too. */
@Composable
internal fun phaseColor(phase: Int): Color = when (phase) {
    1 -> MaterialTheme.colorScheme.secondary
    2 -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.tertiary
}

/** Only lists what [state] can put on the calendar right now, so no fertile days while pregnant or on the pill. */
@Composable
internal fun CalendarLegend(state: CalendarUiState) {
    val colors = MaterialTheme.colorScheme
    val periodShape = MaterialShapes.Cookie9Sided.toShape()
    val fertileShape = MaterialShapes.Sunny.toShape()
    val ovulationShape = MaterialShapes.SoftBurst.toShape()

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.periodDays.isNotEmpty()) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_period)) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(colors.error, periodShape),
                )
            }
        }
        if ((state.bleedingDays - state.periodDays).isNotEmpty()) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_bleeding)) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .border(BleedingRingWidth, colors.error, CircleShape),
                )
            }
        }
        if (state.predictedBleedingDays.isNotEmpty()) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_predicted)) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .dashedShapeOutline(periodShape, colors.error, 1.5.dp)
                        .background(colors.errorContainer.copy(alpha = 0.42f), periodShape),
                )
            }
        }
        if (state.fertileDays.isNotEmpty()) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_fertile)) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(colors.secondaryContainer, fertileShape),
                )
            }
        }
        if (state.estimatedOvulationDay != null) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_ovulation)) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(colors.tertiary, ovulationShape),
                )
            }
        }
        ShapeLegendItem(label = stringResource(R.string.calendar_legend_today)) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .border(2.5.dp, colors.primary, CircleShape),
            )
        }
        if ((state.loggedDays - state.bleedingDays).isNotEmpty()) {
            ShapeLegendItem(label = stringResource(R.string.calendar_legend_logged)) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(colors.primary, CircleShape),
                )
            }
        }
        for (phase in state.phaseDays.values.distinct().sorted()) {
            ShapeLegendItem(label = stringResource(phaseLabel(phase))) {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 3.dp)
                        .background(phaseColor(phase), CircleShape),
                )
            }
        }
        if (state.pregnancyWeekLabels.isNotEmpty()) {
            Text(
                text = stringResource(R.string.calendar_legend_week),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ShapeLegendItem(
    label: String,
    swatch: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            swatch()
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
