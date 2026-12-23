package com.solene.app.ui.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.solene.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.materialkolor.PaletteStyle
import com.solene.app.data.datastore.Appearance
import com.solene.app.data.datastore.ShapeColor
import com.solene.app.data.datastore.ThemeContrast
import com.solene.app.data.datastore.ThemeMode
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.ui.components.FitText
import com.solene.app.ui.components.SegmentedLabel
import com.solene.app.ui.theme.SeedSwatches
import com.solene.app.ui.theme.SolenePurple
import com.solene.app.ui.theme.ThemePreset
import com.solene.app.ui.theme.appearanceColorScheme
import com.solene.app.ui.theme.isDark
import com.solene.app.ui.theme.shapeColors
import com.solene.app.ui.theme.wallpaperSeed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val prefs: UserPreferencesRepository,
) : ViewModel() {
    val appearance = prefs.userProfile.map { it.appearance }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(transform: (Appearance) -> Appearance) {
        viewModelScope.launch { prefs.updateAppearance(transform) }
    }
}

private val Styles = listOf(
    PaletteStyle.TonalSpot to R.string.settings_style_tonal,
    PaletteStyle.Expressive to R.string.settings_style_expressive,
    PaletteStyle.Vibrant to R.string.settings_style_vibrant,
    PaletteStyle.Monochrome to R.string.settings_style_monochrome,
    PaletteStyle.FruitSalad to R.string.settings_style_fruit,
)

/** Changes save at once and the whole app recolours, so this screen is its own preview. */
@Composable
fun AppearanceScreen(viewModel: AppearanceViewModel = hiltViewModel()) {
    val appearance = viewModel.appearance.collectAsStateWithLifecycle().value ?: return
    val dark = appearance.isDark()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        PreviewCard()

        SwitchRow(
            icon = Icons.Outlined.Palette,
            title = stringResource(R.string.settings_named_themes),
            subtitle = stringResource(R.string.settings_named_themes_subtitle),
            checked = appearance.preset != null,
        ) { on ->
            val preset = when {
                !on -> null
                dark -> ThemePreset.CatppuccinMocha
                else -> ThemePreset.CatppuccinLatte
            }
            viewModel.update { it.copy(preset = preset) }
        }

        if (appearance.preset != null) {
            PresetPicker(appearance, viewModel::update)
        } else {
            SeedSettings(appearance, dark, viewModel::update)
        }

        ShapeColorSection(appearance, viewModel::update)
    }
}

