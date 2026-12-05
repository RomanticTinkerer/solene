package com.solene.app.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.solene.app.data.datastore.Appearance
import com.solene.app.data.datastore.ShapeColor
import com.solene.app.data.datastore.ThemeContrast
import com.solene.app.data.datastore.ThemeMode

/**
 * Solene's theme. Colours come from a seed colour and a palette style, the same
 * way Android builds its own wallpaper themes. The user picks both on the
 * Appearance screen. A named theme (see ThemePresets.kt) replaces all of that.
 */

private val SoleneShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** A full light or dark scheme from a seed. Plain function so tests can try every combination. */
fun seedColorScheme(seed: Color, style: PaletteStyle, dark: Boolean, contrast: ThemeContrast): ColorScheme =
    dynamicColorScheme(seedColor = seed, isDark = dark, isAmoled = false, style = style, contrastLevel = contrast.level)

/** Black page and surface for OLED screens. Containers keep their dark greys so cards still stand apart. */
fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
)

/** The accent the system picked from the wallpaper (or the user's basic colour), or null below Android 12. */
@Composable
fun wallpaperSeed(): Color? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) colorResource(android.R.color.system_accent1_500) else null

@Composable
fun Appearance.isDark(): Boolean = palette()?.dark ?: when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun appearanceColorScheme(appearance: Appearance, dark: Boolean): ColorScheme {
    val context = LocalContext.current
    val wallpaper = wallpaperSeed()
    return remember(appearance, dark, wallpaper) {
        appearance.palette()?.colorScheme() ?: run {
            val scheme = if (
                wallpaper != null && appearance.seed == null &&
                appearance.style == PaletteStyle.TonalSpot && appearance.contrast == ThemeContrast.STANDARD &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                // The system's own scheme, so it matches the launcher exactly.
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                val seed = appearance.seed?.let(::Color) ?: wallpaper ?: SolenePurple
                seedColorScheme(seed, appearance.style, dark, appearance.contrast)
            }
            if (dark && appearance.pureBlack) scheme.pureBlack() else scheme
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoleneTheme(
    appearance: Appearance = Appearance(),
    darkTheme: Boolean = appearance.isDark(),
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = appearanceColorScheme(appearance, darkTheme).animated(),
        motionScheme = MotionScheme.expressive(),
        shapes = SoleneShapes,
        typography = SoleneTypography,
    ) {
        val c = MaterialTheme.colorScheme
        val shape = when (appearance.shapeColor) {
            ShapeColor.MIXED -> null
            ShapeColor.PRIMARY -> c.primary
            ShapeColor.SECONDARY -> c.secondary
            ShapeColor.TERTIARY -> c.tertiary
            ShapeColor.CUSTOM -> appearance.shapeCustom?.let(::Color) ?: c.primary
        }
        CompositionLocalProvider(LocalShapeColor provides shape, content = content)
    }
}

/** Fades between schemes so switching packs, presets or custom colours doesn't snap. */
@Composable
private fun ColorScheme.animated(): ColorScheme = copy(
    primary = primary.animated(),
    onPrimary = onPrimary.animated(),
    primaryContainer = primaryContainer.animated(),
    onPrimaryContainer = onPrimaryContainer.animated(),
    inversePrimary = inversePrimary.animated(),
    secondary = secondary.animated(),
    onSecondary = onSecondary.animated(),
    secondaryContainer = secondaryContainer.animated(),
    onSecondaryContainer = onSecondaryContainer.animated(),
    tertiary = tertiary.animated(),
    onTertiary = onTertiary.animated(),
    tertiaryContainer = tertiaryContainer.animated(),
    onTertiaryContainer = onTertiaryContainer.animated(),
    background = background.animated(),
    onBackground = onBackground.animated(),
    surface = surface.animated(),
    onSurface = onSurface.animated(),
    surfaceVariant = surfaceVariant.animated(),
    onSurfaceVariant = onSurfaceVariant.animated(),
    surfaceTint = surfaceTint.animated(),
    inverseSurface = inverseSurface.animated(),
    inverseOnSurface = inverseOnSurface.animated(),
    error = error.animated(),
    onError = onError.animated(),
    errorContainer = errorContainer.animated(),
    onErrorContainer = onErrorContainer.animated(),
    outline = outline.animated(),
    outlineVariant = outlineVariant.animated(),
    scrim = scrim.animated(),
    surfaceBright = surfaceBright.animated(),
    surfaceDim = surfaceDim.animated(),
    surfaceContainer = surfaceContainer.animated(),
    surfaceContainerHigh = surfaceContainerHigh.animated(),
    surfaceContainerHighest = surfaceContainerHighest.animated(),
    surfaceContainerLow = surfaceContainerLow.animated(),
    surfaceContainerLowest = surfaceContainerLowest.animated(),
)

@Composable
private fun Color.animated(): Color = animateColorAsState(this, tween(350), label = "colorScheme").value

/** The user's colour for decorative shapes, or null to keep each shape's own (Mixed). */
val LocalShapeColor = compositionLocalOf<Color?> { null }

/** A shape's fill and the colour drawn on it: the user's shape colour when set, else [fill] and [content]. */
@Composable
fun shapeColors(fill: Color, content: Color): Pair<Color, Color> {
    val shape = LocalShapeColor.current ?: return fill to content
    return shape to readableOn(shape, MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface)
}
