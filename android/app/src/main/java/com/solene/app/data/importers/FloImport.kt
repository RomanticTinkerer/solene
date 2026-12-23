package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.normalizeTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.round

/*
 * Flo export. Flo publishes no schema, so this follows GDPR downloads people actually get:
 * operational_data.cycles with period_start_date / period_end_date, event lists under
 * operational_data (point_events_v2, symptoms, moods, notes, sex, discharge, weight,
 * temperature), a top-level cycles array of the same shape, or a CSV with a date column
 * plus period and symptom columns.
 *
 * A period longer than 31 days is skipped. A temperature in 95..108 is Fahrenheit.
 * Words with no Solene field become a tag when they look like a label, otherwise they're counted and dropped.
 */

private const val MAX_PERIOD_DAYS = 31

private val FLO_OP_KEYS = setOf(
    "cycles", "point_events_v2", "point_events", "events", "symptoms", "moods", "notes",
    "sex", "discharge", "weight", "temperature",
)

private val EVENT_KEYS = listOf(
    "point_events_v2", "point_events", "events", "symptoms", "moods", "notes", "sex",
    "discharge", "weight", "temperature",
)

private val PERIOD_KEYS = setOf("period_start_date", "period_start", "period_end_date", "period_end")

private val DATE_KEYS = listOf("date", "event_date", "day", "log_date")

private val NOTE_KEYS = listOf("note", "notes", "text", "content")

private val SPECIFIC_KINDS = setOf(
    "temperature", "bbt", "basal_temperature", "weight", "notes", "note", "sex", "discharge",
    "mucus", "cervical_mucus", "symptoms", "symptom", "moods", "mood", "period", "bleeding", "flow", "menstruation",
)

private val MUCUS_KINDS = setOf("discharge", "mucus", "cervical_mucus")

private val TEMP_KINDS = setOf("temperature", "bbt", "basal_temperature")
private val WEIGHT_KINDS = setOf("weight")
private val NOTE_KINDS = setOf("notes", "note")
private val PERIOD_KINDS = setOf("period", "bleeding", "flow", "menstruation")

private val TAGGABLE = setOf(
    "symptoms", "symptom", "moods", "mood", "point_events_v2", "point_events", "events",
    "tags", "tag", "discharge", "mucus", "cervical_mucus", "sex",
)

private val GENERIC = setOf(
    "symptom", "symptoms", "mood", "moods", "note", "notes", "sex", "discharge", "mucus",
    "temperature", "bbt", "basal_temperature", "weight", "event", "events", "point_event",
    "point_events", "point_events_v2", "category", "type", "value",
)

private val YES_WORDS = setOf("yes", "true", "1", "y")
private val NO_WORDS = setOf("no", "false", "0")

/** How a dry day looks in a mucus column. Anywhere else they mean nothing was logged. */
private val NOTHING_WORDS = setOf("none", "nothing")

private val LABEL_KEYS = listOf(
    "value", "values", "name", "symptom", "symptoms", "mood", "moods", "subcategory",
    "discharge", "mucus", "flow", "description", "label", "option", "sex", "feeling",
    "category", "type",
)

private val FLO_DATE = setOf("date", "day", "log_date", "period_start_date", "period_start")

private val FLO_SIGNALS = setOf(
    "period", "menstruation", "bleeding", "flow", "period_start", "period_end",
    "period_start_date", "period_end_date", "symptom", "symptoms", "mood", "moods",
    "note", "notes", "discharge", "mucus", "cervical_mucus", "temperature", "bbt",
    "basal_temperature", "sex", "weight",
)

private val FLO_STRONG = setOf(
    "period_start", "period_end", "period_start_date", "period_end_date", "symptom", "symptoms",
    "mood", "moods", "discharge", "cervical_mucus", "temperature", "bbt", "basal_temperature", "note", "notes",
)

