package com.solene.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.solene.app.R

/** Solene's brand purple. The default seed colour below Android 12. */
val SolenePurple = Color(0xFF6750A4)

/** Seed colours offered on the Appearance screen, purple first. */
val SeedSwatches = listOf(
    R.string.theme_seed_purple to SolenePurple,
    R.string.theme_seed_rose to Color(0xFFE8467C),
    R.string.theme_seed_coral to Color(0xFFFF6F5B),
    R.string.theme_seed_amber to Color(0xFFFFB300),
    R.string.theme_seed_lime to Color(0xFF9CCC3C),
    R.string.theme_seed_teal to Color(0xFF00A39A),
    R.string.theme_seed_sky to Color(0xFF3BA7F5),
    R.string.theme_seed_indigo to Color(0xFF3F51B5),
    R.string.theme_seed_violet to Color(0xFF8E44EC),
    R.string.theme_seed_magenta to Color(0xFFD81B9C),
    R.string.theme_seed_sand to Color(0xFFC8A97E),
    R.string.theme_seed_graphite to Color(0xFF5F6368),
)

// — Symptom tracking indicator colors (matching original drip icon colors) —
object SymptomColors {
    val bleeding = Color(0xFFC3000D)
    val mucus = Color(0xFF6A7B98)
    val cervix = Color(0xFFDBB40C)
    val sex = Color(0xFF6F2565)
    val desire = Color(0xFF9E346C)
    val pain = Color(0xFFBCCD67)
    val mood = Color(0xFFBC6642)
    val note = Color(0xFF6CA299)
}
