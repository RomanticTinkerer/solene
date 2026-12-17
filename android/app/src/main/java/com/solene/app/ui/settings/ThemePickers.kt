package com.solene.app.ui.settings

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.solene.app.data.datastore.Appearance
import com.solene.app.data.datastore.CustomPalette
import com.solene.app.ui.theme.SeedSwatches
import com.solene.app.ui.theme.palette
import com.solene.app.ui.theme.toCustom
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.solene.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solene.app.ui.components.springyPress
import com.solene.app.ui.theme.Palette
import com.solene.app.ui.theme.ThemePreset

private val Families = listOf(
    R.string.settings_theme_catppuccin to listOf(
        ThemePreset.CatppuccinLatte, ThemePreset.CatppuccinFrappe, ThemePreset.CatppuccinMacchiato, ThemePreset.CatppuccinMocha,
    ),
    R.string.settings_theme_nord to listOf(ThemePreset.Nord, ThemePreset.NordDark),
    R.string.settings_theme_gruvbox to listOf(ThemePreset.GruvboxLight, ThemePreset.GruvboxDark),
    R.string.settings_theme_rose to listOf(ThemePreset.RosePineDawn, ThemePreset.RosePine),
    R.string.settings_theme_solarized to listOf(ThemePreset.SolarizedLight, ThemePreset.SolarizedDark),
    R.string.settings_theme_more to listOf(ThemePreset.Dracula, ThemePreset.TokyoNight, ThemePreset.Everforest),
)

