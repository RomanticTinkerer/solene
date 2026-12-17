package com.solene.app.data.pregnancy

import androidx.annotation.StringRes
import com.solene.app.R
import kotlin.math.abs

data class PregnancyWeekEntry(
    val week: Int,
    @StringRes val size: Int,
    @StringRes val baby: Int,
    @StringRes val you: Int,
    @StringRes val tip: Int? = null,
)

data class PregnancyWeekGuide(
    val sources: List<String> = emptyList(),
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

    companion object {
        const val MIN_WEEK = 4
        const val MAX_WEEK = 42
    }
}

object PregnancyWeeks {
    val sources = listOf(
        "https://www.nhs.uk/pregnancy/week-by-week/",
        "https://www.nhs.uk/start-for-life/pregnancy/week-by-week-guide-to-pregnancy/",
        "https://www.acog.org/womens-health/faqs/how-your-fetus-grows-during-pregnancy",
    )

    private val entries = listOf(
        PregnancyWeekEntry(4, R.string.week_4_size, R.string.week_4_baby, R.string.week_4_you, null),
        PregnancyWeekEntry(5, R.string.week_5_size, R.string.week_5_baby, R.string.week_5_you, R.string.week_5_tip),
        PregnancyWeekEntry(6, R.string.week_6_size, R.string.week_6_baby, R.string.week_6_you, R.string.week_6_tip),
        PregnancyWeekEntry(7, R.string.week_7_size, R.string.week_7_baby, R.string.week_7_you, null),
        PregnancyWeekEntry(8, R.string.week_8_size, R.string.week_8_baby, R.string.week_8_you, R.string.week_8_tip),
        PregnancyWeekEntry(9, R.string.week_9_size, R.string.week_9_baby, R.string.week_9_you, null),
        PregnancyWeekEntry(10, R.string.week_10_size, R.string.week_10_baby, R.string.week_10_you, R.string.week_10_tip),
        PregnancyWeekEntry(11, R.string.week_11_size, R.string.week_11_baby, R.string.week_11_you, null),
        PregnancyWeekEntry(12, R.string.week_12_size, R.string.week_12_baby, R.string.week_12_you, R.string.week_12_tip),
        PregnancyWeekEntry(13, R.string.week_13_size, R.string.week_13_baby, R.string.week_13_you, null),
        PregnancyWeekEntry(14, R.string.week_14_size, R.string.week_14_baby, R.string.week_14_you, null),
        PregnancyWeekEntry(15, R.string.week_15_size, R.string.week_15_baby, R.string.week_15_you, null),
        PregnancyWeekEntry(16, R.string.week_16_size, R.string.week_16_baby, R.string.week_16_you, R.string.week_16_tip),
        PregnancyWeekEntry(17, R.string.week_17_size, R.string.week_17_baby, R.string.week_17_you, null),
        PregnancyWeekEntry(18, R.string.week_18_size, R.string.week_18_baby, R.string.week_18_you, R.string.week_18_tip),
        PregnancyWeekEntry(19, R.string.week_19_size, R.string.week_19_baby, R.string.week_19_you, null),
        PregnancyWeekEntry(20, R.string.week_20_size, R.string.week_20_baby, R.string.week_20_you, R.string.week_20_tip),
        PregnancyWeekEntry(21, R.string.week_21_size, R.string.week_21_baby, R.string.week_21_you, null),
        PregnancyWeekEntry(22, R.string.week_22_size, R.string.week_22_baby, R.string.week_22_you, null),
        PregnancyWeekEntry(23, R.string.week_23_size, R.string.week_23_baby, R.string.week_23_you, null),
        PregnancyWeekEntry(24, R.string.week_24_size, R.string.week_24_baby, R.string.week_24_you, R.string.week_24_tip),
        PregnancyWeekEntry(25, R.string.week_25_size, R.string.week_25_baby, R.string.week_25_you, R.string.week_25_tip),
        PregnancyWeekEntry(26, R.string.week_26_size, R.string.week_26_baby, R.string.week_26_you, null),
        PregnancyWeekEntry(27, R.string.week_27_size, R.string.week_27_baby, R.string.week_27_you, null),
        PregnancyWeekEntry(28, R.string.week_28_size, R.string.week_28_baby, R.string.week_28_you, R.string.week_28_tip),
        PregnancyWeekEntry(29, R.string.week_29_size, R.string.week_29_baby, R.string.week_29_you, null),
        PregnancyWeekEntry(30, R.string.week_30_size, R.string.week_30_baby, R.string.week_30_you, R.string.week_30_tip),
        PregnancyWeekEntry(31, R.string.week_31_size, R.string.week_31_baby, R.string.week_31_you, null),
        PregnancyWeekEntry(32, R.string.week_32_size, R.string.week_32_baby, R.string.week_32_you, R.string.week_32_tip),
        PregnancyWeekEntry(33, R.string.week_33_size, R.string.week_33_baby, R.string.week_33_you, null),
        PregnancyWeekEntry(34, R.string.week_34_size, R.string.week_34_baby, R.string.week_34_you, R.string.week_34_tip),
        PregnancyWeekEntry(35, R.string.week_35_size, R.string.week_35_baby, R.string.week_35_you, null),
        PregnancyWeekEntry(36, R.string.week_36_size, R.string.week_36_baby, R.string.week_36_you, R.string.week_36_tip),
        PregnancyWeekEntry(37, R.string.week_37_size, R.string.week_37_baby, R.string.week_37_you, R.string.week_37_tip),
        PregnancyWeekEntry(38, R.string.week_38_size, R.string.week_38_baby, R.string.week_38_you, R.string.week_38_tip),
        PregnancyWeekEntry(39, R.string.week_39_size, R.string.week_39_baby, R.string.week_39_you, null),
        PregnancyWeekEntry(40, R.string.week_40_size, R.string.week_40_baby, R.string.week_40_you, R.string.week_40_tip),
        PregnancyWeekEntry(41, R.string.week_41_size, R.string.week_41_baby, R.string.week_41_you, R.string.week_41_tip),
        PregnancyWeekEntry(42, R.string.week_42_size, R.string.week_42_baby, R.string.week_42_you, R.string.week_42_tip),
    )

    fun guide(): PregnancyWeekGuide = PregnancyWeekGuide(sources, entries)

    fun load(context: android.content.Context): PregnancyWeekGuide = guide()
}