private val FLO_MOOD = mapOf(
    "happy" to Mood.HAPPY,
    "joyful" to Mood.HAPPY,
    "sad" to Mood.SAD,
    "depressed" to Mood.SAD,
    "anxious" to Mood.ANXIOUS,
    "stressed" to Mood.ANXIOUS,
    "nervous" to Mood.ANXIOUS,
    "irritable" to Mood.IRRITABLE,
    "angry" to Mood.IRRITABLE,
    "calm" to Mood.CALM,
    "relaxed" to Mood.CALM,
    "balanced" to Mood.CALM,
    "unmotivated" to Mood.UNMOTIVATED,
    "energetic" to Mood.ENERGETIC,
    "energized" to Mood.ENERGETIC,
    "energised" to Mood.ENERGETIC,
    "tired" to Mood.TIRED,
    "exhausted" to Mood.TIRED,
    "fatigue" to Mood.TIRED,
    "fatigued" to Mood.TIRED,
)

private val FLO_PAIN = mapOf(
    "cramps" to PainType.CRAMPS,
    "period_cramps" to PainType.CRAMPS,
    "abdominal_cramps" to PainType.CRAMPS,
    "headache" to PainType.HEADACHE,
    "migraine" to PainType.HEADACHE,
    "backache" to PainType.BACKACHE,
    "back_pain" to PainType.BACKACHE,
    "lower_back" to PainType.BACKACHE,
    "breast_tenderness" to PainType.BREAST_TENDERNESS,
    "tender_breasts" to PainType.BREAST_TENDERNESS,
    "sore_breasts" to PainType.BREAST_TENDERNESS,
    "bloating" to PainType.BLOATING,
    "bloated" to PainType.BLOATING,
    "nausea" to PainType.NAUSEA,
    "nauseous" to PainType.NAUSEA,
)

private val FLO_SYMPTOM = mapOf(
    "acne" to Symptom.ACNE,
    "cravings" to Symptom.CRAVINGS,
    "craving" to Symptom.CRAVINGS,
    "constipation" to Symptom.CONSTIPATION,
    "constipated" to Symptom.CONSTIPATION,
    "diarrhea" to Symptom.DIARRHEA,
    "diarrhoea" to Symptom.DIARRHEA,
    "dizziness" to Symptom.DIZZINESS,
    "dizzy" to Symptom.DIZZINESS,
    "insomnia" to Symptom.INSOMNIA,
    "unusual_discharge" to Symptom.UNUSUAL_DISCHARGE,
    "atypical" to Symptom.UNUSUAL_DISCHARGE,
    "hot_flashes" to Symptom.HOT_FLASHES,
    "hot_flushes" to Symptom.HOT_FLASHES,
    "night_sweats" to Symptom.NIGHT_SWEATS,
    "swelling" to Symptom.SWELLING,
    "vaginal_dryness" to Symptom.VAGINAL_DRYNESS,
    "brain_fog" to Symptom.BRAIN_FOG,
    "joint_pain" to Symptom.JOINT_PAIN,
    "heart_palpitations" to Symptom.HEART_PALPITATIONS,
)

private val FLO_MUCUS = mapOf(
    "dry" to MucusQuality.DRY,
    "none" to MucusQuality.NOTHING,
    "nothing" to MucusQuality.NOTHING,
    "sticky" to MucusQuality.STICKY,
    "creamy" to MucusQuality.CREAMY,
    "moist" to MucusQuality.MOIST,
    "watery" to MucusQuality.MOIST,
    "wet" to MucusQuality.MOIST,
    "egg_white" to MucusQuality.EGG_WHITE,
    "eggwhite" to MucusQuality.EGG_WHITE,
)

private val FLO_SEX = mapOf(
    "protected" to SexActivity.PROTECTED,
    "protected_sex" to SexActivity.PROTECTED,
    "condom" to SexActivity.PROTECTED,
    "unprotected" to SexActivity.UNPROTECTED,
    "unprotected_sex" to SexActivity.UNPROTECTED,
    "withdrawal" to SexActivity.UNPROTECTED,
)

