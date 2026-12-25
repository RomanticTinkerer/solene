package com.solene.app.data.importers

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.ui.settings.allEnumCycleDays
import com.solene.app.ui.settings.buildCsvExport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class SoleneCsvImportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val ended = PregnancyRecord(
        "p1", "2024-01-05", "2024-10-11", "2024-10-01", hideAfterEnd = true, outcome = "birth",
        periodBackDate = "2025-01-20", lastPeriodCounted = true,
    )
    private val active = PregnancyRecord("p2", "2026-01-05", "2026-10-12")
    private val sessions = listOf(
        ContractionSession("c1", 1_000L, listOf(ContractionEntry(1_000L, 61_000L), ContractionEntry(301_000L, 361_000L))),
        ContractionSession("c2", 9_000_000L, listOf(ContractionEntry(9_000_000L))),
    )
    private val kicks = listOf(KickSession("k1", 5_000L, 65_000L, 10), KickSession("k2", 90_000L, count = 3))

    @Test
    fun everythingInTheExportComesBack() {
        val days = allEnumCycleDays() +
            // A note that looks like the next block, and a half-filled cervix.
            CycleDay(LocalDate.of(2026, 5, 1), note = "one, \"two\"\n\npregnancy_id\nthree") +
            CycleDay(LocalDate.of(2026, 5, 2), cervix = CervixState(firmness = CervixFirmness.SOFT))
        val csv = buildCsvExport(days, listOf(ended, active), sessions, kicks)

        assertEquals(AppImport("Solene", days, 0, listOf(ended, active), sessions, kicks), parseOtherAppExport(csv))
    }

    @Test
    fun aFileSavedAgainByASpreadsheetReads() {
        val csv = buildCsvExport(allEnumCycleDays(), listOf(ended), sessions, kicks)
            .replace("\n\n", "\n,,,\n").replace("\n", "\r\n").replace("true", "TRUE")
        assertEquals(
            AppImport("Solene", allEnumCycleDays(), 0, listOf(ended), sessions, kicks),
            parseOtherAppExport("\uFEFF$csv"),
        )
    }

    @Test
    fun olderExportsWithFewerColumnsRead() {
        val csv = "date,cycle_day,bleeding,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note\n" +
            "2025-03-01,1,heavy,,,,,happy;tired,,,first day\n"
        assertEquals(
            listOf(
                CycleDay(
                    LocalDate.of(2025, 3, 1),
                    cycleDayNumber = 1,
                    bleeding = BleedingIntensity.HEAVY,
                    moods = listOf(Mood.HAPPY, Mood.TIRED),
                    note = "first day",
                ),
            ),
            parseSoleneCsv(csv)!!.days,
        )
    }

    @Test
    fun whatCannotBeReadIsCountedAndNeverReopensAPregnancy() {
        val csv = "date,cycle_day,bleeding,temperature,temperature_excluded\n" +
            "01/03/2025,1,heavy,,\n2025-03-02,2,gushing,36.5,\n" +
            "\npregnancy_id,last_period_date,due_date,ended_date,hide_after_end,outcome\n" +
            "p1,2024-01-05,2024-10-11,1 Oct,false,\n"
        val import = parseSoleneCsv(csv)!!
        assertEquals(listOf(CycleDay(LocalDate.of(2025, 3, 2), cycleDayNumber = 2, temperature = 36.5)), import.days)
        assertEquals(emptyList<PregnancyRecord>(), import.pregnancies)
        assertEquals(3, import.skippedEntries)
    }

    @Test
    fun aFloFileWithACycleDayIsStillFlo() {
        assertNull(parseSoleneCsv("date,cycle_day,period,symptoms\n2024-01-01,1,heavy,cramps\n"))
    }

    @Test
    fun theQuestionNamesSoleneAndWhatIsInTheFile() {
        val import = AppImport("Solene", listOf(CycleDay(LocalDate.of(2026, 5, 1))), 0, listOf(ended), sessions, kicks)
        assertEquals(
            "Import 1 day, 1 pregnancy, 2 contraction sessions and 2 kick sessions from Solene? Days you already logged are kept.",
            appImportPrompt(import),
        )
        assertEquals(
            "Import 1 pregnancy from Solene? Days you already logged are kept.",
            appImportPrompt(AppImport("Solene", emptyList(), 0, listOf(ended))),
        )
    }

    @Test
    fun onlyWhatThePhoneDoesNotHaveIsAdded() = runBlocking {
        val file = File(tempFolder.newFolder(), "prefs.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            val prefs = UserPreferencesRepository(dataStore)
            val mine = ended.copy(hideAfterEnd = false, periodBackDate = "2024-12-01", lastPeriodCounted = true)
            val myKicks = kicks.first().copy(count = 12)
            prefs.restorePregnancyData(listOf(mine), listOf(sessions.first()), listOf(myKicks))

            assertTrue(prefs.addMissingPregnancyData(AppImport("Solene", emptyList(), 0, listOf(ended, active), sessions, kicks)))

            assertEquals(listOf(mine, active), prefs.realPregnancyRecords())
            assertEquals(sessions, prefs.contractionSessions.first())
            assertEquals(listOf(myKicks, kicks.last()), prefs.kickSessions.first())
        } finally {
            scope.cancel()
        }
    }
}
