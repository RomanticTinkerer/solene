package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.SexActivity
import java.time.LocalDate

/*
 * drip. CSV export, database schema 4 (drip 1.x), read from drip's own source on
 * gitlab.com/bloodyhealth/drip: src/lib/import-export/export-to-csv.js and
 * get-csv-column-names.js (one row per day, columns are the schema paths such as
 * "bleeding.value"), src/db/schemas/4.js (fields) and src/components/helpers/labels.js
 * (what each number means). Older schemas 0 to 3 use the same column names with fewer
 * columns, so they parse too. drip lowercases every text value on export.
 *
 * Unknown columns are ignored. Rows with a bad date and values with no Solene field
 * are skipped and counted, never fatal.
 */

private val DRIP_BLEEDING = BleedingIntensity.entries // spotting, light, medium, heavy
private val DRIP_OPENING = listOf(CervixOpening.CLOSED, CervixOpening.MEDIUM, CervixOpening.OPEN)
private val DRIP_FIRMNESS = listOf(CervixFirmness.FIRM, CervixFirmness.SOFT) // hard, soft
private val DRIP_POSITION = listOf(CervixPosition.LOW, CervixPosition.MEDIUM, CervixPosition.HIGH)
private val DRIP_DESIRE = listOf(DesireLevel.LOW, DesireLevel.MEDIUM, DesireLevel.HIGH)

/** drip's computed NFP mucus score (t, Ø, f, S, S+) onto the closest Solene category. */
private val DRIP_NFP_MUCUS = listOf(
    MucusQuality.DRY, MucusQuality.NOTHING, MucusQuality.MOIST, MucusQuality.CREAMY, MucusQuality.EGG_WHITE,
)

private val DRIP_PAIN = mapOf(
    "cramps" to PainType.CRAMPS,
    "headache" to PainType.HEADACHE,
    "migraine" to PainType.HEADACHE,
    "backache" to PainType.BACKACHE,
    "nausea" to PainType.NAUSEA,
    "tenderBreasts" to PainType.BREAST_TENDERNESS,
)

private val DRIP_MOOD = mapOf(
    "happy" to Mood.HAPPY,
    "sad" to Mood.SAD,
    "stressed" to Mood.ANXIOUS,
    "anxious" to Mood.ANXIOUS,
    "balanced" to Mood.CALM,
    "energetic" to Mood.ENERGETIC,
    "fatigue" to Mood.TIRED,
    "angry" to Mood.IRRITABLE,
)

/** Ticked boxes that have no Solene field, counted as skipped. */
private val DRIP_UNMAPPED = listOf("pain.ovulationPain", "pain.other", "mood.fine", "mood.other")

private val DRIP_CONTRACEPTIVES = listOf("condom", "pill", "iud", "patch", "ring", "implant", "diaphragm", "other")

/** Null when [raw] is not a drip CSV export. */
fun parseDripCsv(raw: String): AppImport? {
    val rows = parseCsv(raw.removePrefix("﻿"))
    val header = rows.firstOrNull()?.map { it.trim() } ?: return null
    if (header.firstOrNull() != "date" || header.none { it.startsWith("bleeding.") || it.startsWith("temperature.") }) {
        return null
    }
    var skipped = 0
    val days = mutableListOf<CycleDay>()
    for (row in rows.drop(1)) {
        if (row.all { it.isBlank() }) continue
        val cells = header.zip(row) { name, value -> name to value.trim() }
            .filter { it.second.isNotEmpty() }.toMap()
        val parsed = DripRow(cells)
        parsed.toCycleDay()?.let { days += it }
        skipped += parsed.skipped
    }
    return AppImport("drip", days.filter { it.hasData() }.distinctBy { it.date }, skipped)
}

private class DripRow(private val cells: Map<String, String>) {
    var skipped = 0

    fun str(name: String) = cells[name]
    fun int(name: String) = cells[name]?.toDoubleOrNull()?.toInt()
    fun bool(name: String) = cells[name].equals("true", ignoreCase = true)

