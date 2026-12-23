package com.solene.app.ui.components

import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import com.solene.app.ui.theme.shapeColors
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Reusable M3 Expressive component wrappers for Solene.
 *
 * Provides the app's five-size button scale and shared expressive
 * component patterns used across multiple screens.
 */

// ─── Five-Size Button Scale ──────────────────────────────────────────

/** Labels wrap instead of clipping on big font sizes, so keep the lines centred like the single-line label. */
@Composable
private fun RowScope.CenteredLabel(content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(textAlign = TextAlign.Center)) {
        content()
    }
}

/**
 * XSmall button — icon-only actions (edit, delete, favorite).
 */
@Composable
fun SoleneButtonXSmall(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 28.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        content = { CenteredLabel(content) },
    )
}

/**
 * Small button — secondary actions in cards.
 */
@Composable
fun SoleneButtonSmall(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 34.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        content = { CenteredLabel(content) },
    )
}

/**
 * Medium button — standard actions ("Add Data", "Save").
 */
@Composable
fun SoleneButtonMedium(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 42.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        content = { CenteredLabel(content) },
    )
}

/**
 * Large button — primary CTA ("Log Today").
 */
@Composable
fun SoleneButtonLarge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
        content = { CenteredLabel(content) },
    )
}

/**
 * XLarge button, the hero action on the home screen. A primary pill with a springy press.
 */
@Composable
fun SoleneButtonXLarge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier
            .springyPress(interaction)
            .heightIn(min = 72.dp)
            .fillMaxWidth(),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp, pressedElevation = 1.dp),
        interactionSource = interaction,
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 18.dp),
        content = { CenteredLabel(content) },
    )
}

// ─── Wavy Progress Hero ──────────────────────────────────────────────

/** Large hero [WavyProgressRing] with the cycle day in the middle. [totalDays] is null when no length is known. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CycleProgressRing(
    progress: Float,
    cycleDayNumber: Int,
    totalDays: Int?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    textColor: Color = MaterialTheme.colorScheme.primary,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    WavyProgressRing(
        progress = progress,
        modifier = modifier.size(200.dp),
        color = color,
        trackColor = trackColor,
    ) {
        // Center content: the square that fits inside the ring, so big font sizes shrink instead of spilling.
        Column(
            modifier = Modifier.fillMaxSize(0.62f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            FitText(
                text = stringResource(R.string.components_day),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
            )
            FitText(
                text = "$cycleDayNumber",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, lineHeight = 76.sp),
                modifier = Modifier.weight(1f, fill = false),
                fontWeight = FontWeight.ExtraBold,
                color = textColor,
            )
            totalDays?.let {
                FitText(
                    text = stringResource(R.string.components_of_total, it),
                    style = MaterialTheme.typography.labelLarge,
                    color = labelColor,
                )
            }
        }
    }
}

/**
 * A plain circular track with a sine wave drawn on top for [progress], moving along the
 * arc one wavelength per second and holding still when animations are off. [content]
 * sits centred inside. [stateDescription] replaces the percentage screen readers announce.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WavyProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    stateDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        val clamped = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        val shown by animateFloatAsState(clamped, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "ringProgress")
        val phase = if (animationsEnabled()) {
            rememberInfiniteTransition(label = "ringWave").animateFloat(
                initialValue = 0f,
                targetValue = (2 * PI).toFloat(),
                animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
                label = "ringWavePhase",
            )
        } else {
            null
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .progressSemantics(clamped)
                .then(if (stateDescription != null) Modifier.semantics { this.stateDescription = stateDescription } else Modifier),
        ) {
            val strokeWidth = RING_STROKE.toPx()
            val amplitude = RING_AMPLITUDE.toPx()
            val radius = size.minDimension / 2 - strokeWidth / 2 - amplitude
            drawCircle(trackColor, radius, style = Stroke(strokeWidth))
            val points = wavyArcPoints(center, radius, amplitude, shown, phase?.value ?: 0f, RING_WAVES, 360f / RING_WAVES)
            if (points.size >= 2) {
                val path = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                    if (shown >= 1f) close()
                }
                drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        content()
    }
}

private val RING_STROKE = 9.dp
private val RING_AMPLITUDE = 3.dp
private const val RING_WAVES = 16 // whole number, so a full ring has no seam at 12 o'clock

/**
 * Points of a wave that follows a circle: radius + amplitude * sin(waves * angle - phase),
 * starting at 12 o'clock and going clockwise by progress * 360 degrees, but never less
 * than [minSweepDegrees] so a short arc still shows a wave. Raising [phase] moves the wave forward.
 */
