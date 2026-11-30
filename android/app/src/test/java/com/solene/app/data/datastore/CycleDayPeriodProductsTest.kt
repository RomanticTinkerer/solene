package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.PeriodProduct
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

class CycleDayPeriodProductsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasDataIsTrueWithOnlyPeriodProducts() {
        val date = LocalDate.of(2026, 10, 12)
        assertFalse(CycleDay(date = date).hasData())
        assertTrue(CycleDay(date = date, periodProducts = listOf(PeriodProduct.CUP)).hasData())
    }

    @Test
    fun periodProductsRoundTripAndOldStoredDayWithoutFieldLoads() = runBlocking {
        val dir = tempFolder.newFolder("period_products_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            // Stored before the periodProducts field existed.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-10-01","bleeding":"LIGHT"}]"""
            }
            val oldDay = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.LIGHT, oldDay.bleeding)
            assertEquals(emptyList<PeriodProduct>(), oldDay.periodProducts)

            // Unknown product names are dropped.
            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-10-02","bleeding":"MEDIUM","periodProducts":["PAD","UNKNOWN_PRODUCT","PERIOD_UNDERWEAR"]}]"""
            }
            val loadedUnknown = prefs.loggedCycleDays.first()!!.single()
            assertEquals(listOf(PeriodProduct.PAD, PeriodProduct.PERIOD_UNDERWEAR), loadedUnknown.periodProducts)

            val date = LocalDate.of(2026, 10, 3)
            val savedDay = CycleDay(
                date = date,
                bleeding = BleedingIntensity.HEAVY,
                periodProducts = listOf(PeriodProduct.TAMPON, PeriodProduct.DISC, PeriodProduct.LINER),
            )
            prefs.saveLoggedCycleDays(listOf(savedDay))
            val reloaded = prefs.loggedCycleDays.first()!!.single()
            assertEquals(listOf(PeriodProduct.TAMPON, PeriodProduct.DISC, PeriodProduct.LINER), reloaded.periodProducts)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun csvAndJsonExportIncludePeriodProducts() {
        val date = LocalDate.of(2026, 10, 12)
        val day = CycleDay(
            date = date,
            bleeding = BleedingIntensity.MEDIUM,
            periodProducts = listOf(PeriodProduct.CUP, PeriodProduct.PERIOD_UNDERWEAR),
        )

        val csvRows = buildCsvExport(listOf(day), emptyList()).trim().lines()
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise",
            csvRows[0],
        )
        assertEquals("2026-10-12,,medium,,,,,,,,,,,,,,,,cup;period_underwear,", csvRows[1])

        val jsonText = buildJsonExport(listOf(day), emptyList(), exportDate = date, appVersion = "1.0.0")
        val dayObj = Json.parseToJsonElement(jsonText).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertEquals(
            listOf("cup", "period_underwear"),
            dayObj["period_products"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val emptyDayJson = buildJsonExport(listOf(CycleDay(date = date)), emptyList(), exportDate = date, appVersion = "1.0.0")
        val emptyDayObj = Json.parseToJsonElement(emptyDayJson).jsonObject["cycle_days"]!!.jsonArray[0].jsonObject
        assertFalse("period_products" in emptyDayObj)
    }
}
