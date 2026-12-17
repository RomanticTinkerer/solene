package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.text.ResText
import com.solene.app.text.plural
import com.solene.app.text.text
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.Symptom
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

const val PMS_LOOKBACK_DAYS = 10
const val MIN_PMS_CYCLES = 3
const val PMS_UPCOMING_DAYS = 3

private val pmsDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

/** Symptoms, pain, and moods that count as PMS logs before a period. */
object PmsLogSet {
    val moods: Set<Mood> = setOf(
        Mood.SAD,
        Mood.ANXIOUS,
        Mood.TIRED,
        Mood.IRRITABLE,
        Mood.UNMOTIVATED,
    )
    val pain: Set<PainType> = setOf(
        PainType.BLOATING,
        PainType.BREAST_TENDERNESS,
        PainType.HEADACHE,
        PainType.CRAMPS,
    )
    val symptoms: Set<Symptom> = setOf(
        Symptom.ACNE,
        Symptom.CRAVINGS,
        Symptom.INSOMNIA,
    )

    fun matches(day: CycleDay): Boolean =
        day.moods.any { it in moods } ||
            day.pain.any { it in pain } ||
            day.symptoms.any { it in symptoms }
}

/**
 * Median number of days before the next period when PMS logs first start,
 * looking up to [PMS_LOOKBACK_DAYS] days back in each complete cycle.
 * Returns null until at least [MIN_PMS_CYCLES] cycles have a matching log.
 */
fun personalPmsLeadDays(
    loggedDays: List<CycleDay>,
    completedCycles: List<CompletedCycle>,
): Int? {
    if (completedCycles.size < MIN_PMS_CYCLES) return null
    val pmsDates = loggedDays.asSequence()
        .filter { PmsLogSet.matches(it) }
        .mapTo(HashSet()) { it.date }
    if (pmsDates.isEmpty()) return null

    val leads = completedCycles.mapNotNull { cycle ->
        if (cycle.length <= 0) return@mapNotNull null
        val nextStart = cycle.start.plusDays(cycle.length.toLong())
        val earliestLookback = maxOf(cycle.start, nextStart.minusDays(PMS_LOOKBACK_DAYS.toLong()))
        val maxLead = ChronoUnit.DAYS.between(earliestLookback, nextStart).toInt()
        (maxLead downTo 1).firstOrNull { lead ->
            nextStart.minusDays(lead.toLong()) in pmsDates
        }
    }
    if (leads.size < MIN_PMS_CYCLES) return null

    val sorted = leads.sorted()
    val mid = sorted.size / 2
    val median = if (sorted.size % 2 == 1) {
        sorted[mid].toDouble()
    } else {
        (sorted[mid - 1] + sorted[mid]) / 2.0
    }
    return median.roundToInt()
}

/**
 * Text shown on Home for the personal PMS window, or null when nothing applies.
 */
fun pmsWindowMessage(
    today: LocalDate,
    predictedNextPeriod: LocalDate?,
    leadDays: Int?,
    isPregnant: Boolean = false,
): ResText? {
    if (isPregnant || predictedNextPeriod == null || leadDays == null || leadDays <= 0) return null
    val windowStart = predictedNextPeriod.minusDays(leadDays.toLong())
    val windowEnd = predictedNextPeriod.minusDays(1)
    return when {
        !today.isBefore(windowStart) && !today.isAfter(windowEnd) ->
            plural(R.plurals.insight_pms_lead, leadDays, leadDays)
        today.isBefore(windowStart) &&
            ChronoUnit.DAYS.between(today, windowStart) <= PMS_UPCOMING_DAYS ->
            text(R.string.insight_pms_around, windowStart.format(pmsDateFormatter))
        else -> null
    }
}