private val FLO_FLOW = mapOf(
    "spotting" to BleedingIntensity.SPOTTING,
    "light" to BleedingIntensity.LIGHT,
    "medium" to BleedingIntensity.MEDIUM,
    "moderate" to BleedingIntensity.MEDIUM,
    "heavy" to BleedingIntensity.HEAVY,
    "very_heavy" to BleedingIntensity.HEAVY,
    "period" to BleedingIntensity.MEDIUM,
    "menstruation" to BleedingIntensity.MEDIUM,
    "bleeding" to BleedingIntensity.MEDIUM,
)

private val FLO_DESIRE = mapOf(
    "high_sex_drive" to DesireLevel.HIGH,
    "low_sex_drive" to DesireLevel.LOW,
    "medium_sex_drive" to DesireLevel.MEDIUM,
)

object FloImport {
    /** Null when [raw] is not a Flo export. */
    fun parse(raw: String): AppImport? {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return null
        return when {
            text.startsWith("{") -> parseFloJson(text)
            text.startsWith("[") -> null
            else -> parseFloCsv(text)
        }
    }
}

private fun parseFloJson(text: String): AppImport? {
    val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
    val op = root["operational_data"] as? JsonObject
    val source = op ?: root
    if (!source.keys.any { normalize(it) in FLO_OP_KEYS } && !hasPeriodCycles(source["cycles"] as? JsonArray)) {
        return null
    }
    if (op == null && !hasPeriodCycles(source["cycles"] as? JsonArray)) return null

    val days = linkedMapOf<LocalDate, CycleDay>()
    var skipped = applyEvents(source, days)
    (source["cycles"] as? JsonArray)?.let { skipped += applyCycles(it, days) }
    return finish(days, skipped)
}

private fun hasPeriodCycles(cycles: JsonArray?): Boolean = cycles?.any { el ->
    (el as? JsonObject)?.keys?.any { normalize(it) in PERIOD_KEYS } == true
} == true

private fun parseFloCsv(text: String): AppImport? {
    val rows = parseCsv(text)
    val header = rows.firstOrNull()?.map(::normalize) ?: return null
    if (header.none { it in FLO_DATE }) return null
    val signals = header.filter { it in FLO_SIGNALS }.toSet()
    if (signals.size < 2 && signals.none { it in FLO_STRONG }) return null

    val days = linkedMapOf<LocalDate, CycleDay>()
    val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
    var skipped = 0
    for (row in rows.drop(1)) {
        if (row.all { it.isBlank() }) continue
        val cells = linkedMapOf<String, String>()
        header.forEachIndexed { index, name ->
            if (name.isNotEmpty() && name !in cells) cells[name] = row.getOrNull(index)?.trim().orEmpty()
        }
        skipped += applyCsvRow(cells, days, ranges)
    }
    // Default medium fill runs after every explicit flow, or a later "spotting" loses to it.
    for ((start, end) in ranges) {
        if (!applyPeriod(start, end, days)) skipped++
    }
    return finish(days, skipped)
}

