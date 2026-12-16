package com.solene.app.data.importers

import com.solene.app.domain.model.CycleDay

/** Days read from another app's export, plus how many entries had no Solene field to go into. */
data class AppImport(
    val source: String,
    val days: List<CycleDay>,
    val skippedEntries: Int,
)

/** A drip CSV, a Clue export, or a Flo export, or null when the file is none of those. */
fun parseOtherAppExport(raw: String): AppImport? = parseDripCsv(raw) ?: parseClueExport(raw) ?: FloImport.parse(raw)

fun appImportPrompt(import: AppImport): String =
    "Import ${dayCount(import.days.size)} from ${import.source}? Days you already logged are kept."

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
    }
}

private fun dayCount(n: Int) = "$n ${if (n == 1) "day" else "days"}"

/** Joins note parts with a blank line, null when every part is blank. */
internal fun joinNotes(parts: List<String?>): String? =
    parts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n\n").ifEmpty { null }