internal fun wavyArcPoints(
    center: Offset,
    radius: Float,
    amplitude: Float,
    progress: Float,
    phase: Float,
    waves: Int,
    minSweepDegrees: Float,
): List<Offset> {
    if (progress.isNaN() || progress <= 0f) return emptyList()
    val sweep = (progress.coerceIn(0f, 1f) * 360f).coerceIn(minSweepDegrees, 360f)
    val steps = ceil(sweep).toInt().coerceAtLeast(2)
    return List(steps + 1) { i ->
        val angle = Math.toRadians(sweep * i / steps.toDouble())
        val r = radius + amplitude * sin(waves * angle - phase)
        Offset(center.x + (r * sin(angle)).toFloat(), center.y - (r * cos(angle)).toFloat())
    }
}

// ─── Moving waves ───────────────────────────────────────────────────
// The library's determinate default flattens the wave below 10% and above 95%,
// so bars looked plain there. These keep a full wave up to the end and move one
// wavelength per second (the library's own speed), holding still when animations are off.
// The wave grows in over the first 10%: a full wave on a very short arc draws a blob.
private val waveAmplitude: (Float) -> Float = { progress -> (progress / 0.1f).coerceIn(0f, 1f) }

/** False when the system "remove animations" setting is on (animator duration scale 0). */
@Composable
fun animationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoleneLinearWave(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
) {
    val wavelength = WavyProgressIndicatorDefaults.LinearDeterminateWavelength
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        amplitude = waveAmplitude,
        wavelength = wavelength,
        waveSpeed = if (animationsEnabled()) wavelength else 0.dp,
    )
}

// ─── Indeterminate Wavy Loader ──────────────────────────────────────

/**
 * Indeterminate wavy progress indicator for loading states.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoleneWavyLoader(
    modifier: Modifier = Modifier,
) {
    CircularWavyProgressIndicator(
        modifier = modifier.size(48.dp),
        color = MaterialTheme.colorScheme.tertiary,
    )
}

// ─── Split Button Wrapper ────────────────────────────────────────────

/**
 * Expressive SplitButton for settings and multi-action items.
 *
 * @param leadingText Text for the primary action
 * @param onLeadingClick Primary action callback
 * @param expanded Whether the trailing dropdown is expanded
 * @param onTrailingClick Toggle for the trailing dropdown
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoleneSplitButton(
    leadingText: String,
    onLeadingClick: () -> Unit,
    expanded: Boolean,
    onTrailingClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SplitButtonLayout(
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onLeadingClick,
            ) {
                Text(
                    text = leadingText,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = expanded,
                onCheckedChange = { onTrailingClick() },
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = stringResource(R.string.components_expand),
                )
            }
        },
        modifier = modifier,
    )
}

// ─── Info Card ───────────────────────────────────────────────────────

/**
 * Reusable info card with M3 surface container styling.
 */
