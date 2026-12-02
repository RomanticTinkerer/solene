package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.normalizeTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.time.LocalDate

/*
 * Clue export. Clue publishes no schema, so this follows what open-source readers of
 * real exports found (checked December 2026):
 * - github.com/ClermontDigital/ClueCycle (custom_components/clue_cycle/importer.py,
 *   categories.py), which reads both shapes below,
 * - github.com/avandekleut/cycle-export-visualizer (sample-data, modelled on a real export),
 * - github.com/isosphere/Clue-Period-Tracker-Backup-Converter (old .cluedata).
 *
 * Two shapes are accepted:
 * - "Download my data" (2023 on): measurements.json, a list of
 *   {"type": "period", "date": "2024-04-28", "value": {"option": "medium"}}, where value
 *   is one option object or a list of them.
 * - older .cluedata backup: {"data": [{"day": "2019-01-01T00:00:00Z", "period": "heavy",
 *   "pain": ["cramps"], "tags": [...], "notes": "..."}]}.
 *
 * Option names are matched loosely (case, spaces and dashes ignored). Unknown keys are
 * ignored; every option with no Solene field, and every record with a bad date, is
 * skipped and counted.
 */

private typealias DayChange = (CycleDay) -> CycleDay

private fun mood(m: Mood): DayChange = { it.copy(moods = it.moods + m) }
private fun pain(p: PainType): DayChange = { it.copy(pain = it.pain + p) }
private fun symptom(s: Symptom): DayChange = { it.copy(symptoms = it.symptoms + s) }
private fun medication(m: Medication): DayChange = { it.copy(medication = it.medication + m) }
private fun exercise(e: Exercise): DayChange = { it.copy(exercise = it.exercise + e) }
private fun product(p: PeriodProduct): DayChange = { it.copy(periodProducts = it.periodProducts + p) }
private fun desire(d: DesireLevel): DayChange = { it.copy(desire = d) }

// Unprotected wins over protected on the same day, the cautious reading for fertility.
private fun sex(s: SexActivity): DayChange = { it.copy(sex = listOfNotNull(it.sex, s).max()) }

// Real flow wins over spotting on the same day.
private fun bleeding(b: BleedingIntensity): DayChange = { it.copy(bleeding = listOfNotNull(it.bleeding, b).max()) }

// The more fertile reading wins.
private fun mucus(m: MucusQuality): DayChange = { it.copy(mucus = listOfNotNull(it.mucus, m).max()) }

