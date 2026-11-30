@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.solene.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.solene.app.R

/**
 * Solene Typography — 5-size expressive scale in Google Sans Flex.
 *
 *   XLarge (display)  → Hero headings, splash text
 *   Large  (headline) → Screen titles, major sections
 *   Medium (title)    → Card titles, section headers
 *   Small  (body)     → Body copy, descriptions
 *   XSmall (label)    → Captions, button labels, overlines
 *
 * The font is bundled (res/font, OFL licence in assets/licenses), so it works
 * without Play Services. Each role is tuned on the font's variable axes:
 * headlines heavy, wide and round, body near the defaults, labels extra round.
 */

private val buckets = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

private fun bucketOf(weight: Int) = buckets.last { it.weight <= weight.coerceAtLeast(400) }

/**
 * One family per text style. The style's own weight sits in its bucket, and the
 * other buckets keep their real weights, so `fontWeight = ...` overrides still
 * render at that weight instead of falling back to fake bold.
 */
private fun gsFlex(weight: Int, width: Float, round: Float, opticalSize: Float): FontFamily {
    val own = bucketOf(weight)
    return FontFamily(
        buckets.map { bucket ->
            Font(
                R.font.google_sans_flex,
                weight = bucket,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(if (bucket == own) weight else bucket.weight),
                    FontVariation.width(width),
                    FontVariation.Setting("ROND", round),
                    FontVariation.Setting("opsz", opticalSize),
                ),
            )
        },
    )
}

private fun style(
    weight: Int,
    width: Float,
    round: Float,
    size: Int,
    lineHeight: Int,
    letterSpacing: Float = 0f,
) = TextStyle(
    fontFamily = gsFlex(weight, width, round, size.toFloat()),
    fontWeight = bucketOf(weight),
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
)

/**
 * Five-size expressive button scale dimensions for reuse across the app.
 */
object ButtonScale {
    val xSmall = 28.sp   // Icon-only action buttons
    val small = 32.sp    // Secondary card actions
    val medium = 40.sp   // Standard actions ("Add Data")
    val large = 48.sp    // Primary CTA ("Log Today")
    val xLarge = 56.sp   // Hero buttons on home screen
}

// Sizes are Solene's own, so screens keep their layout. Axes follow LastWave per role.
val SoleneTypography = Typography(
    displayLarge = style(760, 122f, 42f, 40, 48, -0.25f),
    displayMedium = style(740, 120f, 40f, 34, 42),
    displaySmall = style(720, 118f, 38f, 28, 36),

    headlineLarge = style(800, 122f, 40f, 26, 34),
    headlineMedium = style(780, 120f, 38f, 22, 30),
    headlineSmall = style(760, 116f, 36f, 20, 28),

    titleLarge = style(640, 110f, 30f, 18, 26),
    titleMedium = style(600, 106f, 28f, 16, 24, 0.15f),
    titleSmall = style(580, 105f, 26f, 14, 20, 0.1f),

    bodyLarge = style(440, 102f, 18f, 16, 24, 0.5f),
    bodyMedium = style(430, 102f, 18f, 14, 20, 0.25f),
    bodySmall = style(420, 100f, 16f, 12, 16, 0.4f),

    labelLarge = style(680, 108f, 46f, 14, 20, 0.1f),
    labelMedium = style(660, 108f, 44f, 12, 16, 0.5f),
    labelSmall = style(660, 108f, 44f, 10, 14, 0.5f),
)
