package com.solene.app.data.pregnancy

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

@Serializable
data class PregnancyWeekEntry(
    val week: Int,
    val size: String,
    val baby: String,
    val you: String,
    val tip: String? = null,
)

@Serializable
data class PregnancyWeekGuide(
    val sources: List<String> = emptyList(),
    val earlyNote: String = EARLY_NOTE_DEFAULT,
    val weeks: List<PregnancyWeekEntry>,
) {
    init {
        require(weeks.isNotEmpty()) { "Pregnancy week guide must contain at least one entry" }
    }

    /** Returns the entry for [week], clamping below [MIN_WEEK] and above [MAX_WEEK]. */
    fun entryForWeek(week: Int): PregnancyWeekEntry {
        val clamped = week.coerceIn(MIN_WEEK, MAX_WEEK)
        return weeks.firstOrNull { it.week == clamped }
            ?: weeks.minBy { abs(it.week - clamped) }
    }

    /** Returns the dating note for weeks before [MIN_WEEK], or null from week 4 onward. */
    fun earlyNoteForWeek(week: Int): String? =
        if (week < MIN_WEEK) earlyNote else null

    companion object {
        const val MIN_WEEK = 4
        const val MAX_WEEK = 42
        const val EARLY_NOTE_DEFAULT =
            "Your pregnancy is counted from the first day of your last period."
    }
}

object PregnancyWeeks {
    private const val ASSET_PATH = "pregnancy/weeks.json"
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): PregnancyWeekGuide =
        json.decodeFromString<PregnancyWeekGuide>(raw)

    fun load(context: Context): PregnancyWeekGuide =
        context.assets.open(ASSET_PATH).bufferedReader().use { parse(it.readText()) }
}
