package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Medication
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class CycleDayMedicationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasDataIsTrueWithOnlyMedication() {
        val date = LocalDate.of(2026, 10, 12)
        assertFalse(CycleDay(date = date).hasData())
        assertTrue(CycleDay(date = date, medication = listOf(Medication.PAIN_RELIEF)).hasData())
    }

    @Test
    fun medicationRoundTripAndOldStoredDayWithoutFieldLoads() = runBlocking {
        val dir = tempFolder.newFolder("medication_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            // Stored before the medication field existed.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-10-01","bleeding":"LIGHT"}]"""
            }
            val oldDay = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.LIGHT, oldDay.bleeding)
            assertEquals(emptyList<Medication>(), oldDay.medication)

            // Unknown medication names are dropped.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-10-02","medication":["PAIN_RELIEF","UNKNOWN_MED","EMERGENCY_CONTRACEPTION"]}]"""
            }
            val loadedUnknown = prefs.loggedCycleDays.first()!!.single()
            assertEquals(
                listOf(Medication.PAIN_RELIEF, Medication.EMERGENCY_CONTRACEPTION),
                loadedUnknown.medication,
            )

            val date = LocalDate.of(2026, 10, 3)
            val savedDay = CycleDay(
                date = date,
                medication = listOf(Medication.COLD_AND_FLU, Medication.ANTIBIOTICS),
            )
            prefs.saveLoggedCycleDays(listOf(savedDay))
            val reloaded = prefs.loggedCycleDays.first()!!.single()
            assertEquals(listOf(Medication.COLD_AND_FLU, Medication.ANTIBIOTICS), reloaded.medication)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun csvAndJsonExportIncludeMedication() {
        val date = LocalDate.of(2026, 10, 12)
        val day = CycleDay(
            date = date,
            medication = listOf(Medication.PAIN_RELIEF, Medication.EMERGENCY_CONTRACEPTION),
        )

        val csvRows = buildCsvExport(listOf(day), emptyList()).trim().lines()
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise",
            csvRows[0],
        )
        assertEquals("2026-10-12,,,,,,,,,,,,,,,,,pain_relief;emergency_contraception,,", csvRows[1])

        val jsonText = buildJsonExport(listOf(day), emptyList(), exportDate = date, appVersion = "1.0.0")
        val dayObj = Json.parseToJsonElement(jsonText).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertEquals(
            listOf("pain_relief", "emergency_contraception"),
            dayObj["medication"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val emptyDayJson = buildJsonExport(listOf(CycleDay(date = date)), emptyList(), exportDate = date, appVersion = "1.0.0")
        val emptyDayObj = Json.parseToJsonElement(emptyDayJson).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertFalse("medication" in emptyDayObj)
    }

    @Test
    fun medicationArticleLoadsById() {
        val dir = listOf(
            File("src/main/assets/articles"),
            File("android/app/src/main/assets/articles"),
        ).first(File::isDirectory)
        val repo = ArticleRepository(
            listFiles = { dir.list()?.toList().orEmpty() },
            openFile = { name -> File(dir, name).inputStream() },
        )
        val article = repo.getById("medication")
        assertEquals("medication", article?.meta?.id)
        assertTrue(article?.bodyMarkdown?.isNotBlank() == true)
    }
}
