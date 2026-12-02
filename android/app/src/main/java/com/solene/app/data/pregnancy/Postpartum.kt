package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What Home shows in the weeks after a pregnancy ends. [week] is null after a loss. */
data class AfterPregnancyInfo(
    val week: Int?,
    val lines: List<String>,
    val articleId: String,
    val articleLabel: String,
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

    fun info(records: List<PregnancyRecord>, today: LocalDate, breastfeeding: Boolean): AfterPregnancyInfo? {
        if (records.any { it.isActive }) return null
        val last = records.maxByOrNull { it.endedDate.orEmpty() } ?: return null
        if (last.hideAfterEnd) return null
        val ended = PregnancyDates.parseDate(last.endedDate) ?: return null
        val days = ChronoUnit.DAYS.between(ended, today)
        if (days < 0) return null
        return when (last.outcome) {
            BIRTH -> if (days <= BIRTH_DAYS) afterBirth(weekAfter(ended, today), breastfeeding) else null
            LOSS -> if (days <= LOSS_DAYS) afterLoss() else null
            else -> null
        }
    }

    private fun afterBirth(week: Int, breastfeeding: Boolean) = AfterPregnancyInfo(
        week = week,
        lines = listOfNotNull(
            "Bleeding after birth (lochia) is normal for up to about 6 weeks and gets lighter over time. " +
                "Get help from a doctor or midwife urgently if you soak a pad in an hour, pass large clots, " +
                "have a fever or notice bad-smelling discharge.",
            if (breastfeeding) {
                "Periods can take months to come back while breastfeeding. You can still get pregnant before your first period."
            } else {
                "Your first period often comes back 5 to 8 weeks after birth. You can still get pregnant before it."
            },
            if (week >= 6) "Your 6 week check is a good time to talk about contraception and how you feel." else null,
            "Baby blues are common in the first two weeks. If low mood lasts longer, talk to your doctor or health visitor.",
        ),
        articleId = "after-birth",
        articleLabel = "After birth: your body and periods",
        breastfeeding = breastfeeding,
    )

    private fun afterLoss() = AfterPregnancyInfo(
        week = null,
        lines = listOf(
            "We're sorry for your loss. Bleeding can last a few weeks. Your period usually returns in 4 to 8 weeks.",
        ),
        articleId = "pregnancy-loss",
        articleLabel = "After a pregnancy loss",
    )
}
