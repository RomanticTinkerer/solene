package com.solene.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.ui.components.springyPress
import com.solene.app.ui.theme.Palette
import com.solene.app.ui.theme.ThemePreset

private val Families = listOf(
    "Catppuccin" to listOf(
        ThemePreset.CatppuccinLatte, ThemePreset.CatppuccinFrappe, ThemePreset.CatppuccinMacchiato, ThemePreset.CatppuccinMocha,
    ),
    "Nord" to listOf(ThemePreset.Nord, ThemePreset.NordDark),
    "Gruvbox" to listOf(ThemePreset.GruvboxLight, ThemePreset.GruvboxDark),
    "Rosé Pine" to listOf(ThemePreset.RosePineDawn, ThemePreset.RosePine),
    "Solarized" to listOf(ThemePreset.SolarizedLight, ThemePreset.SolarizedDark),
    "More" to listOf(ThemePreset.Dracula, ThemePreset.TokyoNight, ThemePreset.Everforest),
)

/** Named themes grouped by family, two tiles a row. */
@Composable
internal fun PresetPicker(selected: ThemePreset, onSelect: (ThemePreset) -> Unit) {
    Families.forEach { (family, presets) ->
        Section(family) {
            presets.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { preset ->
                        PresetTile(
                            name = preset.label.removePrefix(family).trim().ifEmpty { preset.label },
                            label = preset.label,
                            palette = preset.palette,
                            selected = preset == selected,
                            onClick = { onSelect(preset) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** A card painted in the theme's own page colour, with its name in its text colour and its accents as dots. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PresetTile(
    name: String,
    label: String,
    palette: Palette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .springyPress(interaction)
            .clip(shape)
            .background(palette.background)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.primary else c.outlineVariant, shape)
            .selectable(selected, interaction, ripple(), role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = palette.text,
                maxLines = 1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(palette.primary, palette.secondary, palette.tertiary, palette.error, palette.muted).forEach {
                    Box(Modifier.size(14.dp).background(it, CircleShape))
                }
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(24.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}
