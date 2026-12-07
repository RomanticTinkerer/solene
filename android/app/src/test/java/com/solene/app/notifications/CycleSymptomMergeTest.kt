package com.solene.app.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.data.time.SoleneClock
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
import com.solene.app.testutil.parseCsv
import com.solene.app.ui.settings.buildCsvExport
import com.solene.app.ui.settings.buildJsonExport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class CycleSymptomMergeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val date = LocalDate.of(2026, 10, 12)

    @Test
    fun mergeCycleDaySymptomAddsCrampsWhilePreservingOtherFields() {
        val existing = CycleDay(
            date = date,
            bleeding = BleedingIntensity.MEDIUM,
            temperature = 36.65,
            temperatureExcluded = true,
            mucus = MucusQuality.CREAMY,
            cervix = CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM, CervixPosition.LOW),
            moods = listOf(Mood.CALM),
            pain = listOf(PainType.HEADACHE),
            desire = DesireLevel.LOW,
            note = "Morning walk",
        )

        val merged = mergeCycleDaySymptom(existing, date, addPain = PainType.CRAMPS)

        assertEquals(BleedingIntensity.MEDIUM, merged.bleeding)
        assertEquals(36.65, merged.temperature)
        assertTrue(merged.temperatureExcluded)
        assertEquals(MucusQuality.CREAMY, merged.mucus)
        assertEquals(existing.cervix, merged.cervix)
        assertEquals(listOf(Mood.CALM), merged.moods)
        assertEquals(listOf(PainType.HEADACHE, PainType.CRAMPS), merged.pain)
        assertEquals(DesireLevel.LOW, merged.desire)
        assertEquals("Morning walk", merged.note)
    }

    @Test
    fun mergeCycleDaySymptomDoesNotDuplicatePainAndSetsUnmotivatedMood() {
        val existing = CycleDay(
            date = date,
            bleeding = BleedingIntensity.LIGHT,
            temperature = 36.4,
            moods = listOf(Mood.ANXIOUS),
            pain = listOf(PainType.CRAMPS),
            note = "Slept poorly",
        )

        val mergedPainAgain = mergeCycleDaySymptom(existing, date, addPain = PainType.CRAMPS)
        assertEquals(listOf(PainType.CRAMPS), mergedPainAgain.pain)

        val mergedMood = mergeCycleDaySymptom(mergedPainAgain, date, mood = Mood.UNMOTIVATED)
        assertEquals(listOf(Mood.ANXIOUS, Mood.UNMOTIVATED), mergedMood.moods)
        assertEquals(mergedMood, mergeCycleDaySymptom(mergedMood, date, mood = Mood.UNMOTIVATED))
        assertEquals(BleedingIntensity.LIGHT, mergedMood.bleeding)
        assertEquals(36.4, mergedMood.temperature)
        assertEquals(listOf(PainType.CRAMPS), mergedMood.pain)
        assertEquals("Slept poorly", mergedMood.note)
    }

    @Test
    fun mergeTodaySymptomPersistsAcrossRepoAndPreservesFields() = runBlocking {
        val dir = tempFolder.newFolder("merge_today")
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)
            val simulatedToday = LocalDate.of(2026, 10, 15)
            prefs.completeOnboarding(
                lastPeriodDate = simulatedToday.minusDays(10),
                avgCycleLength = 28,
                avgPeriodLength = 5,
            )
            prefs.updateDeveloperOptions(true)
            prefs.updateSimulatedDate(simulatedToday)
            prefs.saveLoggedCycleDays(
                listOf(
                    CycleDay(
                        date = simulatedToday,
                        bleeding = BleedingIntensity.SPOTTING,
                        temperature = 36.55,
                        mucus = MucusQuality.MOIST,
                        note = "Early check",
                    ),
                ),
            )

            val repo = UserCycleRepository(prefs, TestModels.engine(), SoleneClock())
            repo.mergeTodaySymptom(addPain = PainType.CRAMPS)
            repo.mergeTodaySymptom(mood = Mood.UNMOTIVATED)

            val saved = prefs.loggedCycleDays.first()?.find { it.date == simulatedToday }
            assertEquals(BleedingIntensity.SPOTTING, saved?.bleeding)
            assertEquals(36.55, saved?.temperature)
            assertEquals(MucusQuality.MOIST, saved?.mucus)
            assertEquals("Early check", saved?.note)
            assertEquals(listOf(PainType.CRAMPS), saved?.pain)
            assertEquals(listOf(Mood.UNMOTIVATED), saved?.moods)

            // A tap after midnight on last evening's notification still logs last evening.
            val yesterday = simulatedToday.minusDays(1)
            repo.mergeTodaySymptom(mood = Mood.TIRED, date = yesterday)
            val days = prefs.loggedCycleDays.first().orEmpty()
            assertEquals(listOf(Mood.TIRED), days.find { it.date == yesterday }?.moods)
            assertEquals(listOf(Mood.UNMOTIVATED), days.find { it.date == simulatedToday }?.moods)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun csvAndJsonExportIncludeUnmotivatedMoodCleanly() {
        val day = CycleDay(date = date, cycleDayNumber = 5, moods = listOf(Mood.TIRED, Mood.UNMOTIVATED))

        val csv = parseCsv(buildCsvExport(listOf(day), emptyList()))
        assertEquals(1, csv.rows.size)
        val row = csv.rows[0]
        assertEquals("2026-10-12", row["date"])
        assertEquals("5", row["cycle_day"])
        assertEquals("tired;unmotivated", row["mood"])
        assertEquals("", row["pain"])

        val jsonText = buildJsonExport(listOf(day), emptyList(), exportDate = date, appVersion = "1.0.0")
        val jsonObj = Json.parseToJsonElement(jsonText).jsonObject
        val firstDay = jsonObj["cycle_days"]!!.jsonArray[0].jsonObject
        assertEquals(listOf("tired", "unmotivated"), firstDay["mood"]!!.jsonArray.map { it.jsonPrimitive.content })
    }
}