/** Named themes grouped by family, two tiles a row, then the user's own palette. */
@Composable
internal fun PresetPicker(appearance: Appearance, update: ((Appearance) -> Appearance) -> Unit) {
    Families.forEach { (family, presets) ->
        val familyName = stringResource(family)
        Section(familyName) {
            presets.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (preset in pair) {
                        val full = stringResource(preset.labelRes)
                        PresetTile(
                            name = full.removePrefix(familyName).trim().ifEmpty { full },
                            label = full,
                            palette = preset.palette,
                            selected = preset == appearance.preset,
                            onClick = { update { it.copy(preset = preset) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    // Until the user edits it, the custom palette starts as a copy of the theme they're on.
    val custom = appearance.custom ?: appearance.palette()?.toCustom() ?: return
    Section(stringResource(R.string.settings_theme_custom)) {
        PresetTile(
            name = stringResource(R.string.settings_theme_custom),
            label = stringResource(R.string.settings_theme_custom_palette),
            palette = custom.palette(),
            selected = appearance.preset == ThemePreset.Custom,
            onClick = { update { it.copy(preset = ThemePreset.Custom, custom = it.custom ?: it.palette()?.toCustom()) } },
            modifier = Modifier.fillMaxWidth(),
        )
        if (appearance.preset == ThemePreset.Custom) {
            CustomPaletteEditor(custom) { edited -> update { it.copy(custom = edited) } }
        }
    }
}

/** Light or dark base, then the four colours the user can set. Everything else is derived. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomPaletteEditor(custom: CustomPalette, onChange: (CustomPalette) -> Unit) {
    Choice(
        options = listOf(false to stringResource(R.string.settings_mode_light), true to stringResource(R.string.settings_mode_dark)),
        selected = custom.palette().dark,
        onSelect = { dark ->
            val base = if (dark) ThemePreset.CatppuccinMocha else ThemePreset.CatppuccinLatte
            onChange(custom.copy(background = base.palette.background.toArgb()))
        },
    )
    val colors = listOf<Triple<String, Int, (Int) -> CustomPalette>>(
        Triple(stringResource(R.string.settings_colour_background), custom.background) { custom.copy(background = it) },
        Triple(stringResource(R.string.settings_shape_primary), custom.primary) { custom.copy(primary = it) },
        Triple(stringResource(R.string.settings_shape_secondary), custom.secondary) { custom.copy(secondary = it) },
        Triple(stringResource(R.string.settings_shape_tertiary), custom.tertiary) { custom.copy(tertiary = it) },
    )
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    // Flows onto a second line when a whole name won't fit, so big fonts never cut a label.
    FlowRow(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
        colors.forEachIndexed { index, (name, argb) ->
            ColorButton(name, Color(argb), Modifier.weight(1f)) { editing = index }
        }
    }
    editing?.let { index ->
        val (name, argb, set) = colors[index]
        ColorPickerDialog(
            title = name,
            initial = Color(argb),
            onDismiss = { editing = null },
            onPick = {
                editing = null
                onChange(set(it.toArgb()))
            },
        )
    }
}

/** A labelled colour circle that opens the picker. */
@Composable
internal fun ColorButton(name: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val colourDescription = stringResource(R.string.settings_colour_value, name, color.toHex())
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.settings_change_colour), onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = colourDescription
            }
            .padding(6.dp),
    ) {
        Box(Modifier.size(44.dp).border(1.dp, c.outline, CircleShape).padding(3.dp).background(color, CircleShape))
        Text(name, style = MaterialTheme.typography.labelMedium, color = c.onSurface, textAlign = TextAlign.Center)
    }
}

/** Six hex digits, with or without a leading #. Anything else is null. */
fun parseHex(text: String): Color? {
    val digits = text.trim().removePrefix("#")
    if (digits.length != 6 || !digits.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return Color(0xFF000000 or digits.toLong(16))
}

fun Color.toHex(): String = "%06X".format(toArgb() and 0xFFFFFF)

/** Hue, saturation and brightness sliders, a hex field and quick swatches. */
@Composable
internal fun ColorPickerDialog(title: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val start = remember { FloatArray(3).also { AndroidColor.colorToHSV(initial.toArgb(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var sat by rememberSaveable { mutableFloatStateOf(start[1]) }
    var value by rememberSaveable { mutableFloatStateOf(start[2]) }
    var hex by rememberSaveable { mutableStateOf(initial.toHex()) }
    val color = Color.hsv(hue, sat, value)

    fun setHsv(h: Float = hue, s: Float = sat, v: Float = value, keepHex: Boolean = false) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        if (!keepHex) hex = Color.hsv(hue, sat, value).toHex()
    }
    fun setColor(picked: Color, keepHex: Boolean = false) {
        val hsv = FloatArray(3).also { AndroidColor.colorToHSV(picked.toArgb(), it) }
        setHsv(hsv[0], hsv[1], hsv[2], keepHex)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = { onPick(color) }) { Text(stringResource(R.string.settings_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.large).background(color))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { text ->
                            hex = text.take(7)
                            parseHex(hex)?.let { setColor(it, keepHex = true) }
                        },
                        label = { Text(stringResource(R.string.settings_hex)) },
                        prefix = { Text("#") },
                        singleLine = true,
                        isError = parseHex(hex) == null,
                        supportingText = if (parseHex(hex) == null) {
                            { Text(stringResource(R.string.settings_hex_error)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
                    )
                }
                GradientSlider(stringResource(R.string.settings_hue), hue / 360f, Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) })) {
                    setHsv(h = it * 360f)
                }
                GradientSlider(stringResource(R.string.settings_saturation), sat, Brush.horizontalGradient(listOf(Color.hsv(hue, 0f, value), Color.hsv(hue, 1f, value)))) {
                    setHsv(s = it)
                }
                GradientSlider(stringResource(R.string.settings_brightness), value, Brush.horizontalGradient(listOf(Color.Black, Color.hsv(hue, sat, 1f)))) {
                    setHsv(v = it)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(SeedSwatches) { (name, swatch) ->
                        Swatch(swatch, stringResource(name), selected = swatch.toArgb() == color.toArgb()) { setColor(swatch) }
                    }
                }
            }
        },
    )
}

/** A slider drawn over a gradient track that shows what moving it does. */
@Composable
private fun GradientSlider(label: String, value: Float, track: Brush, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(14.dp).clip(CircleShape).background(track))
            Slider(
                value = value,
                onValueChange = onChange,
                colors = SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                modifier = Modifier.semantics { contentDescription = label },
            )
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Keeps the name clear of the selected check in the corner.
                modifier = Modifier.padding(end = 26.dp),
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
