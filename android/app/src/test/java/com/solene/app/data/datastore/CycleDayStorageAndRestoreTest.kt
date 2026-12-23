package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class CycleDayStorageAndRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withPrefs(name: String, block: suspend (UserPreferencesRepository, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> Unit) = runBlocking {
        val dir = tempFolder.newFolder(name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            block(UserPreferencesRepository(dataStore), dataStore)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun roundTripsAllFieldsAndEveryEnumConstantThroughStoredCycleDay() = withPrefs("full_round_trip") { prefs, _ ->
        val dayCount = 6
        fun <T> slice(entries: List<T>, day: Int): List<T> =
            if (entries.size <= dayCount) listOf(entries[day % entries.size])
            else entries.filterIndexed { index, _ -> index % dayCount == day }

        val days = (0 until dayCount).map { i ->
            CycleDay(
                date = LocalDate.of(2026, 4, 1).plusDays(i.toLong()),
                cycleDayNumber = i + 1,
                bleeding = BleedingIntensity.entries[i % BleedingIntensity.entries.size],
                bleedingExcluded = true,
                periodProducts = slice(PeriodProduct.entries, i),
                temperature = 36.15 + i * 0.1,
                temperatureExcluded = true,
                mucus = MucusQuality.entries[i % MucusQuality.entries.size],
                cervix = CervixState(
                    opening = CervixOpening.entries[i % CervixOpening.entries.size],
                    firmness = CervixFirmness.entries[i % CervixFirmness.entries.size],
                    position = CervixPosition.entries[i % CervixPosition.entries.size],
                ),
                moods = slice(Mood.entries, i),
                pain = slice(PainType.entries, i),
                symptoms = slice(Symptom.entries, i),
                medication = slice(Medication.entries, i),
                exercise = slice(Exercise.entries, i),
                desire = DesireLevel.entries[i % DesireLevel.entries.size],
                note = "Day $i note",
                tags = listOf("tag-$i", "shared"),
                sex = SexActivity.entries[i % SexActivity.entries.size],
                ovulationTest = TestResult.entries[i % TestResult.entries.size],
                pregnancyTest = TestResult.entries[(i + 1) % TestResult.entries.size],
            )
        }

        prefs.saveLoggedCycleDays(days)
        val loaded = prefs.loggedCycleDays.first()!!
        assertEquals(days, loaded)

        assertEquals(BleedingIntensity.entries.toSet(), loaded.mapNotNull { it.bleeding }.toSet())
        assertEquals(PeriodProduct.entries.toSet(), loaded.flatMap { it.periodProducts }.toSet())
        assertEquals(MucusQuality.entries.toSet(), loaded.mapNotNull { it.mucus }.toSet())
        assertEquals(CervixOpening.entries.toSet(), loaded.mapNotNull { it.cervix?.opening }.toSet())
        assertEquals(CervixFirmness.entries.toSet(), loaded.mapNotNull { it.cervix?.firmness }.toSet())
        assertEquals(CervixPosition.entries.toSet(), loaded.mapNotNull { it.cervix?.position }.toSet())
        assertEquals(Mood.entries.toSet(), loaded.flatMap { it.moods }.toSet())
        assertEquals(PainType.entries.toSet(), loaded.flatMap { it.pain }.toSet())
        assertEquals(Symptom.entries.toSet(), loaded.flatMap { it.symptoms }.toSet())
        assertEquals(Medication.entries.toSet(), loaded.flatMap { it.medication }.toSet())
        assertEquals(Exercise.entries.toSet(), loaded.flatMap { it.exercise }.toSet())
        assertEquals(DesireLevel.entries.toSet(), loaded.mapNotNull { it.desire }.toSet())
        assertEquals(SexActivity.entries.toSet(), loaded.mapNotNull { it.sex }.toSet())
        assertEquals(TestResult.entries.toSet(), loaded.mapNotNull { it.ovulationTest }.toSet())
        assertEquals(TestResult.entries.toSet(), loaded.mapNotNull { it.pregnancyTest }.toSet())
    }

    @Test
    fun decodesLegacyStoredCycleDayWithOnlyLegacyMoodAndDropsUnknownEnums() = withPrefs("legacy_stored") { prefs, dataStore ->
        dataStore.edit {
            it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """
                [
                  {
                    "date": "2024-02-10",
                    "cycleDayNumber": 3,
                    "bleeding": "MEDIUM",
                    "temperature": 36.4,
                    "mucus": "CREAMY",
                    "cervixOpening": "CLOSED",
                    "cervixFirmness": "FIRM",
                    "cervixPosition": "LOW",
                    "mood": "CALM",
                    "pain": ["CRAMPS"],
                    "desire": "LOW",
                    "note": "legacy note",
                    "removedLegacyKey": true
                  },
                  {
                    "date": "2024-02-11",
                    "bleeding": "BOGUS",
                    "periodProducts": ["BOGUS"],
                    "mucus": "BOGUS",
                    "cervixOpening": "BOGUS",
                    "cervixFirmness": "BOGUS",
                    "cervixPosition": "BOGUS",
                    "mood": "BOGUS",
                    "moods": ["HAPPY", "BOGUS"],
                    "pain": ["BOGUS"],
                    "symptoms": ["BOGUS"],
                    "medication": ["BOGUS"],
                    "exercise": ["BOGUS"],
                    "desire": "BOGUS",
                    "sex": "BOGUS",
                    "ovulationTest": "BOGUS",
                    "pregnancyTest": "BOGUS"
                  },
                  {
                    "date": "not-a-date",
                    "note": "skipped"
                  }
                ]
            """.trimIndent()
        }

        val loaded = prefs.loggedCycleDays.first()!!
        assertEquals(2, loaded.size)

        val legacy = loaded[0]
        assertEquals(LocalDate.of(2024, 2, 10), legacy.date)
        assertEquals(3, legacy.cycleDayNumber)
        assertEquals(BleedingIntensity.MEDIUM, legacy.bleeding)
        assertFalse(legacy.bleedingExcluded)
        assertEquals(emptyList<PeriodProduct>(), legacy.periodProducts)
        assertEquals(36.4, legacy.temperature!!, 0.0)
        assertFalse(legacy.temperatureExcluded)
        assertEquals(MucusQuality.CREAMY, legacy.mucus)
        assertEquals(CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM, CervixPosition.LOW), legacy.cervix)
        assertEquals(listOf(Mood.CALM), legacy.moods)
        assertEquals(listOf(PainType.CRAMPS), legacy.pain)
        assertEquals(emptyList<Symptom>(), legacy.symptoms)
        assertEquals(emptyList<Medication>(), legacy.medication)
        assertEquals(emptyList<Exercise>(), legacy.exercise)
        assertEquals(DesireLevel.LOW, legacy.desire)
        assertEquals("legacy note", legacy.note)
        assertEquals(emptyList<String>(), legacy.tags)
        assertNull(legacy.sex)
        assertNull(legacy.ovulationTest)
        assertNull(legacy.pregnancyTest)

        val unknownDropped = loaded[1]
        assertEquals(LocalDate.of(2024, 2, 11), unknownDropped.date)
        assertNull(unknownDropped.bleeding)
        assertNull(unknownDropped.cervix)
        assertEquals(listOf(Mood.HAPPY), unknownDropped.moods)
        assertEquals(emptyList<PainType>(), unknownDropped.pain)
    }

    @Test
    fun aCountedLastPeriodMovesWithTheDueDateAndAPickedOneStays() = withPrefs("counted_period") { prefs, _ ->
        val lastPeriod = LocalDate.of(2026, 6, 1)
        val due = lastPeriod.plusDays(280)
        for (counted in listOf(true, false)) {
            prefs.startPregnancy(lastPeriod, due, lastPeriodCounted = counted)
            prefs.updatePregnancyDueDate(due.plusDays(6))
            val record = prefs.userProfile.first().activePregnancy!!
            assertEquals(due.plusDays(6).toString(), record.dueDate)
            assertEquals(lastPeriod.plusDays(if (counted) 6 else 0).toString(), record.lastPeriodDate)
            prefs.endPregnancy(due, hideAfterEnd = false)
        }
    }

    @Test
    fun restorePregnancyDataMergesByIdSortsAndKeepsExisting() = withPrefs("restore_pregnancy") { prefs, _ ->
        val existingP1 = PregnancyRecord("p1", "2024-05-01", "2025-02-05")
        val existingP2 = PregnancyRecord("p2", "2026-01-10", "2026-10-17")
        val existingC1 = ContractionSession("c1", 2_000L, listOf(ContractionEntry(2_000L, 62_000L)))
        val existingC2 = ContractionSession("c2", 4_000L, listOf(ContractionEntry(4_000L, 44_000L)))
        val existingK1 = KickSession("k1", 3_000L, 903_000L, 5)
        val existingK2 = KickSession("k2", 8_000L, count = 2)

        prefs.restorePregnancyData(
            pregnancies = listOf(existingP1, existingP2),
            contractionSessions = listOf(existingC1, existingC2),
            kickSessions = listOf(existingK1, existingK2),
        )

        val updatedP1 = PregnancyRecord("p1", "2024-05-01", "2025-02-05", endedDate = "2025-02-01", hideAfterEnd = true)
        val addedP0 = PregnancyRecord("p0", "2023-03-01", "2023-12-06", endedDate = "2023-12-01")
        val updatedC2 = ContractionSession("c2", 4_000L, listOf(ContractionEntry(4_000L, 44_000L), ContractionEntry(304_000L)))
        val addedC0 = ContractionSession("c0", 1_000L, listOf(ContractionEntry(1_000L, 31_000L)))
        val updatedK1 = KickSession("k1", 3_000L, 903_000L, 10)
        val addedK0 = KickSession("k0", 1_500L, 601_500L, 10)

        prefs.restorePregnancyData(
            pregnancies = listOf(updatedP1, addedP0),
            contractionSessions = listOf(updatedC2, addedC0),
            kickSessions = listOf(updatedK1, addedK0),
        )

        // Restoring empty lists must not wipe existing records.
        prefs.restorePregnancyData(emptyList(), emptyList(), emptyList())

        assertEquals(listOf(addedP0, updatedP1, existingP2), prefs.userProfile.first().pregnancyRecords)
        assertEquals(listOf(addedC0, existingC1, updatedC2), prefs.contractionSessions.first())
        assertEquals(listOf(addedK0, updatedK1, existingK2), prefs.kickSessions.first())
    }
}
