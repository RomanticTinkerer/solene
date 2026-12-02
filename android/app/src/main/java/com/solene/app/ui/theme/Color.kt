package com.solene.app.ui.theme

import androidx.compose.ui.graphics.Color

/** Solene's brand purple. The default seed colour below Android 12. */
val SolenePurple = Color(0xFF6750A4)

/** Seed colours offered on the Appearance screen, purple first. */
val SeedSwatches = listOf(
    "Solene purple" to SolenePurple,
    "Rose" to Color(0xFFE8467C),
    "Coral" to Color(0xFFFF6F5B),
    "Amber" to Color(0xFFFFB300),
    "Lime" to Color(0xFF9CCC3C),
    "Teal" to Color(0xFF00A39A),
    "Sky" to Color(0xFF3BA7F5),
    "Indigo" to Color(0xFF3F51B5),
    "Violet" to Color(0xFF8E44EC),
    "Magenta" to Color(0xFFD81B9C),
    "Sand" to Color(0xFFC8A97E),
    "Graphite" to Color(0xFF5F6368),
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