/** Options that mean the same thing in whichever Clue category they appear. */
private val CLUE_OPTIONS: Map<String, DayChange> = mapOf(
    "happy" to mood(Mood.HAPPY),
    "sad" to mood(Mood.SAD),
    "anxious" to mood(Mood.ANXIOUS),
    "stressed" to mood(Mood.ANXIOUS),
    "irritable" to mood(Mood.IRRITABLE),
    "calm" to mood(Mood.CALM),
    "unmotivated" to mood(Mood.UNMOTIVATED),
    "energetic" to mood(Mood.ENERGETIC),
    "energized" to mood(Mood.ENERGETIC),
    "energised" to mood(Mood.ENERGETIC),
    "fully_energized" to mood(Mood.ENERGETIC),
    "tired" to mood(Mood.TIRED),
    "exhausted" to mood(Mood.TIRED),
    "cramps" to pain(PainType.CRAMPS),
    "period_cramps" to pain(PainType.CRAMPS),
    "headache" to pain(PainType.HEADACHE),
    "migraine" to pain(PainType.HEADACHE),
    "lower_back" to pain(PainType.BACKACHE),
    "back_pain" to pain(PainType.BACKACHE),
    "backache" to pain(PainType.BACKACHE),
    "breast_tenderness" to pain(PainType.BREAST_TENDERNESS),
    "tender_breasts" to pain(PainType.BREAST_TENDERNESS),
    "bloated" to pain(PainType.BLOATING),
    "bloating" to pain(PainType.BLOATING),
    "nauseous" to pain(PainType.NAUSEA),
    "nauseated" to pain(PainType.NAUSEA),
    "nausea" to pain(PainType.NAUSEA),
    "acne" to symptom(Symptom.ACNE),
    "constipation" to symptom(Symptom.CONSTIPATION),
    "constipated" to symptom(Symptom.CONSTIPATION),
    "diarrhea" to symptom(Symptom.DIARRHEA),
    "diarrhoea" to symptom(Symptom.DIARRHEA),
    "dizzy" to symptom(Symptom.DIZZINESS),
    "dizziness" to symptom(Symptom.DIZZINESS),
    "insomnia" to symptom(Symptom.INSOMNIA),
    "trouble_falling_asleep" to symptom(Symptom.INSOMNIA),
    "night_sweats" to symptom(Symptom.NIGHT_SWEATS),
    "hot_flashes" to symptom(Symptom.HOT_FLASHES),
    "hot_flushes" to symptom(Symptom.HOT_FLASHES),
    "painkillers" to medication(Medication.PAIN_RELIEF),
    "painkiller" to medication(Medication.PAIN_RELIEF),
    "pain_killers" to medication(Medication.PAIN_RELIEF),
    "cold_or_flu_meds" to medication(Medication.COLD_AND_FLU),
    "cold_flu_meds" to medication(Medication.COLD_AND_FLU),
    "antihistamine" to medication(Medication.ANTIHISTAMINE),
    "antihistamines" to medication(Medication.ANTIHISTAMINE),
    "antibiotics" to medication(Medication.ANTIBIOTICS),
    "antibiotic" to medication(Medication.ANTIBIOTICS),
    "emergency_contraception" to medication(Medication.EMERGENCY_CONTRACEPTION),
    "morning_after_pill" to medication(Medication.EMERGENCY_CONTRACEPTION),
    "protected" to sex(SexActivity.PROTECTED),
    "protected_sex" to sex(SexActivity.PROTECTED),
    "unprotected" to sex(SexActivity.UNPROTECTED),
    "unprotected_sex" to sex(SexActivity.UNPROTECTED),
    "withdrawal" to sex(SexActivity.UNPROTECTED),
    "withdrawal_sex" to sex(SexActivity.UNPROTECTED),
    "high_sex_drive" to desire(DesireLevel.HIGH),
    "low_sex_drive" to desire(DesireLevel.LOW),
    "tampon" to product(PeriodProduct.TAMPON),
    "pad" to product(PeriodProduct.PAD),
    "panty_liner" to product(PeriodProduct.LINER),
    "pantyliner" to product(PeriodProduct.LINER),
    "liner" to product(PeriodProduct.LINER),
    "cup" to product(PeriodProduct.CUP),
    "menstrual_cup" to product(PeriodProduct.CUP),
    "disc" to product(PeriodProduct.DISC),
    "menstrual_disc" to product(PeriodProduct.DISC),
    "period_underwear" to product(PeriodProduct.PERIOD_UNDERWEAR),
    "walking" to exercise(Exercise.WALKING),
    "running" to exercise(Exercise.RUNNING),
    "cycling" to exercise(Exercise.CYCLING),
    "biking" to exercise(Exercise.CYCLING),
    "swimming" to exercise(Exercise.SWIMMING),
    "yoga" to exercise(Exercise.YOGA),
)

private val CLUE_FLOW = mapOf(
    "spotting" to BleedingIntensity.SPOTTING,
    "light" to BleedingIntensity.LIGHT,
    "medium" to BleedingIntensity.MEDIUM,
    "heavy" to BleedingIntensity.HEAVY,
    "very_heavy" to BleedingIntensity.HEAVY,
    "super_heavy" to BleedingIntensity.HEAVY,
)

private val CLUE_DISCHARGE: Map<String, DayChange> = mapOf(
    "none" to mucus(MucusQuality.NOTHING),
    "dry" to mucus(MucusQuality.DRY),
    "sticky" to mucus(MucusQuality.STICKY),
    "creamy" to mucus(MucusQuality.CREAMY),
    "watery" to mucus(MucusQuality.MOIST),
    "wet" to mucus(MucusQuality.MOIST),
    "egg_white" to mucus(MucusQuality.EGG_WHITE),
    "eggwhite" to mucus(MucusQuality.EGG_WHITE),
    "atypical" to symptom(Symptom.UNUSUAL_DISCHARGE),
    "unusual" to symptom(Symptom.UNUSUAL_DISCHARGE),
)

private val RECORD_KEYS = setOf("day", "date", "id", "type", "value", "timestamp")