/** One colour for every decorative shape, or Mixed to keep each badge's own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapeColorSection(appearance: Appearance, update: ((Appearance) -> Appearance) -> Unit) {
    val c = MaterialTheme.colorScheme
    val custom = appearance.shapeCustom?.let(::Color)
    var picking by rememberSaveable { mutableStateOf(false) }
    Section(stringResource(R.string.settings_shape_colour)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Swatch(c.surfaceContainerHighest, stringResource(R.string.settings_shape_mixed), appearance.shapeColor == ShapeColor.MIXED, Icons.Outlined.Interests) {
                update { it.copy(shapeColor = ShapeColor.MIXED) }
            }
            listOf(
                Triple(ShapeColor.PRIMARY, stringResource(R.string.settings_shape_primary), c.primary),
                Triple(ShapeColor.SECONDARY, stringResource(R.string.settings_shape_secondary), c.secondary),
                Triple(ShapeColor.TERTIARY, stringResource(R.string.settings_shape_tertiary), c.tertiary),
            ).forEach { (choice, name, color) ->
                Swatch(color, name, appearance.shapeColor == choice) { update { it.copy(shapeColor = choice) } }
            }
            Swatch(custom ?: c.surfaceContainerHighest, stringResource(R.string.settings_shape_custom), appearance.shapeColor == ShapeColor.CUSTOM, Icons.Outlined.Colorize) {
                picking = true
            }
        }
        Text(
            text = if (appearance.shapeColor == ShapeColor.MIXED) {
                stringResource(R.string.settings_shape_mixed_note)
            } else {
                stringResource(R.string.settings_shape_single_note)
            },
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
    if (picking) {
        ColorPickerDialog(
            title = stringResource(R.string.settings_shape_colour),
            initial = custom ?: c.primary,
            onDismiss = { picking = false },
            onPick = { color ->
                picking = false
                update { it.copy(shapeColor = ShapeColor.CUSTOM, shapeCustom = color.toArgb()) }
            },
        )
    }
}

/** Style, colour, mode and contrast for the seed colour engine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeedSettings(appearance: Appearance, dark: Boolean, update: ((Appearance) -> Appearance) -> Unit) {
    val wallpaper = wallpaperSeed()
    Section(stringResource(R.string.settings_style)) {
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = Styles.indexOfFirst { it.first == appearance.style }.coerceAtLeast(0),
        )
        LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Styles) { (style, name) ->
                StyleTile(
                    name = stringResource(name),
                    scheme = appearanceColorScheme(appearance.copy(style = style), dark),
                    selected = appearance.style == style,
                    onClick = { update { it.copy(style = style) } },
                )
            }
        }
    }

    Section(stringResource(R.string.settings_colour)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (wallpaper != null) {
                Swatch(wallpaper, stringResource(R.string.settings_wallpaper), appearance.seed == null, Icons.Outlined.Wallpaper) {
                    update { it.copy(seed = null) }
                }
            }
            for ((name, color) in SeedSwatches) {
                val label = stringResource(name)
                val argb = color.toArgb()
                // Below Android 12 there's no wallpaper colour, so "no seed" means purple.
                val selected = appearance.seed == argb ||
                    (wallpaper == null && appearance.seed == null && color == SolenePurple)
                Swatch(color, label, selected) { update { it.copy(seed = argb) } }
            }
        }
    }

    Section(stringResource(R.string.settings_mode)) {
        Choice(
            options = listOf(
                ThemeMode.SYSTEM to stringResource(R.string.settings_same_as_phone),
                ThemeMode.LIGHT to stringResource(R.string.settings_mode_light),
                ThemeMode.DARK to stringResource(R.string.settings_mode_dark),
            ),
            selected = appearance.mode,
            onSelect = { mode -> update { it.copy(mode = mode) } },
        )
        SwitchRow(
            icon = Icons.Outlined.DarkMode,
            title = stringResource(R.string.settings_pure_black),
            subtitle = stringResource(R.string.settings_pure_black_subtitle),
            checked = appearance.pureBlack,
        ) { on -> update { it.copy(pureBlack = on) } }
    }

    Section(stringResource(R.string.settings_contrast)) {
        Choice(
            options = listOf(
                ThemeContrast.STANDARD to stringResource(R.string.settings_contrast_standard),
                ThemeContrast.MEDIUM to stringResource(R.string.settings_contrast_medium),
                ThemeContrast.HIGH to stringResource(R.string.settings_contrast_high),
            ),
            selected = appearance.contrast,
            onSelect = { contrast -> update { it.copy(contrast = contrast) } },
        )
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        content()
    }
}

/** A small Home mock drawn with the live theme. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewCard() {
    val c = MaterialTheme.colorScheme
    val (blob, onBlob) = shapeColors(c.primary, c.onPrimary)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(blob),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        FitText(stringResource(R.string.settings_preview_day), style = MaterialTheme.typography.labelMedium, color = onBlob)
                        FitText(
                            stringResource(R.string.settings_preview_day_number),
                            style = MaterialTheme.typography.displaySmall,
                            modifier = Modifier.weight(1f, fill = false),
                            color = onBlob,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_preview_cycle), style = MaterialTheme.typography.titleLarge, color = c.onSurface)
                    Pill(stringResource(R.string.settings_preview_fertile), c.secondaryContainer, c.onSecondaryContainer)
                    Pill(stringResource(R.string.settings_preview_feeling), c.tertiaryContainer, c.onTertiaryContainer)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniCard(Icons.Outlined.WaterDrop, stringResource(R.string.settings_preview_period), c.primaryContainer, c.onPrimaryContainer)
                MiniCard(Icons.Outlined.Mood, stringResource(R.string.settings_preview_mood), c.secondaryContainer, c.onSecondaryContainer)
                MiniCard(Icons.Outlined.Bedtime, stringResource(R.string.settings_preview_sleep), c.tertiaryContainer, c.onTertiaryContainer)
            }
        }
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .background(container, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun RowScope.MiniCard(icon: ImageVector, label: String, container: Color, content: Color) {
    Column(
        modifier = Modifier
            .weight(1f)
            .background(container, MaterialTheme.shapes.large)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content)
        FitText(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

/** A palette thumbnail: primary, secondary, tertiary and primary container in four quarters. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StyleTile(name: String, scheme: ColorScheme, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.86f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "tileScale",
    )
    Column(
        modifier = Modifier
            .widthIn(min = 92.dp)
            .clip(MaterialTheme.shapes.large)
            .background(if (selected) c.secondaryContainer else c.surfaceContainerHigh)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(if (selected) cookie else CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.matchParentSize()) {
                Row(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primary))
                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.secondary))
                }
                Row(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.tertiary))
                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primaryContainer))
                }
            }
            if (selected) {
                Box(Modifier.size(26.dp).background(c.surface, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onSurface, modifier = Modifier.size(18.dp))
                }
            }
        }
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.onSecondaryContainer else c.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun Swatch(color: Color, name: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = name }
            .then(if (selected) Modifier.border(3.dp, c.primary, CircleShape) else Modifier)
            .padding(6.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Box(Modifier.size(24.dp).background(c.surface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = c.onSurface, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { SegmentedLabel(label) }
        }
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch),
    )
}
