package com.solene.app.ui.theme

import androidx.compose.material3.ColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every named theme keeps three different accents and readable text on every role. */
class ThemePresetsTest {

    @Test
    fun everyPresetHasThreeAccentsAndReadableText() {
        val failures = ThemePreset.entries.flatMap { preset ->
            val s = preset.palette.colorScheme()
            val accents = setOf(s.primary, s.secondary, s.tertiary).size
            listOfNotNull("${preset.name} has $accents accents".takeIf { accents != 3 }) +
                problems(s).map { "${preset.name} $it" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun darkFlagFollowsThePalette() {
        assertTrue(ThemePreset.Dracula.palette.dark)
        assertEquals(false, ThemePreset.CatppuccinLatte.palette.dark)
    }

    companion object {
        fun problems(s: ColorScheme): List<String> {
            val pairs = listOf(
                Triple("surface", contrast(s.onSurface, s.surface), 4.5),
                Triple("background", contrast(s.onBackground, s.background), 4.5),
                Triple("primary", contrast(s.onPrimary, s.primary), 4.5),
                Triple("secondary", contrast(s.onSecondary, s.secondary), 4.5),
                Triple("tertiary", contrast(s.onTertiary, s.tertiary), 4.5),
                Triple("error", contrast(s.onError, s.error), 4.5),
                Triple("primaryContainer", contrast(s.onPrimaryContainer, s.primaryContainer), 4.5),
                Triple("secondaryContainer", contrast(s.onSecondaryContainer, s.secondaryContainer), 4.5),
                Triple("tertiaryContainer", contrast(s.onTertiaryContainer, s.tertiaryContainer), 4.5),
                Triple("surfaceContainerHigh", contrast(s.onSurface, s.surfaceContainerHigh), 4.5),
                Triple("surfaceVariant", contrast(s.onSurfaceVariant, s.surfaceVariant), 3.0),
            )
            return pairs.filter { it.second < it.third }.map { "${it.first}: ${"%.2f".format(it.second)}" }
        }
    }
}
