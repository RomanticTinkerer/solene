package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Symptom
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

class CycleDaySymptomsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasDataIsTrueWithOnlySymptoms() {
        val date = LocalDate.of(2026, 10, 12)
        assertFalse(CycleDay(date = date).hasData())
        assertTrue(CycleDay(date = date, symptoms = listOf(Symptom.INSOMNIA)).hasData())
    }

    @Test
    fun symptomsRoundTripAndOldStoredDayWithoutFieldLoads() = runBlocking {
        val dir = tempFolder.newFolder("symptoms_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            // Stored before the symptoms field existed.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-10-01","bleeding":"LIGHT"}]"""
            }
            val oldDay = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.LIGHT, oldDay.bleeding)
            assertEquals(emptyList<Symptom>(), oldDay.symptoms)

            // Unknown symptom names are dropped, matching pain behavior.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-10-02","symptoms":["ACNE","UNKNOWN_SYMPTOM","UNUSUAL_DISCHARGE"]}]"""
            }
            val loadedUnknown = prefs.loggedCycleDays.first()!!.single()
            assertEquals(listOf(Symptom.ACNE, Symptom.UNUSUAL_DISCHARGE), loadedUnknown.symptoms)

            val date = LocalDate.of(2026, 10, 3)
            val savedDay = CycleDay(
                date = date,
                symptoms = listOf(
                    Symptom.CRAVINGS,
                    Symptom.DIZZINESS,
                    Symptom.HOT_FLASHES,
                    Symptom.NIGHT_SWEATS,
                    Symptom.SWELLING,
                ),
            )
            prefs.saveLoggedCycleDays(listOf(savedDay))
            val reloaded = prefs.loggedCycleDays.first()!!.single()
            assertEquals(
                listOf(
                    Symptom.CRAVINGS,
                    Symptom.DIZZINESS,
                    Symptom.HOT_FLASHES,
                    Symptom.NIGHT_SWEATS,
                    Symptom.SWELLING,
                ),
                reloaded.symptoms,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun csvAndJsonExportIncludeSymptoms() {
        val date = LocalDate.of(2026, 10, 12)
        val day = CycleDay(
            date = date,
            symptoms = listOf(Symptom.ACNE, Symptom.UNUSUAL_DISCHARGE),
        )

        val csvRows = buildCsvExport(listOf(day), emptyList()).trim().lines()
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise",
            csvRows[0],
        )
        assertEquals("2026-10-12,,,,,,,,,,,,,,,,acne;unusual_discharge,,,", csvRows[1])

        val jsonText = buildJsonExport(listOf(day), emptyList(), exportDate = date, appVersion = "1.0.0")
        val dayObj = Json.parseToJsonElement(jsonText).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertEquals(
            listOf("acne", "unusual_discharge"),
            dayObj["symptoms"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val emptyDayJson = buildJsonExport(listOf(CycleDay(date = date)), emptyList(), exportDate = date, appVersion = "1.0.0")
        val emptyDayObj = Json.parseToJsonElement(emptyDayJson).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertFalse("symptoms" in emptyDayObj)
    }

    @Test
    fun symptomsArticleLoadsById() {
        val dir = listOf(
            File("src/main/assets/articles"),
            File("android/app/src/main/assets/articles"),
        ).first(File::isDirectory)
        val repo = ArticleRepository(
            listFiles = { dir.list()?.toList().orEmpty() },
            openFile = { name -> File(dir, name).inputStream() },
        )
        val article = repo.getById("symptoms")
        assertEquals("symptoms", article?.meta?.id)
        assertTrue(article?.bodyMarkdown?.isNotBlank() == true)
    }
}
