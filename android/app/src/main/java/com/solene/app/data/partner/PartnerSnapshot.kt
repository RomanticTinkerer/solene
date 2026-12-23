package com.solene.app.data.partner

import com.solene.app.data.insights.FERTILE_DAYS_BEFORE_OVULATION
import com.solene.app.data.insights.displayLabel
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.repository.CycleRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * What the tracker shares, as one moment in time. Fields the tracker didn't share are
 * left out of the JSON, never written as null. Notes are never part of it.
 */
@Serializable
data class PartnerSnapshot(
    val v: Int = VERSION,
    /** When the tracker made it, ISO offset date-time. */
    val at: String,
    /** Cycle day on [at]. 0 means there's nothing to show right now, and then nothing else is set. */
    val day: Int,
    /** 1, 2 or 3 from the fertility rules. */
    val phase: Int? = null,
    /** Predicted next period start, ISO date. */
    val period: String? = null,
    /** First and last day of the estimated fertile window. */
    val fertile: List<String>? = null,
    /** Today's logged pain and symptoms, as labels. */
    val symptoms: List<String>? = null,
    /** True when the tracker logged a period bleed on [at]'s date. */
    val bleeding: Boolean? = null,
    /** Pregnancy week on [at], only while pregnancy mode is on. */
    val week: Int? = null,
) {
    fun atTime(): OffsetDateTime = OffsetDateTime.parse(at)

    /** The tracker has no cycle day and shares no week, like after a pregnancy. Takes away what was shown before. */
    val nothingToShow: Boolean get() = day < 1

    companion object {
        const val VERSION = 1
        private val json = Json {
            encodeDefaults = true
            explicitNulls = false
            ignoreUnknownKeys = true
        }

        fun toJson(snapshot: PartnerSnapshot): String = json.encodeToString(serializer(), snapshot)

        /** Null for anything that isn't a well-formed snapshot. Check [v] before trusting the rest. */
        fun fromJson(raw: String): PartnerSnapshot? = runCatching {
            json.decodeFromString(serializer(), raw).also { it.atTime() }
        }.getOrNull()
    }
}

/** The per-field toggles on the tracker's phone. Cycle day always goes out. */
enum class ShareField(val key: String, val default: Boolean, val label: String) {
    PHASE("partner_share_phase", true, "Cycle phase"),
    NEXT_PERIOD("partner_share_next_period", true, "Next period estimate"),
    ON_PERIOD("partner_share_on_period", true, "Whether you're on your period"),
    FERTILE_WINDOW("partner_share_fertile_window", false, "Fertile window"),
    SYMPTOMS("partner_share_symptoms", false, "Today's symptoms"),
    PREGNANCY("partner_share_pregnancy", false, "Pregnancy week"),
}

object PartnerSnapshotBuilder {
    /** Pure. Only fields in [shared] make it in. Without a cycle day or a shared week it's [PartnerSnapshot.nothingToShow]. */
    fun build(
        now: OffsetDateTime,
        cycleDay: Int?,
        fertility: FertilityStatus?,
        fertileWindow: ClosedRange<LocalDate>?,
        today: CycleDay?,
        pregnancyWeek: Int?,
        shared: Set<ShareField>,
    ): PartnerSnapshot {
        fun <T> ShareField.take(value: T?): T? = value?.takeIf { this in shared }
        val at = now.withNano(0).toString()
        val week = ShareField.PREGNANCY.take(pregnancyWeek)
        // Pregnancy pauses the cycle day, so the shared week stands in for it.
        val day = cycleDay?.takeIf { it >= 1 } ?: week?.let { it * 7 + 1 } ?: return PartnerSnapshot(at = at, day = 0)
        val bleeding = today?.bleeding?.takeIf { !today.bleedingExcluded && it != BleedingIntensity.SPOTTING } != null
        return PartnerSnapshot(
            at = at,
            day = day,
            phase = ShareField.PHASE.take(fertility?.takeIf { it.fertilityTracked }?.phase?.takeIf { it in 1..3 }),
            period = ShareField.NEXT_PERIOD.take(fertility?.predictedNextPeriod?.toString()),
            fertile = ShareField.FERTILE_WINDOW.take(fertileWindow?.let { listOf(it.start.toString(), it.endInclusive.toString()) }),
            symptoms = ShareField.SYMPTOMS.take(
                today?.let { (it.pain + it.symptoms + it.moods + it.pregnancySymptoms).map { s -> s.displayLabel() }.distinct() }
                    ?.takeIf { it.isNotEmpty() },
            ),
            bleeding = if (pregnancyWeek != null) null else ShareField.ON_PERIOD.take(bleeding),
            week = week,
        )
    }

    /** Reads what [repository] knows right now and builds the snapshot to send. */
    fun current(repository: CycleRepository, now: OffsetDateTime, shared: Set<ShareField>): PartnerSnapshot {
        val date = now.toLocalDate()
        val fertility = repository.getFertilityStatus()
        val window = predictedOvulation(repository, date)
            ?.let { it.minusDays(FERTILE_DAYS_BEFORE_OVULATION)..it }
        val week = PregnancyDates.parseDate(repository.getActivePregnancy()?.dueDate)
            ?.let { PregnancyDates.gestationalAge(it, date)?.weeks }
        return build(now, repository.getCurrentCycleDayNumber(), fertility, window, repository.getTodayCycleDay(), week, shared)
    }
}