private fun applyCsvRow(
    cells: Map<String, String>,
    days: MutableMap<LocalDate, CycleDay>,
    ranges: MutableList<Pair<LocalDate, LocalDate>>,
): Int {
    val rawDates = listOf("date", "day", "log_date", "period_start_date", "period_start", "period_end_date", "period_end")
        .mapNotNull { cells[it]?.takeIf(String::isNotEmpty) }
    if (rawDates.isEmpty() || rawDates.any { parseDay(it) == null }) return 1
    val date = parseDay(
        cells["date"] ?: cells["day"] ?: cells["log_date"]
            ?: cells["period_start_date"] ?: cells["period_start"]
            ?: cells["period_end_date"] ?: cells["period_end"]
            ?: return 1,
    ) ?: return 1

    var missed = 0
    var day = days[date] ?: CycleDay(date)
    val columns = listOf(
        "symptoms" to "symptoms",
        "symptom" to "symptoms",
        "moods" to "moods",
        "mood" to "moods",
        "notes" to "notes",
        "note" to "notes",
        "discharge" to "discharge",
        "mucus" to "discharge",
        "cervical_mucus" to "discharge",
        "temperature" to "temperature",
        "bbt" to "temperature",
        "basal_temperature" to "temperature",
        "sex" to "sex",
        "weight" to "weight",
    )
    for ((column, kind) in columns) {
        val value = cells[column]?.takeIf(String::isNotEmpty) ?: continue
        val (next, rowMissed) = day.withFloText(kind, value)
        day = next
        missed += rowMissed
    }
    if (day.hasData()) days[date] = day

    val flow = listOf("period", "bleeding", "flow", "menstruation").firstNotNullOfOrNull { cells[it]?.takeIf(String::isNotEmpty) }
    if (flow != null) {
        val current = days[date] ?: CycleDay(date)
        val (next, rowMissed) = current.withFloText("period", flow)
        missed += rowMissed
        if (next.hasData()) days[date] = next
    }

    val start = (cells["period_start_date"] ?: cells["period_start"])?.let(::parseDay)
    val end = (cells["period_end_date"] ?: cells["period_end"])?.let(::parseDay)
    if (start != null && end != null) ranges += start to end
    return missed
}

private fun applyCycles(cycles: JsonArray, days: MutableMap<LocalDate, CycleDay>): Int {
    var skipped = 0
    for (el in cycles) {
        val obj = el as? JsonObject ?: continue
        val startRaw = firstText(obj, "period_start_date", "period_start")
        val endRaw = firstText(obj, "period_end_date", "period_end")
        if (startRaw == null && endRaw == null) continue
        val start = startRaw?.let(::parseDay)
        val end = endRaw?.let(::parseDay)
        if ((startRaw != null && start == null) || (endRaw != null && end == null)) {
            skipped++
            continue
        }
        val from = start ?: end!!
        val to = end ?: from
        if (!applyPeriod(from, to, days)) skipped++
    }
    return skipped
}

/** Fills days that don't already have a flow. Returns false when the range is backwards or over 31 days. */
private fun applyPeriod(start: LocalDate, end: LocalDate, days: MutableMap<LocalDate, CycleDay>): Boolean {
    val span = ChronoUnit.DAYS.between(start, end) + 1
    if (span !in 1..MAX_PERIOD_DAYS) return false
    var date = start
    while (!date.isAfter(end)) {
        val existing = days[date]
        if (existing == null) days[date] = CycleDay(date, bleeding = BleedingIntensity.MEDIUM)
        else if (existing.bleeding == null) days[date] = existing.copy(bleeding = BleedingIntensity.MEDIUM)
        date = date.plusDays(1)
    }
    return true
}

private fun applyEvents(source: JsonObject, days: MutableMap<LocalDate, CycleDay>): Int {
    var skipped = 0
    for (key in EVENT_KEYS) {
        val array = source[key] as? JsonArray ?: continue
        for (el in array) {
            val obj = el as? JsonObject
            if (obj == null) skipped++ else skipped += applyEvent(key, obj, days)
        }
    }
    return skipped
}

