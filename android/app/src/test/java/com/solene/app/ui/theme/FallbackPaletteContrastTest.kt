package com.solene.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** WCAG AA for the two purple pairs in the Android 8-11 fallback palette. */
class FallbackPaletteContrastTest {

    @Test
    fun purpleTextPairsReachAaContrast() {
        val darkPrimary = contrast(SolenePurpleLight, SolenePurpleDark)
        val lightContainer = contrast(SolenePurpleLight, SolenePurpleDark)
        assertTrue("dark primary on onPrimary is $darkPrimary", darkPrimary >= 4.5)
        assertTrue("light primaryContainer on onPrimaryContainer is $lightContainer", lightContainer >= 4.5)
    }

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
