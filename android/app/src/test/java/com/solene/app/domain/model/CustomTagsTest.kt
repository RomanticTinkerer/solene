package com.solene.app.domain.model

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.prediction.TestModels
import com.solene.app.data.repository.UserCycleRepository
import com.solene.app.data.time.SoleneClock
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class CustomTagsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val date = LocalDate.of(2026, 10, 12)

    @Test
    fun normalizesTypedTags() {
        assertEquals("long walk", normalizeTag("  long \t  walk \n"))
        assertEquals("gym travel", normalizeTag("gym;travel"))
        assertEquals("a".repeat(MAX_TAG_LENGTH), normalizeTag("a".repeat(40)))
        assertEquals("a".repeat(29), normalizeTag("a".repeat(29) + " b"))
        assertNull(normalizeTag(""))
        assertNull(normalizeTag("   "))
        assertNull(normalizeTag(";;;"))
        assertNull(normalizeTag(" ; "))
        assertEquals("Migraine", normalizeTag(" migraine ", known = listOf("gym", "Migraine")))
        assertEquals("Gym", normalizeTag("GYM", known = listOf("Gym")))
        assertEquals("travel", normalizeTag("travel", known = listOf("gym")))
    }

    @Test
    fun normalizesEmojiAndNeverSplitsSurrogatePairAtMaxLength() {
        assertEquals("💧", normalizeTag(" 💧 "))
        assertEquals("🏃 gym run", normalizeTag(" 🏃  gym;run "))
        assertEquals("😀".repeat(15), normalizeTag("😀".repeat(20)))
        val boundary = normalizeTag("a".repeat(29) + "😀")!!
        assertEquals("a".repeat(29), boundary)
        assertFalse(boundary.last().isHighSurrogate())
        assertEquals("💧 gym", normalizeTag("💧 GYM", known = listOf("💧 gym")))
    }

    @Test
    fun tagsAloneCountAsData() {
        assertFalse(CycleDay(date = date).hasData())
        assertTrue(CycleDay(date = date, tags = listOf("gym")).hasData())
    }

    @Test
    fun usedTagsAreDistinctIgnoringCaseAndSorted() {
        assertEquals(emptyList<String>(), distinctSortedTags(emptyList()))
        assertEquals(
            listOf("gym", "Migraine", "travel", "💧 swim"),
            distinctSortedTags(listOf("travel", "💧 swim", "Migraine", "gym", "migraine", "Travel", "💧 SWIM")),
        )
    }

    @Test
    fun tagsRoundTripThroughStorageAndOldDaysStillLoad() = runBlocking {
        val dir = tempFolder.newFolder("tags_storage")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] = """[{"date":"2026-10-11","bleeding":"LIGHT","note":"old"}]"""
            }
            val old = prefs.loggedCycleDays.first()!!.single()
            assertEquals(BleedingIntensity.LIGHT, old.bleeding)
            assertEquals(emptyList<String>(), old.tags)

            prefs.completeOnboarding(lastPeriodDate = date.minusDays(10), avgCycleLength = 28, avgPeriodLength = 5)
            prefs.saveLoggedCycleDays(
                listOf(
                    old,
                    CycleDay(date = date, tags = listOf("travel", "Gym")),
                    CycleDay(date = date.plusDays(1), tags = listOf("gym", "migraine")),
                ),
            )
            assertEquals(listOf("travel", "Gym"), prefs.loggedCycleDays.first()!!.first { it.date == date }.tags)

            val repo = UserCycleRepository(prefs, TestModels.engine(), SoleneClock())
            repo.updates.first()
            assertEquals(listOf("Gym", "migraine", "travel"), repo.getUsedTags())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun exportsTagsInCsvAndJson() {
        val day = CycleDay(date = date, note = "ok", tags = listOf("gym", "rest, then walk", "say \"hi\""))

        val csv = parseCsv(buildCsvExport(listOf(day), emptyList()))
        assertEquals(1, csv.rows.size)
        val row = csv.rows[0]
        assertEquals("2026-10-12", row["date"])
        assertEquals("ok", row["note"])
        assertEquals("gym;rest, then walk;say \"hi\"", row["tags"])
        assertEquals("", row["sex"])

        val json = Json.parseToJsonElement(
            buildJsonExport(listOf(day, CycleDay(date = date.plusDays(1), note = "x")), emptyList(), date, "1.0.0"),
        ).jsonObject["cycle_days"]!!.jsonArray
        assertEquals(
            listOf("gym", "rest, then walk", "say \"hi\""),
            json[0].jsonObject["tags"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertFalse("tags" in json[1].jsonObject)
    }
}