private fun applyEvent(parent: String, obj: JsonObject, days: MutableMap<LocalDate, CycleDay>): Int {
    val rawDate = DATE_KEYS.firstNotNullOfOrNull { obj[it]?.text()?.takeIf(String::isNotBlank) } ?: return 1
    val date = parseDay(rawDate) ?: return 1
    val kind = eventKind(parent, obj)
    if (kind in WEIGHT_KINDS) return 1

    var day = days[date] ?: CycleDay(date)
    if (kind in NOTE_KINDS) {
        val text = noteText(obj) ?: return 1
        days[date] = day.copy(note = joinNotes(listOf(day.note, text)))
        return 0
    }
    if (kind in TEMP_KINDS) {
        val temp = readTemperature(obj)
        val note = joinNotes(NOTE_KEYS.map { obj[it]?.text() })
        if (temp == null && note == null) return 1
        if (temp != null) day = day.copy(temperature = day.temperature ?: temp)
        if (note != null) day = day.copy(note = joinNotes(listOf(day.note, note)))
        days[date] = day
        return if (temp == null) 1 else 0
    }

    var missed = 0
    var applied = false
    readSex(obj)?.let { sex ->
        day = day.copy(sex = listOfNotNull(day.sex, sex).max())
        applied = true
    }
    joinNotes(NOTE_KEYS.map { obj[it]?.text() })?.let { note ->
        day = day.copy(note = joinNotes(listOf(day.note, note)))
        applied = true
    }
    for (label in contentLabels(obj, kind)) {
        val (next, ok) = day.withFloLabel(kind, label)
        if (ok) {
            day = next
            applied = true
        } else {
            missed++
        }
    }
    if (!applied && missed == 0) missed = 1
    if (day.hasData()) days[date] = day
    return missed
}

private fun eventKind(parent: String, obj: JsonObject): String {
    val parentKind = normalize(parent)
    if (parentKind in SPECIFIC_KINDS) return parentKind
    return listOf("category", "type", "kind").firstNotNullOfOrNull { key ->
        obj[key]?.text()?.let(::normalize)?.takeIf { it in SPECIFIC_KINDS }
    } ?: parentKind
}

/** Second value is false when the label couldn't be stored. */
private fun CycleDay.withFloLabel(kind: String, label: String): Pair<CycleDay, Boolean> {
    val key = normalize(label)
    if (key in NOTHING_WORDS && kind !in MUCUS_KINDS) return this to true
    FLO_MOOD[key]?.let { return copy(moods = moods + it) to true }
    FLO_PAIN[key]?.let { return copy(pain = pain + it) to true }
    FLO_SYMPTOM[key]?.let { return copy(symptoms = symptoms + it) to true }
    FLO_MUCUS[key]?.let { return copy(mucus = listOfNotNull(mucus, it).max()) to true }
    FLO_SEX[key]?.let { return copy(sex = listOfNotNull(sex, it).max()) to true }
    FLO_FLOW[key]?.let { return copy(bleeding = listOfNotNull(bleeding, it).max()) to true }
    FLO_DESIRE[key]?.let { return copy(desire = it) to true }
    if (kind == "sex" && key in setOf("no", "no_contraception")) {
        return copy(sex = listOfNotNull(sex, SexActivity.UNPROTECTED).max()) to true
    }
    if (key in YES_WORDS && kind in PERIOD_KINDS) {
        return copy(bleeding = listOfNotNull(bleeding, BleedingIntensity.MEDIUM).max()) to true
    }
    if (key in NO_WORDS) return this to true
    if (kind in TAGGABLE) {
        val tag = sensibleTag(label) ?: return this to false
        return copy(tags = tags + tag) to true
    }
    return this to false
}

private fun CycleDay.withFloText(kind: String, text: String): Pair<CycleDay, Int> {
    val k = normalize(kind)
    if (k in TEMP_KINDS) {
        val temp = text.toDoubleOrNull()?.let { toCelsius(it, null) }
        return if (temp == null) this to 1 else copy(temperature = temperature ?: temp) to 0
    }
    if (k in WEIGHT_KINDS) return this to 1
    if (k in NOTE_KINDS) {
        val note = text.trim().ifEmpty { null } ?: return this to 0
        return copy(note = joinNotes(listOf(this.note, note))) to 0
    }
    var day = this
    var missed = 0
    val parts = text.split(Regex("[;|]")).map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return this to 0
    for (part in parts) {
        val (next, ok) = day.withFloLabel(k, part)
        if (ok) day = next else missed++
    }
    return day to missed
}

