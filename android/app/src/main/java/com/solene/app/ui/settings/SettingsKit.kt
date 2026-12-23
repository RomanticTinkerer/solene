package com.solene.app.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import com.solene.app.ui.theme.shapeColors
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/** The springy feel used across settings, onboarding, pregnancy tools and the lock screen. */
fun <T> expressiveSpring() = spring<T>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

/** Dips to 96% while [interaction] is pressed and springs back on release. */
@Composable
fun Modifier.springyPress(interaction: InteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, expressiveSpring(), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Fills the node with [morph] at [progress] (0 = start shape, 1 = end shape). Reads progress at draw time only. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun Modifier.morphBackground(morph: Morph, color: Color, progress: () -> Float): Modifier = drawBehind {
    val path = morph.toPath(progress())
    path.transform(Matrix().apply { scale(size.width, size.height) })
    drawPath(path, color)
}

/** Colour role and badge shape for a settings section, so each group reads apart at a glance. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
enum class Tone(val shape: RoundedPolygon) {
    Primary(MaterialShapes.Cookie4Sided),
    Secondary(MaterialShapes.Sunny),
    Tertiary(MaterialShapes.Pentagon),
    Cycle(MaterialShapes.Flower),
    Neutral(MaterialShapes.Square),
    Error(MaterialShapes.SoftBurst),
}

/** Badge fill and the icon colour that sits on it. */
@Composable
private fun Tone.badgeColors(): Pair<Color, Color> = with(MaterialTheme.colorScheme) {
    when (this@badgeColors) {
        Tone.Primary -> primary to onPrimary
        Tone.Secondary -> secondary to onSecondary
        Tone.Tertiary -> tertiary to onTertiary
        Tone.Cycle -> primaryContainer to onPrimaryContainer
        Tone.Neutral -> surfaceVariant to onSurfaceVariant
        Tone.Error -> errorContainer to onErrorContainer
    }
}

/** Colour for the section header text. */
@Composable
private fun Tone.accent(): Color = with(MaterialTheme.colorScheme) {
    when (this@accent) {
        Tone.Primary, Tone.Cycle -> primary
        Tone.Secondary -> secondary
        Tone.Tertiary -> tertiary
        Tone.Neutral -> onSurfaceVariant
        Tone.Error -> error
    }
}

/** Rows inside a [SettingsSection] pick up its tone without passing it around. */
val LocalTone = staticCompositionLocalOf { Tone.Primary }

private val GroupShape = RoundedCornerShape(28.dp)
private val RowShape = RoundedCornerShape(6.dp)
private const val DisabledAlpha = 0.38f

/**
 * A titled group of rows. Rows sit 2dp apart with small corners, and the group is clipped
 * to 28dp corners, so the first and last rows get the big corners whatever rows show.
 * Without a [title] it's just the group.
 */
@Composable
fun SettingsSection(
    title: String?,
    tone: Tone,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = tone.accent(),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .semantics { heading() },
            )
        }
        CompositionLocalProvider(LocalTone provides tone) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(GroupShape)
                    .animateContentSize(expressiveSpring()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconBadge(
    icon: ImageVector,
    tone: Tone = LocalTone.current,
    size: Dp = 44.dp,
    badgeShape: RoundedPolygon? = null,
    modifier: Modifier = Modifier,
) {
    // Error badges keep their warning colour whatever the shape colour is.
    val (container, content) = tone.badgeColors().let { (fill, onFill) ->
        if (tone == Tone.Error) fill to onFill else shapeColors(fill, onFill)
    }
    val shape = (badgeShape ?: tone.shape).toShape()
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size / 2))
    }
}

/**
 * One settings row: tonal shape badge, title, optional subtitle, trailing control and
 * optional content under it. With [onClick] the row is tappable and springs on press.
 * When [enabled] is false, the row is dimmed, clicks are blocked and screen readers announce it as disabled.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    tone: Tone = LocalTone.current,
    badgeShape: RoundedPolygon? = null,
    titleColor: Color = Color.Unspecified,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val contentAlpha = if (enabled) 1f else DisabledAlpha
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null && enabled) Modifier.springyPress(interaction, pressedScale = 0.97f) else Modifier,
            )
            .clip(RowShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                when {
                    onClick != null -> Modifier.clickable(interaction, ripple(), enabled = enabled, onClick = onClick)
                    !enabled -> Modifier.semantics(mergeDescendants = true) { disabled() }
                    else -> Modifier
                },
            )
            .animateContentSize(expressiveSpring()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon,
                tone,
                badgeShape = badgeShape,
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
            )
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = contentAlpha },
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        if (below != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                content = below,
            )
        }
    }
}

/** Switch with a check or cross in the thumb. */
@Composable
fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                if (checked) Icons.Filled.Check else Icons.Filled.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}
