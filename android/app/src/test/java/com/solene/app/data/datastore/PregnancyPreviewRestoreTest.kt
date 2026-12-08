package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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

class PregnancyPreviewRestoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resetOnboardingEndsThePreviewAndBackupsSkipTheFakeRecords() = runBlocking {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(dataStore, pregnancyPreviewSnapshot = File(dir, "snapshot.json"))
            val fake = PregnancyRecord(id = "fake", lastPeriodDate = "2026-10-01", dueDate = "2027-07-08")

            prefs.startPregnancy(LocalDate.of(2026, 11, 1), LocalDate.of(2027, 8, 8))
            val real = prefs.userProfile.first().pregnancyRecords
            assertEquals(PregnancyPreviewResult.SHOWN, prefs.showPregnancyPreview { listOf(fake) })
            assertTrue(prefs.pregnancyPreviewOn.value)
            assertEquals(listOf(fake), prefs.userProfile.first().pregnancyRecords)
            assertEquals(real, prefs.realPregnancyRecords())

            prefs.resetOnboarding()

            assertFalse(prefs.pregnancyPreviewOn.value)
            assertEquals(real, prefs.userProfile.first().pregnancyRecords)
        } finally {
            scope.cancel()
        }
    }
}