    /** The entry at drip's number [name] in [values], counting a number that is out of range. */
    fun <T> pick(name: String, values: List<T>): T? {
        val index = int(name) ?: return null.also { if (name in cells) skipped++ }
        return values.getOrNull(index).also { if (it == null) skipped++ }
    }

    fun toCycleDay(): CycleDay? {
        val date = cells["date"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return null.also { skipped++ }
        val bleeding = pick("bleeding.value", DRIP_BLEEDING)
        val temperature = cells["temperature.value"]?.let { value ->
            value.toDoubleOrNull()?.takeIf { it in 35.0..42.0 }.also { if (it == null) skipped++ }
        }
        val day = CycleDay(
            date = date,
            bleeding = bleeding,
            bleedingExcluded = bleeding != null && bool("bleeding.exclude"),
            temperature = temperature,
            temperatureExcluded = temperature != null && bool("temperature.exclude"),
            mucus = excludable("mucus", ::mucus),
            cervix = excludable("cervix", ::cervix),
            desire = pick("desire.value", DRIP_DESIRE),
            sex = sex(),
            pain = DRIP_PAIN.filterKeys { bool("pain.$it") }.values.distinct(),
            moods = DRIP_MOOD.filterKeys { bool("mood.$it") }.values.distinct(),
            note = joinNotes(
                listOf(
                    str("note.value"),
                    str("temperature.note")?.let { "Temperature: $it" },
                    str("sex.note")?.let { "Sex: $it" },
                    str("pain.note")?.let { "Pain: $it" },
                    str("mood.note")?.let { "Mood: $it" },
                ),
            ),
        )
        skipped += DRIP_UNMAPPED.count(::bool)
        return day
    }

    /** Solene has no exclude flag for mucus or cervix, so an excluded reading is skipped. */
    private fun <T> excludable(group: String, read: () -> T?): T? {
        if (!bool("$group.exclude")) return read()
        if (cells.keys.any { it.startsWith("$group.") && it != "$group.exclude" }) skipped++
        return null
    }

    private fun mucus(): MucusQuality? {
        val feeling = int("mucus.feeling")
        val texture = int("mucus.texture")
        val result = when {
            texture == 2 || feeling == 3 -> MucusQuality.EGG_WHITE
            texture == 1 -> MucusQuality.CREAMY
            feeling == 2 -> MucusQuality.MOIST
            feeling == 1 -> MucusQuality.NOTHING
            feeling == 0 -> MucusQuality.DRY
            texture == 0 -> MucusQuality.NOTHING
            else -> int("mucus.value")?.let { DRIP_NFP_MUCUS.getOrNull(it) }
        }
        if (result == null && listOf("mucus.feeling", "mucus.texture", "mucus.value").any { it in cells }) skipped++
        return result
    }

    private fun cervix(): CervixState? = CervixState(
        opening = pick("cervix.opening", DRIP_OPENING),
        firmness = pick("cervix.firmness", DRIP_FIRMNESS),
        position = pick("cervix.position", DRIP_POSITION),
    ).takeUnless { it.isEmpty() }

    // ponytail: partner sex with no contraception ticked counts as unprotected, the
    // cautious reading for fertility. drip's "none" box means the same.
    private fun sex(): SexActivity? = when {
        bool("sex.partner") ->
            if (DRIP_CONTRACEPTIVES.any { bool("sex.$it") }) SexActivity.PROTECTED else SexActivity.UNPROTECTED
        bool("sex.solo") -> null.also { skipped++ }
        else -> null
    }
}

/** RFC 4180 CSV: quoted fields may hold commas, newlines and doubled quotes. */
internal fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == ',' -> { row += field.toString(); field.clear() }
            c == '\n' || c == '\r' -> {
                if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                row += field.toString(); field.clear()
                rows += row; row = mutableListOf()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
    return rows
}
