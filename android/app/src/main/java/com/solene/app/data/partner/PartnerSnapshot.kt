package com.solene.app.data.partner

import android.content.Context
import androidx.annotation.StringRes
import com.solene.app.R
import com.solene.app.data.datastore.pregnancyPreviewSnapshotFile
import com.solene.app.data.insights.FERTILE_DAYS_BEFORE_OVULATION
import com.solene.app.data.insights.displayLabel
import com.solene.app.data.insights.fertileToday
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.repository.CycleRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/**
 * What the tracker shares, as one moment in time. Fields the tracker didn't share are
 * left out of the JSON, never written as null. Notes are never part of it.
 */
@Serializable
data class PartnerSnapshot(
    val v: Int = VERSION,
    /** When the tracker made it, ISO offset date-time. */
    val at: String,
    /**
     * Cycle day on [at], or with a [week] the day of the pregnancy, 1 being the first (2.0.0 sends the week's first day).
     * 0 means there's nothing to show right now, and then nothing else is set.
     */
    val day: Int,
    /** 1, 2 or 3 from the fertility rules, 2 only on a day Home calls fertile. */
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

    /** Full days into the pregnancy on [date], counted on from [at]. Null when no week is shared. */
    fun pregnancyDays(date: LocalDate): Int? {
        val week = week ?: return null
        val intoWeek = (day - 1 - week * 7).takeIf { it in 0..6 } ?: 0
        // This phone's clock can be behind the tracker's. That doesn't make the pregnancy younger.
        val since = ChronoUnit.DAYS.between(atTime().toLocalDate(), date).coerceAtLeast(0)
        return week * 7 + intoWeek + since.toInt()
    }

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
enum class ShareField(val key: String, val default: Boolean, @StringRes val label: Int) {
    PHASE("partner_share_phase", true, R.string.partner_field_phase),
    NEXT_PERIOD("partner_share_next_period", true, R.string.partner_field_next_period),
    ON_PERIOD("partner_share_on_period", true, R.string.partner_field_on_period),
    FERTILE_WINDOW("partner_share_fertile_window", false, R.string.partner_field_fertile_window),
    SYMPTOMS("partner_share_symptoms", false, R.string.partner_field_symptoms),
    PREGNANCY("partner_share_pregnancy", false, R.string.partner_field_pregnancy),
}

object PartnerSnapshotBuilder {
    /** Pure. Only fields in [shared] make it in. Without a cycle day or a shared week it's [PartnerSnapshot.nothingToShow]. */
    fun build(
        now: OffsetDateTime,
        cycleDay: Int?,
        fertility: FertilityStatus?,
        fertileToday: Boolean,
        fertileWindow: ClosedRange<LocalDate>?,
        today: CycleDay?,
        pregnancy: PregnancyDates.GestationalAge?,
        shared: Set<ShareField>,
        /** Today belongs to a period, the same days her Calendar calls one ([CycleRepository.getPeriodDays]). */
        onPeriod: Boolean = false,
    ): PartnerSnapshot {
        fun <T> ShareField.take(value: T?): T? = value?.takeIf { this in shared }
        // Two changes can fall in the same second, and a phone only takes an update that's newer than its last one.
        val at = now.truncatedTo(ChronoUnit.MILLIS).toString()
        val age = ShareField.PREGNANCY.take(pregnancy)
        // Pregnancy pauses the cycle day, so the day of the pregnancy stands in for it.
        val day = age?.let { it.weeks * 7 + it.days + 1 } ?: cycleDay?.takeIf { it >= 1 } ?: return PartnerSnapshot(at = at, day = 0)
        // Any phase gives the fertile days away, even the last one: the day it starts, they've just ended.
        val phase = fertility?.takeIf { it.fertilityTracked && ShareField.FERTILE_WINDOW in shared }?.phase
            ?.takeIf { it == 1 || it == 3 || (it == 2 && fertileToday) }
        return PartnerSnapshot(
            at = at,
            day = day,
            phase = ShareField.PHASE.take(phase),
            period = ShareField.NEXT_PERIOD.take(fertility?.predictedNextPeriod?.toString()),
            fertile = ShareField.FERTILE_WINDOW.take(fertileWindow?.let { listOf(it.start.toString(), it.endInclusive.toString()) }),
            symptoms = ShareField.SYMPTOMS.take(
                today?.let { (it.pain + it.symptoms + it.moods + it.pregnancySymptoms).map { s -> s.displayLabel() }.distinct() }
                    ?.takeIf { it.isNotEmpty() },
            ),
            bleeding = if (pregnancy != null) null else ShareField.ON_PERIOD.take(onPeriod),
            week = age?.weeks,
        )
    }

    /**
     * Reads what [repository] knows right now and builds the snapshot to send. Null while the developer
     * pregnancy preview is on, because the repository has a made-up pregnancy then.
     */
    fun current(context: Context, repository: CycleRepository, now: OffsetDateTime, shared: Set<ShareField>): PartnerSnapshot? {
        if (pregnancyPreviewSnapshotFile(context).isFile) return null
        val date = now.toLocalDate()
        val fertility = repository.getFertilityStatus()
        val window = predictedOvulation(repository, date)
            ?.let { it.minusDays(FERTILE_DAYS_BEFORE_OVULATION)..it }
        val pregnancy = repository.getActivePregnancy()?.let { PregnancyDates.gestationalAge(it, date) }
        return build(
            now = now,
            cycleDay = repository.getCurrentCycleDayNumber(),
            fertility = fertility,
            fertileToday = fertileToday(repository, date) != null,
            fertileWindow = window,
            today = repository.getTodayCycleDay(),
            pregnancy = pregnancy,
            shared = shared,
            onPeriod = date in repository.getPeriodDays(),
        )
    }
}
