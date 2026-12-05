package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.ui.settings.BackupParseResult
import com.solene.app.ui.settings.buildJsonExport
import com.solene.app.ui.settings.parseJsonBackup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class PregnancyDayLogTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val date = LocalDate.of(2026, 11, 20)
    private val day = CycleDay(
        date = date,
        pregnancySymptoms = listOf(PregnancySymptom.HEARTBURN, PregnancySymptom.FETAL_MOVEMENT),
    )

    @Test
    fun pregnancySymptomsAloneCountAsData() {
        assertTrue(day.hasData())
        assertFalse(CycleDay(date = date).hasData())
    }

    @Test
    fun storedDayRoundTripsAndOldDayWithoutFieldLoads() = runBlocking {
        val dir = tempFolder.newFolder("pregnancy_prefs")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore)

            dataStore.edit {
                it[PreferenceKeys.LOGGED_CYCLE_DAYS] =
                    """[{"date":"2026-11-01","pain":["NAUSEA"]},{"date":"2026-11-02","pregnancySymptoms":["POOR_SLEEP","UNKNOWN"]}]"""
            }
            val (old, unknown) = prefs.loggedCycleDays.first()!!
            assertEquals(emptyList<PregnancySymptom>(), old.pregnancySymptoms)
            assertEquals(listOf(PregnancySymptom.POOR_SLEEP), unknown.pregnancySymptoms)

            prefs.saveLoggedCycleDays(listOf(day))
            assertEquals(day.pregnancySymptoms, prefs.loggedCycleDays.first()!!.single().pregnancySymptoms)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun jsonBackupRoundTripsAndOlderBackupWithoutFieldRestores() {
        val exported = buildJsonExport(listOf(day), emptyList(), exportDate = date, appVersion = "1.0.0")
        assertTrue("\"pregnancy_symptoms\"" in exported)
        assertEquals(BackupParseResult.Success(listOf(day)), parseJsonBackup(exported))

        val withoutField = buildJsonExport(listOf(CycleDay(date = date, note = "x")), emptyList(), date, "1.0.0")
        assertFalse("pregnancy_symptoms" in withoutField)
        val restored = parseJsonBackup(withoutField) as BackupParseResult.Success
        assertEquals(emptyList<PregnancySymptom>(), restored.days.single().pregnancySymptoms)
    }

    @Test
    fun pregnancySymptomsArticleLoadsById() {
        val dir = listOf(File("src/main/assets/articles"), File("android/app/src/main/assets/articles")).first(File::isDirectory)
        val repo = ArticleRepository(
            listFiles = { dir.list()?.toList().orEmpty() },
            openFile = { name -> File(dir, name).inputStream() },
        )
        assertEquals("pregnancy-symptoms", repo.getById("pregnancy-symptoms")?.meta?.id)
    }
}
