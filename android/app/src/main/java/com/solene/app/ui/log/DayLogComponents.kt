@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.solene.app.ui.log

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.solene.app.domain.model.BleedingIntensity

internal enum class LogSectionKey {
    BLEEDING,
    TEMPERATURE,
    MUCUS,
    CERVIX,
    MOOD,
    PAIN,
    SYMPTOMS,
    MEDICATION,
    DESIRE,
    SEX,
    TESTS,
    EXERCISE,
    TAGS,
    NOTE,
    PREGNANCY,
}

internal data class LogSectionStyle(
    val containerColor: Color,
    val onContainerColor: Color,
    val badgeShape: Shape,
)

private val ExpressiveSectionSpring = spring<IntSize>(
    dampingRatio = 0.6f,
    stiffness = Spring.StiffnessMediumLow,
)

private val ExpressivePressSpring = spring<Float>(
    dampingRatio = 0.6f,
    stiffness = Spring.StiffnessMediumLow,
)

private val SectionCardShape = RoundedCornerShape(28.dp)
private val PillShape = RoundedCornerShape(percent = 50)

@Composable
internal fun rememberSectionStyle(key: LogSectionKey): LogSectionStyle {
    val colors = MaterialTheme.colorScheme
    return when (key) {
        LogSectionKey.BLEEDING -> LogSectionStyle(
            containerColor = colors.errorContainer,
            onContainerColor = colors.onErrorContainer,
            badgeShape = MaterialShapes.Cookie9Sided.toShape(),
        )
        LogSectionKey.TEMPERATURE -> LogSectionStyle(
            containerColor = colors.tertiaryContainer,
            onContainerColor = colors.onTertiaryContainer,
            badgeShape = MaterialShapes.Sunny.toShape(),
        )
        LogSectionKey.MUCUS -> LogSectionStyle(
            containerColor = colors.secondaryContainer,
            onContainerColor = colors.onSecondaryContainer,
            badgeShape = MaterialShapes.ClamShell.toShape(),
        )
        LogSectionKey.CERVIX -> LogSectionStyle(
            containerColor = colors.primaryContainer,
            onContainerColor = colors.onPrimaryContainer,
            badgeShape = MaterialShapes.Cookie4Sided.toShape(),
        )
        LogSectionKey.MOOD -> LogSectionStyle(
            containerColor = colors.tertiaryContainer,
            onContainerColor = colors.onTertiaryContainer,
            badgeShape = MaterialShapes.Flower.toShape(),
        )
        LogSectionKey.PAIN -> LogSectionStyle(
            containerColor = colors.errorContainer,
            onContainerColor = colors.onErrorContainer,
            badgeShape = MaterialShapes.SoftBurst.toShape(),
        )
        LogSectionKey.SYMPTOMS -> LogSectionStyle(
            containerColor = colors.secondaryContainer,
            onContainerColor = colors.onSecondaryContainer,
            badgeShape = MaterialShapes.Cookie7Sided.toShape(),
        )
        LogSectionKey.MEDICATION -> LogSectionStyle(
            containerColor = colors.primaryContainer,
            onContainerColor = colors.onPrimaryContainer,
            badgeShape = MaterialShapes.Cookie6Sided.toShape(),
        )
        LogSectionKey.DESIRE -> LogSectionStyle(
            containerColor = colors.tertiaryContainer,
            onContainerColor = colors.onTertiaryContainer,
            badgeShape = MaterialShapes.Heart.toShape(),
        )
        LogSectionKey.SEX -> LogSectionStyle(
            containerColor = colors.primaryContainer,
            onContainerColor = colors.onPrimaryContainer,
            badgeShape = MaterialShapes.Clover4Leaf.toShape(),
        )
        LogSectionKey.TESTS -> LogSectionStyle(
            containerColor = colors.secondaryContainer,
            onContainerColor = colors.onSecondaryContainer,
            badgeShape = MaterialShapes.Gem.toShape(),
        )
        LogSectionKey.EXERCISE -> LogSectionStyle(
            containerColor = colors.tertiaryContainer,
            onContainerColor = colors.onTertiaryContainer,
            badgeShape = MaterialShapes.Burst.toShape(),
        )
        LogSectionKey.TAGS -> LogSectionStyle(
            containerColor = colors.primaryContainer,
            onContainerColor = colors.onPrimaryContainer,
            badgeShape = MaterialShapes.Pentagon.toShape(),
        )
        LogSectionKey.NOTE -> LogSectionStyle(
            containerColor = colors.secondaryContainer,
            onContainerColor = colors.onSecondaryContainer,
            badgeShape = MaterialShapes.Bun.toShape(),
        )
        LogSectionKey.PREGNANCY -> LogSectionStyle(
            containerColor = colors.primaryContainer,
            onContainerColor = colors.onPrimaryContainer,
            badgeShape = MaterialShapes.Puffy.toShape(),
        )
    }
}

@Composable
internal fun ExpressiveLogSection(
    title: String,
    icon: ImageVector,
    style: LogSectionStyle,
    onInfoClick: () -> Unit,
    content: @Composable ColumnScope.(LogSectionStyle) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = ExpressiveSectionSpring),
        shape = SectionCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(style.badgeShape)
                        .background(style.containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = style.onContainerColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onInfoClick,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "About $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content(style)
        }
    }
}

@Composable
internal fun ConnectedBleedingChoice(
    selected: BleedingIntensity?,
    style: LogSectionStyle,
    onToggle: (BleedingIntensity) -> Unit,
) {
    val entries = BleedingIntensity.entries
    // Flows onto a second line when a whole word won't fit, so big fonts never cut a label.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        entries.forEachIndexed { index, option ->
            val isSelected = option == selected
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.96f else 1f,
                animationSpec = ExpressivePressSpring,
                label = "bleeding_choice_press",
            )

            ToggleButton(
                checked = isSelected,
                onCheckedChange = { onToggle(option) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = style.containerColor,
                    checkedContentColor = style.onContainerColor,
                ),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                interactionSource = interactionSource,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxRowHeight()
                    .heightIn(min = 48.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                Text(
                    text = option.label(),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun <T : Enum<T>> ExpressiveChoiceChips(
    options: List<T>,
    isSelected: (T) -> Boolean,
    style: LogSectionStyle,
    onToggle: (T) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { option ->
            ExpressivePillChip(
                label = option.label(),
                selected = isSelected(option),
                style = style,
                onClick = { onToggle(option) },
            )
        }
    }
}

@Composable
internal fun ExpressivePillChip(
    label: String,
    selected: Boolean,
    style: LogSectionStyle,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = ExpressivePressSpring,
        label = "chip_press",
    )

    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = PillShape,
        interactionSource = interactionSource,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = style.containerColor,
            selectedLabelColor = style.onContainerColor,
            selectedLeadingIconColor = style.onContainerColor,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
        ),
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        // Two lines fit any built-in label at big font sizes; only a very long custom tag gets cut.
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier
            .animateContentSize(animationSpec = ExpressiveSectionSpring)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    )
}

@Composable
internal fun StickySaveBar(
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fadeBase = MaterialTheme.colorScheme.surfaceContainer
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = ExpressivePressSpring,
        label = "save_press",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        fadeBase.copy(alpha = 0f),
                        fadeBase.copy(alpha = 0.9f),
                        fadeBase,
                    ),
                ),
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Button(
            onClick = onSave,
            shape = PillShape,
            interactionSource = interactionSource,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            Text(
                text = "Save",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
