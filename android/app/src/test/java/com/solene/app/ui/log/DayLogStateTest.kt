package com.solene.app.ui.log

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.formatTemperatureNumber
import com.solene.app.R
import com.solene.app.text.UserMessage
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogStateTest {

    private val date = LocalDate.of(2026, 10, 5)
    private val base = DayLogUiState(date = date, isLoading = false, tagChoices = listOf("Gym", "travel"))

    @Test
    fun hasUnsavedChangesDetectsEveryFieldType() {
        assertFalse(base.hasUnsavedChangesFrom(null))
        assertFalse(base.hasUnsavedChangesFrom(base))

        val editedStates = listOf(
            "bleeding" to base.copy(bleeding = BleedingIntensity.LIGHT),
            "bleedingExcluded" to base.copy(bleedingExcluded = true),
            "periodProducts" to base.copy(periodProducts = setOf(PeriodProduct.CUP)),
            "temperature" to base.copy(temperature = "36.5"),
            "temperatureExcluded" to base.copy(temperatureExcluded = true),
            "mucus" to base.copy(mucus = MucusQuality.CREAMY),
            "cervixOpening" to base.copy(cervixOpening = CervixOpening.OPEN),
            "cervixFirmness" to base.copy(cervixFirmness = CervixFirmness.SOFT),
            "cervixPosition" to base.copy(cervixPosition = CervixPosition.HIGH),
            "moods" to base.copy(moods = setOf(Mood.CALM)),
            "pain" to base.copy(pain = setOf(PainType.CRAMPS)),
            "symptoms" to base.copy(symptoms = setOf(Symptom.ACNE)),
            "medication" to base.copy(medication = setOf(Medication.PAIN_RELIEF)),
            "exercise" to base.copy(exercise = setOf(Exercise.YOGA)),
            "desire" to base.copy(desire = DesireLevel.HIGH),
            "sex" to base.copy(sex = SexActivity.PROTECTED),
            "ovulationTest" to base.copy(ovulationTest = TestResult.POSITIVE),
            "pregnancyTest" to base.copy(pregnancyTest = TestResult.NEGATIVE),
            "note" to base.copy(note = "felt tired"),
            "tags" to base.copy(tags = setOf("Gym")),
            "tagDraft" to base.copy(tagDraft = "sleep"),
        )

        editedStates.forEach { (field, state) ->
            assertTrue("Expected unsaved changes for $field", state.hasUnsavedChangesFrom(base))
            assertFalse("isDone should suppress unsaved check for $field", state.copy(isDone = true).hasUnsavedChangesFrom(base))
        }
    }

    @Test
    fun hasUnsavedChangesIgnoresPrefilledTempErrorsChoicesAndBlankDraft() {
        val prefilled = base.copy(temperature = "36.6", isTemperaturePrefilled = true)
        assertFalse(prefilled.hasUnsavedChangesFrom(base))
        assertTrue(prefilled.copy(moods = setOf(Mood.HAPPY)).hasUnsavedChangesFrom(base))
        assertFalse(base.copy(temperatureError = com.solene.app.text.text(com.solene.app.R.string.units_enter_numbers), tagChoices = listOf("other"), tagDraft = " ; ").hasUnsavedChangesFrom(base))
    }

    @Test
    fun saveMappingBuildsCycleDayForEveryFieldAndCanonicalizesValues() {
        val state = base.copy(
            bleeding = BleedingIntensity.MEDIUM,
            bleedingExcluded = true,
            periodProducts = setOf(PeriodProduct.LINER, PeriodProduct.PAD),
            temperature = " 36,654 ",
            temperatureExcluded = true,
            mucus = MucusQuality.EGG_WHITE,
            cervixOpening = CervixOpening.OPEN,
            cervixFirmness = CervixFirmness.SOFT,
            cervixPosition = CervixPosition.HIGH,
            moods = setOf(Mood.IRRITABLE, Mood.HAPPY),
            pain = setOf(PainType.NAUSEA, PainType.CRAMPS),
            symptoms = setOf(Symptom.SWELLING, Symptom.ACNE),
            medication = setOf(Medication.ANTIBIOTICS, Medication.PAIN_RELIEF),
            exercise = setOf(Exercise.DANCE, Exercise.WALKING),
            desire = DesireLevel.MEDIUM,
            sex = SexActivity.UNPROTECTED,
            ovulationTest = TestResult.POSITIVE,
            pregnancyTest = TestResult.UNCLEAR,
            note = "  morning check  ",
            tags = setOf("travel"),
            tagDraft = " gym ",
        )

        val expected = CycleDay(
            date = date,
            bleeding = BleedingIntensity.MEDIUM,
            bleedingExcluded = true,
            periodProducts = listOf(PeriodProduct.PAD, PeriodProduct.LINER),
            temperature = 36.65,
            temperatureExcluded = true,
            mucus = MucusQuality.EGG_WHITE,
            cervix = CervixState(CervixOpening.OPEN, CervixFirmness.SOFT, CervixPosition.HIGH),
            moods = listOf(Mood.HAPPY, Mood.IRRITABLE),
            pain = listOf(PainType.CRAMPS, PainType.NAUSEA),
            symptoms = listOf(Symptom.ACNE, Symptom.SWELLING),
            medication = listOf(Medication.PAIN_RELIEF, Medication.ANTIBIOTICS),
            exercise = listOf(Exercise.WALKING, Exercise.DANCE),
            desire = DesireLevel.MEDIUM,
            note = "morning check",
            tags = listOf("Gym", "travel"),
            sex = SexActivity.UNPROTECTED,
            ovulationTest = TestResult.POSITIVE,
            pregnancyTest = TestResult.UNCLEAR,
        )

        assertEquals(expected, state.toCycleDay().getOrThrow())
    }

    @Test
    fun saveMappingClearsOrphanExcludeFlagsBlankNoteEmptyCervixAndRejectsBadTemp() {
        val cleared = base.copy(
            bleeding = null,
            bleedingExcluded = true,
            temperature = "   ",
            temperatureExcluded = true,
            note = "  \n ",
        ).toCycleDay().getOrThrow()

        assertFalse(cleared.bleedingExcluded)
        assertNull(cleared.temperature)
        assertFalse(cleared.temperatureExcluded)
        assertNull(cleared.note)
        assertNull(cleared.cervix)

        val partialCervix = base.copy(cervixFirmness = CervixFirmness.MEDIUM).toCycleDay().getOrThrow()
        assertEquals(CervixState(firmness = CervixFirmness.MEDIUM), partialCervix.cervix)

        assertTrue(base.copy(temperature = "42.1").toCycleDay().isFailure)
    }

    @Test
    fun fahrenheitInputStoresCelsiusAndDraftsStillCompareTheShownText() {
        val loaded = base.copy(temperature = "97.7", temperatureUnit = TemperatureUnit.FAHRENHEIT)
        assertFalse(loaded.hasUnsavedChangesFrom(loaded))
        assertTrue(loaded.copy(temperature = "98.0").hasUnsavedChangesFrom(loaded))

        val saved = loaded.toCycleDay().getOrThrow()
        assertEquals(36.5, saved.temperature!!, 0.0)
        val top = base.copy(temperature = "107.6", temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay().getOrThrow()
        assertEquals(42.0, top.temperature!!, 0.001)
        assertTrue(base.copy(temperature = "94.9", temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay().isFailure)
        val outOfRange = text(R.string.units_temp_range_f)
        assertEquals(outOfRange, base.copy(temperature = "94.9", temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay().reason())

        assertEquals(36.5, base.copy(temperature = "97,7", temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay().getOrThrow().temperature!!, 0.0)
        assertEquals(36.5, base.copy(temperature = " 97.7 ", temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay().getOrThrow().temperature!!, 0.0)
        listOf("90", "110", "36.5").forEach { text ->
            val failed = base.copy(temperature = text, temperatureUnit = TemperatureUnit.FAHRENHEIT).toCycleDay()
            assertTrue(failed.isFailure)
            assertEquals(outOfRange, failed.reason())
        }
    }

    @Test
    fun openTemperatureFollowsAUnitChangeWithoutDrifting() {
        val fahrenheit = base.copy(temperature = "97.7", temperatureUnit = TemperatureUnit.FAHRENHEIT)
        val celsius = fahrenheit.withTemperatureUnit(TemperatureUnit.CELSIUS)
        assertEquals("36.5", celsius.temperature)
        assertEquals("97.7", celsius.withTemperatureUnit(TemperatureUnit.FAHRENHEIT).temperature)
        assertEquals("90", fahrenheit.copy(temperature = "90").withTemperatureUnit(TemperatureUnit.CELSIUS).temperature)

        val loaded = base.copy(temperature = "36.5")
        val edited = loaded.copy(temperature = "36.6", note = "woke late")
        val raw = encodeDayLogDraft(
            DayLogDraft(
                date = date.toString(),
                base = loaded.toDraftFields(),
                current = edited.toDraftFields(),
                temperatureUnit = TemperatureUnit.CELSIUS,
            ),
        )
        val reopened = base.copy(
            temperature = formatTemperatureNumber(36.5, TemperatureUnit.FAHRENHEIT),
            temperatureUnit = TemperatureUnit.FAHRENHEIT,
        )
        val (restored, usedDraft) = reopened.restoreDraftIfFresh(raw, emptySet(), false)
        assertTrue(usedDraft)
        assertEquals("woke late", restored.note)
        assertEquals(formatTemperatureNumber(36.6, TemperatureUnit.FAHRENHEIT), restored.temperature)
        assertEquals(36.6, restored.toCycleDay().getOrThrow().temperature!!, 0.0)
    }

    @Test
    fun draftRestoresEditsWhenSavedLogMatchesBase() {
        val edited = base.copy(
            bleeding = BleedingIntensity.MEDIUM,
            note = "in progress",
            tags = setOf("Gym", "NewTag"),
            tagDraft = "sleep",
            pregnancySymptoms = setOf(PregnancySymptom.HEARTBURN),
        )
        val raw = encodeDayLogDraft(
            DayLogDraft(
                date = date.toString(),
                base = base.toDraftFields(),
                current = edited.toDraftFields(),
            ),
        )

        val (restored, usedDraft) = base.restoreDraftIfFresh(
            rawDraft = raw,
            hiddenSections = setOf(DayLogSection.NOTE.name),
            pregnancyActive = false,
        )

        assertTrue(usedDraft)
        assertEquals(BleedingIntensity.MEDIUM, restored.bleeding)
        assertEquals("in progress", restored.note)
        assertEquals(setOf("Gym", "NewTag"), restored.tags)
        assertEquals("sleep", restored.tagDraft)
        assertEquals(listOf("Gym", "NewTag", "travel"), restored.tagChoices)
        assertTrue(restored.showPregnancySymptoms)
        assertTrue(DayLogSection.NOTE in restored.shownSections)
        assertTrue(restored.hasUnsavedChangesFrom(base))
    }

    @Test
    fun savedLogWinsOverStaleOrMismatchedDraft() {
        val oldBase = base
        val staleDraft = encodeDayLogDraft(
            DayLogDraft(
                date = date.toString(),
                base = oldBase.toDraftFields(),
                current = oldBase.copy(note = "stale draft").toDraftFields(),
            ),
        )
        val newerSaved = base.copy(note = "saved from import", bleeding = BleedingIntensity.LIGHT)

        val (restored, usedDraft) = newerSaved.restoreDraftIfFresh(
            rawDraft = staleDraft,
            hiddenSections = emptySet(),
            pregnancyActive = false,
        )

        assertFalse(usedDraft)
        assertEquals(newerSaved, restored)

        val wrongDateDraft = encodeDayLogDraft(
            DayLogDraft(
                date = date.minusDays(1).toString(),
                base = oldBase.toDraftFields(),
                current = oldBase.copy(note = "yesterday").toDraftFields(),
            ),
        )
        val (dateMismatchRestored, dateMismatchUsed) = oldBase.restoreDraftIfFresh(
            rawDraft = wrongDateDraft,
            hiddenSections = emptySet(),
            pregnancyActive = false,
        )
        assertFalse(dateMismatchUsed)
        assertEquals(oldBase, dateMismatchRestored)
    }

    private fun Result<*>.reason() = (exceptionOrNull() as UserMessage).text
}
