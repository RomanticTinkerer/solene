package com.solene.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.solene.app.data.datastore.ColorPacks
import com.solene.app.data.datastore.ThemeContrast
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every style, seed, mode and contrast level keeps text on its colour at WCAG AA (4.5:1) or better. */
class ColorSchemeContrastTest {

    @Test
    fun everyPresetReachesAaContrast() {
        val failures = mutableListOf<String>()
        for ((name, seed) in SeedSwatches) {
            for (style in ColorPacks) {
                for (contrast in ThemeContrast.entries) {
                    for (dark in listOf(false, true)) {
                        val scheme = seedColorScheme(seed, style, dark, contrast)
                        val schemes = if (dark) listOf(scheme, scheme.pureBlack()) else listOf(scheme)
                        for (s in schemes) {
                            for ((pair, ratio) in pairs(s)) {
                                if (ratio < 4.5) failures += "$name $style $contrast dark=$dark $pair: $ratio"
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun pureBlackKeepsCardsApartFromThePage() {
        val scheme = seedColorScheme(SolenePurple, PaletteStyle.Vibrant, dark = true, ThemeContrast.STANDARD).pureBlack()
        assertTrue(scheme.background == Color.Black && scheme.surface == Color.Black)
        assertTrue(contrast(scheme.surfaceContainer, Color.Black) > 1.1)
        assertTrue(luminance(scheme.surfaceContainerHigh) > luminance(scheme.surfaceContainer))
    }

    private fun pairs(s: ColorScheme) = listOf(
        "primary" to contrast(s.primary, s.onPrimary),
        "primaryContainer" to contrast(s.primaryContainer, s.onPrimaryContainer),
        "secondary" to contrast(s.secondary, s.onSecondary),
        "secondaryContainer" to contrast(s.secondaryContainer, s.onSecondaryContainer),
        "tertiary" to contrast(s.tertiary, s.onTertiary),
        "tertiaryContainer" to contrast(s.tertiaryContainer, s.onTertiaryContainer),
        "surface" to contrast(s.surface, s.onSurface),
        "background" to contrast(s.background, s.onBackground),
        "surfaceContainer" to contrast(s.surfaceContainer, s.onSurface),
        "surfaceContainerHigh" to contrast(s.surfaceContainerHigh, s.onSurface),
        "surfaceContainerHighest" to contrast(s.surfaceContainerHighest, s.onSurface),
        "error" to contrast(s.error, s.onError),
        "errorContainer" to contrast(s.errorContainer, s.onErrorContainer),
    )

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val v = value.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
