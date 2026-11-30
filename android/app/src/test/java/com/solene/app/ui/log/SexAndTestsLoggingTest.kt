package com.solene.app.ui.log

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.TestResult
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class SexAndTestsLoggingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val date = LocalDate.of(2026, 10, 14)

    @Test
    fun hasDataCountsEachNewFieldAlone() {
        assertFalse(CycleDay(date = date).hasData())
        assertTrue(CycleDay(date = date, sex = SexActivity.PROTECTED).hasData())
        assertTrue(CycleDay(date = date, ovulationTest = TestResult.POSITIVE).hasData())
        assertTrue(CycleDay(date = date, pregnancyTest = TestResult.NEGATIVE).hasData())
    }

    @Test
    fun storageRoundTripsAllThreeFieldsAndLoadsOldDataWithoutThem() = runBlocking {
        val dir = tempFolder.newFolder("sex_and_tests_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            // Stored JSON written before sex and test fields existed.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-10-13","bleeding":"LIGHT"}]"""
            }
            val legacy = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.LIGHT, legacy.bleeding)
            assertNull(legacy.sex)
            assertNull(legacy.ovulationTest)
            assertNull(legacy.pregnancyTest)

            val savedDay = CycleDay(
                date = date,
                sex = SexActivity.UNPROTECTED,
                ovulationTest = TestResult.POSITIVE,
                pregnancyTest = TestResult.UNCLEAR,
            )
            prefs.saveLoggedCycleDays(listOf(savedDay))
            val loaded = prefs.loggedCycleDays.first()!!.single()
            assertEquals(SexActivity.UNPROTECTED, loaded.sex)
            assertEquals(TestResult.POSITIVE, loaded.ovulationTest)
            assertEquals(TestResult.UNCLEAR, loaded.pregnancyTest)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun csvAndJsonExportIncludeAndOmitSexAndTestsCorrectly() {
        val populated = CycleDay(
            date = date,
            sex = SexActivity.PROTECTED,
            ovulationTest = TestResult.NEGATIVE,
            pregnancyTest = TestResult.POSITIVE,
        )
        val empty = CycleDay(date = date.plusDays(1))

        val csvRows = buildCsvExport(listOf(populated, empty), emptyList()).trim().lines()
        assertEquals(3, csvRows.size)
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise",
            csvRows[0],
        )
        assertEquals("2026-10-14,,,,,,,,,,,,,protected,negative,positive,,,,", csvRows[1])
        assertEquals("2026-10-15,,,,,,,,,,,,,,,,,,,", csvRows[2])

        val jsonText = buildJsonExport(
            listOf(populated, empty),
            emptyList(),
            exportDate = date,
            appVersion = "1.0.0",
        )
        val cycleDays = Json.parseToJsonElement(jsonText).jsonObject["cycle_days"]!!.jsonArray
        val firstObj = cycleDays[0].jsonObject
        assertEquals("protected", firstObj["sex"]?.jsonPrimitive?.content)
        assertEquals("negative", firstObj["ovulation_test"]?.jsonPrimitive?.content)
        assertEquals("positive", firstObj["pregnancy_test"]?.jsonPrimitive?.content)

        val secondObj = cycleDays[1].jsonObject
        assertFalse("sex" in secondObj)
        assertFalse("ovulation_test" in secondObj)
        assertFalse("pregnancy_test" in secondObj)
    }
}
