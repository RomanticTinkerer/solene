package com.solene.app.ui.settings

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
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JsonBackupRestoreTest {

    @Test
    fun roundTripsCycleDaysThroughExportAndParse() {
        val days = listOf(
            CycleDay(
                date = LocalDate.of(2026, 9, 1),
                cycleDayNumber = 1,
                bleeding = BleedingIntensity.HEAVY,
                bleedingExcluded = true,
                periodProducts = listOf(PeriodProduct.CUP, PeriodProduct.LINER),
                temperature = 36.45,
                temperatureExcluded = true,
                mucus = MucusQuality.STICKY,
                cervix = CervixState(
                    opening = CervixOpening.MEDIUM,
                    firmness = CervixFirmness.FIRM,
                    position = CervixPosition.LOW,
                ),
                moods = listOf(Mood.TIRED, Mood.IRRITABLE),
                pain = listOf(PainType.CRAMPS, PainType.BACKACHE),
                symptoms = listOf(Symptom.ACNE, Symptom.CRAVINGS),
                medication = listOf(Medication.PAIN_RELIEF),
                exercise = listOf(Exercise.YOGA, Exercise.WALKING),
                desire = DesireLevel.LOW,
                note = "Day one note",
                tags = listOf("travel", "rest"),
                sex = SexActivity.PROTECTED,
                ovulationTest = TestResult.NEGATIVE,
                pregnancyTest = TestResult.UNCLEAR,
            ),
            CycleDay(
                date = LocalDate.of(2026, 9, 14),
                cycleDayNumber = 14,
                temperature = 36.82,
                mucus = MucusQuality.EGG_WHITE,
                cervix = CervixState(opening = CervixOpening.OPEN, position = CervixPosition.HIGH),
                moods = listOf(Mood.ENERGETIC),
                desire = DesireLevel.HIGH,
                sex = SexActivity.UNPROTECTED,
                ovulationTest = TestResult.POSITIVE,
            ),
        )

        val exported = buildJsonExport(
            days = days,
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2026, 9, 20),
            appVersion = "1.0.0",
        )
        val parsed = parseJsonBackup(exported)

        assertEquals(BackupParseResult.Success(days), parsed)
    }

    @Test
    fun ignoresUnknownKeysLoadsLegacyMoodStringAndDropsUnknownEnums() {
        val legacyJson = """
            {
              "app": "Solene",
              "extra_root_key": 42,
              "cycle_days": [
                {
                  "date": "2025-05-03",
                  "bleeding": "not_a_real_intensity",
                  "mood": "happy",
                  "pain": ["cramps", "unknown_pain"],
                  "cervix": { "opening": "unknown_opening", "firmness": "soft", "extra": true },
                  "note": "legacy entry",
                  "future_field": "ignored"
                }
              ]
            }
        """.trimIndent()

        val parsed = parseJsonBackup(legacyJson)

        val expected = CycleDay(
            date = LocalDate.of(2025, 5, 3),
            bleeding = null,
            moods = listOf(Mood.HAPPY),
            pain = listOf(PainType.CRAMPS),
            cervix = CervixState(firmness = CervixFirmness.SOFT),
            note = "legacy entry",
        )
        assertEquals(BackupParseResult.Success(listOf(expected)), parsed)
    }

    @Test
    fun returnsErrorForGarbageAndNonSoleneInput() {
        val badInputs = listOf(
            "",
            "{not valid json",
            "[1, 2, 3]",
            """{"foo": "bar"}""",
            """{"app": "OtherApp", "cycle_days": [{"date": "2026-01-01", "note": "hi"}]}""",
            """{"app": "Solene"}""",
            """{"app": "Solene", "cycle_days": []}""",
            """{"app": "Solene", "cycle_days": [{"date": "not-a-date", "note": "hi"}]}""",
        )

        badInputs.forEach { input ->
            assertTrue("Expected error for: $input", parseJsonBackup(input) is BackupParseResult.Error)
        }
    }
}
