package com.solene.app.data.importers

import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.domain.model.CycleDay

/**
 * Days read from an export, plus how many entries had no Solene field to go into. Only
 * Solene's own CSV fills the pregnancy lists.
 */
data class AppImport(
    val source: String,
    val days: List<CycleDay>,
    val skippedEntries: Int,
    val pregnancies: List<PregnancyRecord> = emptyList(),
    val contractionSessions: List<ContractionSession> = emptyList(),
    val kickSessions: List<KickSession> = emptyList(),
) {
    val hasPregnancyData: Boolean
        get() = pregnancies.isNotEmpty() || contractionSessions.isNotEmpty() || kickSessions.isNotEmpty()
}

/**
 * Solene's own CSV, a drip CSV, a Clue export, or a Flo export, or null when the file is none of those.
 * Solene goes first, because its columns also look like a Flo CSV.
 */
fun parseOtherAppExport(raw: String): AppImport? =
    parseSoleneCsv(raw) ?: parseDripCsv(raw) ?: parseClueExport(raw) ?: FloImport.parse(raw)

fun appImportPrompt(import: AppImport): String {
    val parts = listOfNotNull(
        dayCount(import.days.size).takeIf { import.days.isNotEmpty() || !import.hasPregnancyData },
        count(import.pregnancies.size, "pregnancy", "pregnancies"),
        count(import.contractionSessions.size, "contraction session", "contraction sessions"),
        count(import.kickSessions.size, "kick session", "kick sessions"),
    )
    val what = if (parts.size == 1) parts.single() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    return "Import $what from ${import.source}? Days you already logged are kept."
}

fun appImportResult(saved: Int, import: AppImport): String {
    val kept = import.days.size - saved
    val skipped = import.skippedEntries
    return buildString {
        append("Imported ${dayCount(saved)}.")
        if (skipped > 0) {
            append(" $skipped ${if (skipped == 1) "entry" else "entries"} couldn't be matched ")
            append(if (skipped == 1) "and was skipped." else "and were skipped.")
        }
        if (kept > 0) append(" ${dayCount(kept)} you already logged ${if (kept == 1) "was" else "were"} kept.")
        if (import.hasPregnancyData) append(" Pregnancies, contractions and kicks that weren't here yet were added.")
    }
}

private fun dayCount(n: Int) = "$n ${if (n == 1) "day" else "days"}"

private fun count(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"

/** Joins note parts with a blank line, null when every part is blank. */
internal fun joinNotes(parts: List<String?>): String? =
    parts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n\n").ifEmpty { null }