@Composable
fun SoleneInfoCard(
    title: String,
    value: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ─── Stat Row ────────────────────────────────────────────────────────

/**
 * Horizontal stat display for the Stats screen.
 */
@Composable
fun StatRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

// ─── Date Picker Dialog ──────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoleneDatePickerDialog(
    initialDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String? = null,
    title: String? = null,
    /** Days that can be picked, all of them when null. */
    allowed: ClosedRange<LocalDate>? = null,
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
        selectableDates = if (allowed == null) {
            DatePickerDefaults.AllDates
        } else {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() in allowed
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                datePickerState.selectedDateMillis?.let { millis ->
                    val date = Instant.ofEpochMilli(millis)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    onDateSelected(date)
                }
            }) { Text(confirmLabel ?: stringResource(R.string.components_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.components_cancel)) }
        },
    ) {
        if (title == null) {
            DatePicker(state = datePickerState)
        } else {
            DatePicker(
                state = datePickerState,
                title = { Text(title, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            )
        }
    }
}

// ─── Shrink-to-fit text ──────────────────────────────────────────────

/** Next font size (sp) to try after an overflow: 90% of [current], never below [floor]. */
internal fun shrinkFontSize(current: Float, floor: Float): Float = maxOf(floor, current * 0.9f)

/**
 * Text that steps its font size down until it fits its box, stopping at [minFontSize]
 * and ellipsizing past that. For big numbers and labels inside fixed shapes, so large
 * system font sizes can't spill them out. It stays hidden until it settles, so no
 * oversized frame flashes.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
    minFontSize: TextUnit = 8.sp,
) {
    val baseSize = if (style.fontSize.isSp) style.fontSize.value else 14f
    val fontScale = LocalDensity.current.fontScale
    // Keyed on length, not text, so a ticking clock or counter doesn't restart the fit every update.
    var size by remember(text.length, style, fontScale) { mutableFloatStateOf(baseSize) }
    var settled by remember(text.length, style, fontScale) { mutableStateOf(false) }
    val ratio = size / baseSize
    Text(
        text = text,
        modifier = modifier.drawWithContent { if (settled) drawContent() },
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        style = style.copy(
            fontSize = size.sp,
            lineHeight = if (style.lineHeight.isSp) (style.lineHeight.value * ratio).sp else style.lineHeight,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && size > minFontSize.value) {
                size = shrinkFontSize(size, minFontSize.value)
            } else {
                settled = true
            }
        },
    )
}

/**
 * Label for a Material SegmentedButton. The button measures its label at the full
 * segment width and then puts the checkmark slot next to it, so a long word spills
 * past the edge or breaks mid-word. This takes the slot off first, then shrinks the
 * text until it fits on one line.
 */
@Composable
fun SegmentedLabel(text: String, style: TextStyle = LocalTextStyle.current) {
    FitText(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        modifier = Modifier.layout { measurable, constraints ->
            // Checkmark size plus Material's 8dp gap before the label.
            val slot = (SegmentedButtonDefaults.IconSize + 8.dp).roundToPx()
            val maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - slot).coerceAtLeast(0) else constraints.maxWidth
            val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = maxWidth))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        },
    )
}

// ─── Expressive kit ──────────────────────────────────────────────────
// Shared pieces for bold, shape-rich screens. Colours always come from
// MaterialTheme.colorScheme so every colour preset carries through.

/** Card corner radius used across the app. */
val ExpressiveCardShape = RoundedCornerShape(28.dp)

private val PressSpring = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

/**
 * Scales the element down a little while [interactionSource] is pressed, then springs back.
 * Pass the same source to the clickable (Card, Button, clickable) so the press is seen.
 */
fun Modifier.springyPress(interactionSource: InteractionSource, pressedScale: Float = 0.96f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, PressSpring, label = "springyPress")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Tonal icon badge clipped to a MaterialShapes shape, e.g. `MaterialShapes.Sunny.toShape()`. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShapeIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = contentColorFor(container),
    size: Dp = 48.dp,
    contentDescription: String? = null,
) {
    val (fill, tint) = shapeColors(container, content)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * Rounded card with a springy press when [onClick] is set, an optional shape badge,
 * an optional small [overline], a [title] and a body slot that animates its size.
 * The badge defaults to the card's colours flipped, so it always contrasts.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = contentColorFor(containerColor),
    shape: Shape = ExpressiveCardShape,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = null,
    iconShape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    badgeColor: Color = contentColor,
    onBadgeColor: Color = containerColor,
    overline: String? = null,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null || overline != null || title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        ShapeIconBadge(icon, shape = iconShape, container = badgeColor, content = onBadgeColor)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        overline?.let {
                            Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                        title?.let {
                            Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            content()
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth().springyPress(interaction),
            shape = shape,
            colors = colors,
            interactionSource = interaction,
            content = body,
        )
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, content = body)
    }
}

/**
 * Big decorative MaterialShapes blob that turns slowly. It stands still when the
 * system animator duration scale is 0 (animations off / reduced motion).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HeroBlob(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialShapes.Cookie12Sided.toShape(),
    color: Color = MaterialTheme.colorScheme.primaryContainer,
    periodMillis: Int = 40_000,
) {
    val rotation = if (animationsEnabled()) {
        val transition = rememberInfiniteTransition(label = "heroBlob")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing)),
            label = "heroBlobRotation",
        )
    } else {
        null
    }
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = rotation?.value ?: 0f }
            .clip(shape)
            .background(shapeColors(color, color).first),
    )
}
