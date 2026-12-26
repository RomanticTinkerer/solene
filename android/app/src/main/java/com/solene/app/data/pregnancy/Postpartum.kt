package com.solene.app.data.pregnancy

import com.solene.app.R
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.text.ResText
import com.solene.app.text.text
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What Home shows in the weeks after a pregnancy ends. [week] is null after a loss. */
data class AfterPregnancyInfo(
    val week: Int?,
    val lines: List<ResText>,
    val articleId: String,
    @androidx.annotation.StringRes val articleLabel: Int,
    val breastfeeding: Boolean = false,
)

/**
 * Pure logic for the time after a pregnancy ends. Birth: 12 weeks of after-birth notes.
 * Loss: one gentle line for 6 weeks. No outcome: nothing.
 */
object Postpartum {
    const val BIRTH = "birth"
    const val LOSS = "loss"
    const val BIRTH_DAYS = 84L
    const val LOSS_DAYS = 42L

    /** Week 1 runs from the birth day to day 7, so day 84 is the last day of week 12. */
    fun weekAfter(ended: LocalDate, today: LocalDate): Int =
        maxOf(1, ((ChronoUnit.DAYS.between(ended, today) + 6) / 7).toInt())

    /** [periodBack]: a period since the end counts, so the line about when it comes back is left out. */
    fun info(records: List<PregnancyRecord>, today: LocalDate, breastfeeding: Boolean, periodBack: Boolean = false): AfterPregnancyInfo? {
        if (records.any { it.isActive }) return null
        val last = records.maxByOrNull { it.endedDate.orEmpty() } ?: return null
        if (last.hideAfterEnd) return null
        val ended = PregnancyDates.parseDate(last.endedDate) ?: return null
        val days = ChronoUnit.DAYS.between(ended, today)
        if (days < 0) return null
        return when (last.outcome) {
            BIRTH -> if (days <= BIRTH_DAYS) afterBirth(weekAfter(ended, today), breastfeeding, periodBack) else null
            LOSS -> if (days <= LOSS_DAYS) afterLoss() else null
            else -> null
        }
    }

    private fun afterBirth(week: Int, breastfeeding: Boolean, periodBack: Boolean) = AfterPregnancyInfo(
        week = week,
        lines = listOfNotNull(
            text(R.string.post_lochia),
            if (periodBack) null else text(if (breastfeeding) R.string.post_breastfeeding else R.string.post_period_return),
            if (week >= 6) text(R.string.post_six_week) else null,
            text(R.string.post_blues),
        ),
        articleId = "after-birth",
        articleLabel = R.string.post_article,
        breastfeeding = breastfeeding,
    )

    private fun afterLoss() = AfterPregnancyInfo(
        week = null,
        lines = listOf(text(R.string.post_loss)),
        articleId = "pregnancy-loss",
        articleLabel = R.string.post_loss_article,
    )
}
