package com.solene.app.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PairingCode
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.ShareField
import com.solene.app.data.prediction.CycleHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.util.Base64

class DeveloperDataTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun demoCyclesGiveTheirLengthsAndEndOnTheCurrentCycleDay() {
        val days = DemoCycles.days(today)
        val starts = CycleHistory.periodStarts(days, DemoCycles.currentStart(today), today)
        val cycles = CycleHistory.completedCycles(starts, emptyList(), DemoCycles.currentStart(today))

        assertEquals(DemoCycles.LENGTHS, cycles.map { it.length })
        assertEquals(today.minusDays(DemoCycles.CURRENT_CYCLE_DAY - 1L), starts.last())
        assertEquals(today, days.last().date)
        assertTrue(days.none { it.date.isAfter(today) })
        assertEquals(days.size, days.map { it.date }.distinct().size)
    }

    @Test
    fun everyDemoDayIsTaggedSoItNeverPassesAsRealData() {
        assertTrue(DemoCycles.days(today).all { it.tags == listOf(DemoCycles.TAG) })
    }

    @Test
    fun demoTemperatureRisesAfterOvulation() {
        val firstCycle = DemoCycles.days(today).take(DemoCycles.LENGTHS.first())
        val ovulation = DemoCycles.LENGTHS.first() - 14
        val before = firstCycle.take(ovulation + 1).mapNotNull { it.temperature }.max()
        val after = firstCycle.drop(ovulation + 1).mapNotNull { it.temperature }.min()
        assertTrue("$after should be above $before", after > before)
    }

    @Test
    fun cycleLengthsParseCommasAndSpaces() {
        assertEquals(listOf(28, 30, 27), parseCycleLengths("28, 30 27"))
        assertEquals(emptyList<Int>(), parseCycleLengths("  "))
    }

    @Test
    fun cycleLengthsRejectWordsAndOutOfRange() {
        assertNull(parseCycleLengths("28, abc"))
        assertNull(parseCycleLengths("17"))
        assertNull(parseCycleLengths("61"))
    }

    @Test
    fun historyCannotStartInTheFuture() {
        assertNotNull(cycleHistoryError(today.plusDays(1), "28", today))
        assertNotNull(cycleHistoryError(today, "28, 5", today))
        assertNull(cycleHistoryError(today, "", today))
    }

    @Test
    fun warningsNameTheLoggedDaysThatGo() {
        assertEquals(R.string.settings_dev_demo_warning, devDataWarning(DevDataAction.DEMO))
        assertEquals(R.string.settings_dev_reset_warning, devDataWarning(DevDataAction.RESET_ONBOARDING))
        assertEquals(R.string.settings_dev_wipe_warning, devDataWarning(DevDataAction.WIPE))
    }

    @Test
    fun wipeAllDataClearsProfilePhotoAndPartnerState() = runBlocking {
        val dir = tempFolder.newFolder("wipe_test")
        val photo = File(dir, "profile_photo.jpg").apply { writeText("photo") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "solene_prefs.preferences_pb") },
            )
            val partnerStore = PartnerStore(dataStore)
            val userPrefs = UserPreferencesRepository(dataStore, photo, partnerStore::wipe)

            userPrefs.completeOnboarding(today.minusDays(10), 28, 5)
            partnerStore.setMyName("Alex")
            partnerStore.markBluetoothAsked()
            partnerStore.setShared(ShareField.ON_PERIOD, false)
            partnerStore.setPreviewSnapshot(
                PartnerSnapshot(at = "2026-12-06T12:00:00Z", day = 5, phase = 1),
                partnerName = "Sam",
                switchToPartnerRole = true,
            )

            userPrefs.wipeAllData()

            assertFalse(photo.exists())
            assertFalse(userPrefs.isOnboardingCompleted.first())
            val partner = partnerStore.settings.first()
            assertEquals(PartnerRole.TRACKER, partner.role)
            assertEquals("", partner.myName)
            assertNull(partner.partnerName)
            assertNull(partner.peerPublicKey)
            assertFalse(partner.bluetoothAsked)
            assertNull(partnerStore.latestSnapshot.first())
            assertTrue(dataStore.data.first().asMap().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pairingDuringThePartnerPreviewPutsTheRealRoleBackFirst() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder("pair_test"), "solene_prefs.preferences_pb") },
            )
            // A stored public key keeps the store away from the Keystore, which only exists on a phone.
            val mine = PartnerCrypto.newKeyPair().public.encoded
            dataStore.edit { it[stringPreferencesKey("partner_my_public_key")] = Base64.getEncoder().encodeToString(mine) }
            val store = PartnerStore(dataStore)
            store.setPreviewSnapshot(PartnerSnapshot(at = "2026-12-06T12:00:00Z", day = 5), "Sam", switchToPartnerRole = true)
            assertEquals(PartnerRole.PARTNER, store.settings.first().role)

            assertTrue(store.pair(PairingCode(PartnerCrypto.newKeyPair().public.encoded, "Dev")))

            assertEquals(PartnerRole.TRACKER, store.settings.first().role)
            assertEquals("Dev", store.settings.first().partnerName)
            assertNull(store.latestSnapshot.first())
            assertFalse(store.previewActive.first())
        } finally {
            scope.cancel()
        }
    }
}
