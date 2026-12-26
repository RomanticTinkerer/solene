package com.solene.app.domain.model

import java.time.LocalDate

/**
 * Core domain model representing a single day in the menstrual cycle.
 *
 * Maps to the original drip. app's cycle-day concept, tracking symptoms
 * like bleeding intensity, mucus quality, temperature, and mood.
 */
data class CycleDay(
    val date: LocalDate,
    val cycleDayNumber: Int? = null,
    val bleeding: BleedingIntensity? = null,
    /** Kept and shown, but left out of cycle detection (a one-off bleed that is not a period). */
    val bleedingExcluded: Boolean = false,
    /** She said a period started on this day. Only means something together with [bleeding], see CycleHistory. */
    val periodStarted: Boolean = false,
    val periodProducts: List<PeriodProduct> = emptyList(),
    val temperature: Double? = null,
    /** Kept and shown, but left out of the fertility rules (fever, late or disturbed reading). */
    val temperatureExcluded: Boolean = false,
    val mucus: MucusQuality? = null,
    val cervix: CervixState? = null,
    val moods: List<Mood> = emptyList(),
    val pain: List<PainType> = emptyList(),
    val symptoms: List<Symptom> = emptyList(),
    val medication: List<Medication> = emptyList(),
    val exercise: List<Exercise> = emptyList(),
    val desire: DesireLevel? = null,
    val note: String? = null,
    /** The user's own labels for this day, never used in any calculation. */
    val tags: List<String> = emptyList(),
    val sex: SexActivity? = null,
    val ovulationTest: TestResult? = null,
    val pregnancyTest: TestResult? = null,
    /** Markers logged in pregnancy mode. Nausea, headache, tiredness and swelling reuse the existing chips. */
    val pregnancySymptoms: List<PregnancySymptom> = emptyList(),
) {
    /** False when nothing was recorded, so the day can be dropped from storage. */
    fun hasData(): Boolean =
        bleeding != null || periodProducts.isNotEmpty() || temperature != null || mucus != null ||
            (cervix != null && !cervix.isEmpty()) || moods.isNotEmpty() || pain.isNotEmpty() ||
            symptoms.isNotEmpty() || medication.isNotEmpty() || exercise.isNotEmpty() ||
            desire != null || !note.isNullOrBlank() || tags.isNotEmpty() ||
            sex != null || ovulationTest != null || pregnancyTest != null ||
            pregnancySymptoms.isNotEmpty()
}

enum class BleedingIntensity {
    SPOTTING, LIGHT, MEDIUM, HEAVY
}

enum class PeriodProduct {
    PAD, TAMPON, CUP, DISC, PERIOD_UNDERWEAR, LINER
}

/**
 * Sensiplan's categories, ordered by fertility; [nfpValue] is the 0–4 score the
 * symptothermal rules use. Dry and nothing differ by feeling, not by sight.
 */
enum class MucusQuality(val nfpValue: Int) {
    DRY(0), NOTHING(1), MOIST(2), STICKY(3), CREAMY(3), EGG_WHITE(4)
}

data class CervixState(
    val opening: CervixOpening? = null,
    val firmness: CervixFirmness? = null,
    val position: CervixPosition? = null,
) {
    fun isEmpty(): Boolean = opening == null && firmness == null && position == null
}

enum class CervixOpening { CLOSED, MEDIUM, OPEN }
enum class CervixFirmness { FIRM, MEDIUM, SOFT }
enum class CervixPosition { LOW, MEDIUM, HIGH }

enum class Mood {
    HAPPY, SAD, ANXIOUS, ENERGETIC, TIRED, CALM, IRRITABLE, UNMOTIVATED
}

enum class PainType {
    CRAMPS, HEADACHE, BACKACHE, BREAST_TENDERNESS, BLOATING, NAUSEA
}

enum class Symptom {
    ACNE,
    CRAVINGS,
    CONSTIPATION,
    DIARRHEA,
    DIZZINESS,
    INSOMNIA,
    UNUSUAL_DISCHARGE,
    HOT_FLASHES,
    NIGHT_SWEATS,
    SWELLING,
    VAGINAL_DRYNESS,
    BRAIN_FOG,
    JOINT_PAIN,
    HEART_PALPITATIONS,
}

enum class PregnancySymptom {
    HEARTBURN, POOR_SLEEP, FETAL_MOVEMENT
}

enum class Medication {
    PAIN_RELIEF, COLD_AND_FLU, ANTIHISTAMINE, ANTIBIOTICS, EMERGENCY_CONTRACEPTION
}

enum class Exercise {
    WALKING, RUNNING, CYCLING, SWIMMING, YOGA, STRENGTH, DANCE
}

enum class DesireLevel {
    LOW, MEDIUM, HIGH
}

enum class SexActivity {
    PROTECTED, UNPROTECTED
}

enum class TestResult {
    POSITIVE, NEGATIVE, UNCLEAR
}
