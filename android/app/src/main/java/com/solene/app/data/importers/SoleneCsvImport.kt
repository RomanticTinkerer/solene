package com.solene.app.data.importers

import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.normalizeTag
import kotlinx.coroutines.flow.first

/*
 * Solene's own spreadsheet, written by buildCsvExport: a row per day, then a block with its own
 * header for pregnancies, contractions and kicks. Columns are found by name, so files from older
 * versions, which had fewer of them, read too.
 *
 * It doesn't say whether a last period was counted back from a due date, or when a period came
 * back after a pregnancy. Those stay at their defaults.
 */

private const val PREGNANCIES = "pregnancy_id"
private const val CONTRACTIONS = "contraction_session_id"
private const val KICKS = "kick_session_id"

/** Null when [raw] is not Solene's own CSV. */
internal fun parseSoleneCsv(raw: String): AppImport? {
    val rows = parseCsv(raw.removePrefix("\uFEFF"))
    var header = rows.firstOrNull().orEmpty().map { it.trim() }
    // In every version of the export, and in no other app's.
    if (header.firstOrNull() != "date" || "cycle_day" !in header || "temperature_excluded" !in header) return null

    val days = mutableListOf<CycleDay>()
    val pregnancies = mutableListOf<PregnancyRecord>()
    val contractions = mutableListOf<ContractionSession>()
    val kicks = mutableListOf<KickSession>()
    var skipped = 0
    for (cells in rows.drop(1)) {
        if (cells.all { it.isBlank() }) continue
        if (cells.first().trim() in setOf(PREGNANCIES, CONTRACTIONS, KICKS)) {
            header = cells.map { it.trim() }
            continue
        }
        val row = SoleneRow(header.zip(cells).toMap())
        val read = when (header.first()) {
            PREGNANCIES -> row.pregnancy()?.let(pregnancies::add)
            CONTRACTIONS -> row.contraction()?.let(contractions::add)
            KICKS -> row.kicks()?.let(kicks::add)
            else -> row.day()?.let(days::add)
        }
        skipped += row.skipped
        if (read == null) skipped++
    }
    return AppImport(
        source = "Solene",
        days = days.filter { it.hasData() }.distinctBy { it.date },
        skippedEntries = skipped,
        pregnancies = pregnancies,
        // One row per contraction, so a session comes back from all of its rows.
        contractionSessions = contractions.groupBy { it.id }.values.map { parts ->
            parts.first().copy(entries = parts.flatMap { it.entries })
        },
        kickSessions = kicks,
    )
}

private class SoleneRow(private val cells: Map<String, String>) {
    /** Values that couldn't be read. A row that can't be read at all is counted by the caller. */
    var skipped = 0

    private fun text(name: String) = cells[name]?.trim()?.ifEmpty { null }
    private fun flag(name: String) = text(name).equals("true", ignoreCase = true)

    private inline fun <reified E : Enum<E>> named(value: String?): E? {
        val name = value?.trim()?.ifEmpty { null } ?: return null
        return enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) }.also { if (it == null) skipped++ }
    }

    private inline fun <reified E : Enum<E>> one(name: String): E? = named<E>(cells[name])
    private inline fun <reified E : Enum<E>> many(name: String): List<E> =
        cells[name].orEmpty().split(';').mapNotNull { named<E>(it) }

    fun day(): CycleDay? {
        val date = PregnancyDates.parseDate(text("date")) ?: return null
        val cervix = cells["cervix"].orEmpty().split('/')
        return CycleDay(
            date = date,
            cycleDayNumber = text("cycle_day")?.toIntOrNull(),
            bleeding = one<BleedingIntensity>("bleeding"),
            bleedingExcluded = flag("bleeding_excluded"),
            periodStarted = flag("period_started"),
            periodProducts = many("period_products"),
            temperature = text("temperature")?.let { value -> value.toDoubleOrNull().also { if (it == null) skipped++ } },
            temperatureExcluded = flag("temperature_excluded"),
            mucus = one<MucusQuality>("mucus"),
            cervix = CervixState(
                opening = named<CervixOpening>(cervix.getOrNull(0)),
                firmness = named<CervixFirmness>(cervix.getOrNull(1)),
                position = named<CervixPosition>(cervix.getOrNull(2)),
            ).takeUnless { it.isEmpty() },
            moods = many("mood"),
            pain = many("pain"),
            symptoms = many("symptoms"),
            medication = many("medication"),
            exercise = many("exercise"),
            desire = one<DesireLevel>("desire"),
            note = cells["note"]?.takeIf { it.isNotBlank() },
            tags = cells["tags"].orEmpty().split(';').mapNotNull { normalizeTag(it) },
            sex = one<SexActivity>("sex"),
            ovulationTest = one<TestResult>("ovulation_test"),
            pregnancyTest = one<TestResult>("pregnancy_test"),
            pregnancySymptoms = many("pregnancy_symptoms"),
        )
    }

    fun pregnancy(): PregnancyRecord? {
        val lastPeriod = text("last_period_date")
        val due = text("due_date")
        val ended = text("ended_date")
        // An end date that can't be read must not turn it back into a running pregnancy.
        if ((listOf(lastPeriod, due) + listOfNotNull(ended)).any { PregnancyDates.parseDate(it) == null }) return null
        return PregnancyRecord(
            id = text(PREGNANCIES) ?: return null,
            lastPeriodDate = lastPeriod!!,
            dueDate = due!!,
            endedDate = ended,
            hideAfterEnd = flag("hide_after_end"),
            outcome = text("outcome"),
            // Files from before these two columns read as they did then.
            lastPeriodCounted = flag("last_period_counted"),
            periodBackDate = text("period_back_date")?.takeIf { PregnancyDates.parseDate(it) != null },
        )
    }

    /** The session with only this row's contraction in it. */
    fun contraction(): ContractionSession? {
        val start = text("start_epoch_ms")?.toLongOrNull() ?: return null
        val end = text("end_epoch_ms")?.let { it.toLongOrNull() ?: return null }
        return ContractionSession(
            id = text(CONTRACTIONS) ?: return null,
            startedAtEpochMs = text("session_started_epoch_ms")?.toLongOrNull() ?: return null,
            entries = listOf(ContractionEntry(start, end)),
        )
    }

    fun kicks(): KickSession? {
        return KickSession(
            id = text(KICKS) ?: return null,
            startedAtEpochMs = text("started_at_epoch_ms")?.toLongOrNull() ?: return null,
            endedAtEpochMs = text("ended_at_epoch_ms")?.let { it.toLongOrNull() ?: return null },
            count = text("count")?.toIntOrNull() ?: return null,
        )
    }
}

/**
 * Adds the pregnancies, contractions and kicks from [import] that this phone doesn't have yet. What it
 * already has stays as it is. Returns false when a running pregnancy preview can't be ended first.
 */
suspend fun UserPreferencesRepository.addMissingPregnancyData(import: AppImport): Boolean {
    if (!import.hasPregnancyData) return true
    // Ending it later would write over the imported pregnancies.
    if (!endPregnancyPreview()) return false
    val pregnancyIds = realPregnancyRecords().map { it.id }.toSet()
    val contractionIds = contractionSessions.first().map { it.id }.toSet()
    val kickIds = kickSessions.first().map { it.id }.toSet()
    restorePregnancyData(
        import.pregnancies.filterNot { it.id in pregnancyIds },
        import.contractionSessions.filterNot { it.id in contractionIds },
        import.kickSessions.filterNot { it.id in kickIds },
    )
    return true
}
