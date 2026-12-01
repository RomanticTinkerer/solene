package com.solene.app.ui.settings

import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.mergeById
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

    @Test
    fun roundTripsPregnancyContractionsAndKicks() {
        val day = CycleDay(date = LocalDate.of(2025, 1, 2), bleeding = BleedingIntensity.LIGHT)
        val pregnancies = listOf(
            PregnancyRecord("p1", "2025-01-10", "2025-10-17", endedDate = "2025-10-12", hideAfterEnd = true),
            PregnancyRecord("p2", "2026-06-01", "2027-03-08"),
        )
        val contractions = listOf(
            ContractionSession("c1", 1_000L, listOf(ContractionEntry(1_000L, 61_000L), ContractionEntry(300_000L))),
        )
        val kicks = listOf(KickSession("k1", 5_000L, 905_000L, 10), KickSession("k2", 9_000L))

        val exported = buildJsonExport(
            days = listOf(day),
            pregnancies = pregnancies,
            exportDate = LocalDate.of(2026, 12, 1),
            appVersion = "1.0.0",
            contractionSessions = contractions,
            kickSessions = kicks,
        )

        assertEquals(BackupParseResult.Success(listOf(day), pregnancies, contractions, kicks), parseJsonBackup(exported))
    }

    @Test
    fun rejectsPregnancyWithBadDate() {
        val raw = """{"app": "Solene", "cycle_days": [], "pregnancies": [{"id": "p", "last_period_date": "nope", "due_date": "2026-01-01"}]}"""
        assertTrue(parseJsonBackup(raw) is BackupParseResult.Error)
    }

    @Test
    fun mergeKeepsOtherRecordsAndBackupWinsOnSameId() {
        val stored = listOf(KickSession("a", 1L, count = 1), KickSession("b", 2L, count = 2))
        val backup = listOf(KickSession("b", 2L, count = 9), KickSession("c", 3L))
        assertEquals(listOf(stored[0]) + backup, mergeById(stored, backup) { it.id })
    }

    @Test
    fun restoreSummaryMentionsPregnanciesOnlyWhenPresent() {
        assertEquals("120 days", restoreSummary(120, 0))
        assertEquals("1 day and 1 pregnancy", restoreSummary(1, 1))
        assertEquals("0 days and 2 pregnancies", restoreSummary(0, 2))
    }
}