private fun readTemperature(obj: JsonObject): Double? {
    val nested = obj["value"] as? JsonObject
    val unit = listOf("unit", "units", "temperature_unit").firstNotNullOfOrNull { obj[it]?.text() }
        ?: nested?.let { box -> listOf("unit", "units").firstNotNullOfOrNull { box[it]?.text() } }
    val number = listOf("value", "temperature", "temp", "bbt", "basal_temperature").firstNotNullOfOrNull { obj[it].asDouble() }
    return number?.let { toCelsius(it, unit?.let(::normalize)?.ifEmpty { null }) }
}

private fun readSex(obj: JsonObject): SexActivity? {
    val flag = obj["protected"] ?: obj["is_protected"]
    if (flag is JsonPrimitive) {
        if (flag.booleanOrNull == true || flag.content.equals("true", true) || flag.content == "1") return SexActivity.PROTECTED
        if (flag.booleanOrNull == false || flag.content.equals("false", true) || flag.content == "0") return SexActivity.UNPROTECTED
    }
    return null
}

/** 95..108 is the human Fahrenheit range Flo uses for body temperature. */
private fun toCelsius(value: Double, unit: String?): Double? = when {
    unit != null && unit.startsWith("c") -> value.takeIf { it in 30.0..45.0 }
    value in 95.0..108.0 -> round((value - 32.0) * 5.0 / 9.0 * 100.0) / 100.0
    unit != null && unit.startsWith("f") -> null
    value in 35.0..42.0 -> value
    else -> null
}

private fun contentLabels(obj: JsonObject, kind: String): List<String> {
    val labels = LABEL_KEYS.flatMap { obj[it].asStrings() }
    return labels.map { it.trim() }.filter { label ->
        label.isNotEmpty() && normalize(label) !in GENERIC && normalize(label) != kind
    }
}

private fun sensibleTag(label: String): String? {
    val tag = normalizeTag(label) ?: return null
    if (tag.length < 2 || tag.none(Char::isLetter)) return null
    if (tag.count(Char::isDigit) > tag.length / 2) return null
    return tag
}

private fun noteText(obj: JsonObject): String? =
    joinNotes((NOTE_KEYS + "value").map { obj[it]?.text() })

private fun firstText(obj: JsonObject, vararg keys: String): String? =
    keys.firstNotNullOfOrNull { obj[it]?.text()?.trim()?.takeIf(String::isNotEmpty) }

private fun finish(days: Map<LocalDate, CycleDay>, skipped: Int): AppImport {
    val result = days.values
        .map {
            it.copy(
                moods = it.moods.distinct(),
                pain = it.pain.distinct(),
                symptoms = it.symptoms.distinct(),
                tags = it.tags.distinctBy { tag -> tag.lowercase() },
            )
        }
        .filter { it.hasData() }
        .sortedBy { it.date }
    return AppImport("Flo", result, skipped)
}

private fun normalize(text: String) =
    text.trim().lowercase().replace("°", "").replace(Regex("[\\s\\-/]+"), "_")

private fun parseDay(text: String): LocalDate? =
    runCatching { LocalDate.parse(text.trim().take(10)) }.getOrNull()

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.asDouble(): Double? = when (this) {
    is JsonPrimitive -> doubleOrNull ?: content.toDoubleOrNull()
    is JsonObject -> listOf("value", "temperature").firstNotNullOfOrNull { get(it).asDouble() }
    else -> null
}

private fun JsonElement?.asStrings(): List<String> = when (this) {
    is JsonArray -> flatMap { it.asStrings() }
    is JsonObject -> listOf("option", "value", "name", "text", "symptom", "mood").flatMap { get(it).asStrings() }
    is JsonPrimitive -> if (isString) listOf(content) else emptyList()
    else -> emptyList()
}