/** Null when [raw] is not a Clue export. */
fun parseClueExport(raw: String): AppImport? {
    val root = runCatching { Json.parseToJsonElement(raw.removePrefix("﻿")) }.getOrNull() ?: return null
    val records = when (root) {
        is JsonArray -> root
        is JsonObject -> (root["data"] ?: root["measurements"]) as? JsonArray
        else -> null
    } ?: return null
    val looksLikeClue = records.any { it is JsonObject && ("day" in it || ("date" in it && "type" in it)) }
    if (!looksLikeClue) return null

    val days = linkedMapOf<LocalDate, CycleDay>()
    var skipped = 0
    for (record in records) {
        val obj = record as? JsonObject
        val date = (obj?.get("date") ?: obj?.get("day"))?.text()?.take(10)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (obj == null || date == null) {
            skipped++
            continue
        }
        val entries = obj["type"]?.text()?.let { listOf(it to obj["value"]) }
            ?: obj.filterKeys { it !in RECORD_KEYS }.toList()
        for ((category, value) in entries) {
            val day = days[date] ?: CycleDay(date)
            val (updated, missed) = day.withClue(normalize(category), value)
            days[date] = updated
            skipped += missed
        }
    }
    val result = days.values
        .map {
            it.copy(
                moods = it.moods.distinct(),
                pain = it.pain.distinct(),
                symptoms = it.symptoms.distinct(),
                medication = it.medication.distinct(),
                exercise = it.exercise.distinct(),
                periodProducts = it.periodProducts.distinct(),
            )
        }
        .filter { it.hasData() }
        .sortedBy { it.date }
    return AppImport("Clue", result, skipped)
}

/** Applies one Clue category to the day; the second value counts the options that didn't map. */
private fun CycleDay.withClue(category: String, value: JsonElement?): Pair<CycleDay, Int> {
    when (category) {
        "notes", "note" -> return copy(note = joinNotes(listOf(note, value.noteText()))) to 0
        "tags", "tag", "custom_tags" ->
            return copy(tags = (tags + value.options().mapNotNull { normalizeTag(it) }).distinctBy { it.lowercase() }) to 0
    }
    val options = value.options().map(::normalize)
    // A value with no option in it (weight, sleep minutes, a number) is one skipped entry.
    if (options.isEmpty()) return this to (if (value.isBlankValue()) 0 else 1)
    var day = this
    var missed = 0
    for (option in options) {
        val change: DayChange? = when (category) {
            "period", "bleeding", "menstruation" -> CLUE_FLOW[option]?.let(::bleeding)
            "spotting" -> bleeding(BleedingIntensity.SPOTTING)
            "discharge", "fluid", "cervical_fluid", "cervical_mucus" -> CLUE_DISCHARGE[option]
            "craving", "cravings" -> symptom(Symptom.CRAVINGS)
            "tests", "test", "ovulation_test", "pregnancy_test" -> testChange("${category}_$option")
            else -> CLUE_OPTIONS[option]
        }
        if (change == null) missed++ else day = change(day)
    }
    return day to missed
}

/** "tests_ovulation_positive", "ovulation_test_neg" and the like. */
private fun testChange(text: String): DayChange? {
    val result = when {
        "pos" in text -> TestResult.POSITIVE
        "neg" in text -> TestResult.NEGATIVE
        else -> return null
    }
    return when {
        "ovulation" in text -> { day -> day.copy(ovulationTest = result) }
        "pregnancy" in text -> { day -> day.copy(pregnancyTest = result) }
        else -> null
    }
}

private fun normalize(text: String) = text.trim().lowercase().replace(Regex("[\\s\\-/]+"), "_")

private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Flattens whatever Clue stored for a category into option names. */
private fun JsonElement?.options(): List<String> = when (this) {
    is JsonArray -> flatMap { it.options() }
    is JsonObject -> listOf("option", "value", "name").firstNotNullOfOrNull { get(it) }.options()
    is JsonPrimitive -> when {
        isString -> listOf(content)
        booleanOrNull == true -> listOf("yes")
        else -> emptyList()
    }
    else -> emptyList()
}

private fun JsonElement?.isBlankValue(): Boolean = when (this) {
    null, JsonNull -> true
    is JsonPrimitive -> booleanOrNull == false || (isString && content.isBlank())
    is JsonArray -> isEmpty()
    is JsonObject -> isEmpty()
}

private fun JsonElement?.noteText(): String? = when (this) {
    is JsonObject -> get("text").noteText()
    is JsonArray -> joinNotes(map { it.noteText() })
    is JsonPrimitive -> text()
    else -> null
}
