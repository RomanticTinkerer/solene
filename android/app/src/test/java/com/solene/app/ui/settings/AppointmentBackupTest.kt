package com.solene.app.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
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

class AppointmentBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun appointmentsRoundTripThroughExportParseAndRestore() = runBlocking {
        val appointments = listOf(
            Appointment("a", "2026-12-20", 9 * 60, "Midwife", "Bring the notes"),
            Appointment("b", "2026-12-01", null, "Scan"),
        )
        val questions = listOf(
            AppointmentQuestion("q1", "Is the heartbeat steady?"),
            AppointmentQuestion("q2", "Ask about iron", asked = true),
        )
        val exported = buildJsonExport(
            days = listOf(CycleDay(LocalDate.of(2026, 9, 1), bleeding = BleedingIntensity.LIGHT)),
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2026, 12, 17),
            appVersion = "1.0.0",
            appointments = appointments,
            appointmentQuestions = questions,
        )
        val parsed = parseJsonBackup(exported)
        assertTrue(parsed is BackupParseResult.Success)
        val success = parsed as BackupParseResult.Success
        assertEquals(appointments, success.appointments)
        assertEquals(questions, success.appointmentQuestions)
        assertTrue(parseJsonBackup(exported.replace("2026-12-20", "not-a-date")) is BackupParseResult.Error)

        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "prefs.preferences_pb") },
            )
            val prefs = UserPreferencesRepository(store)
            prefs.saveAppointment(Appointment("a", "2026-01-01", null, "Old"))
            prefs.saveAppointment(Appointment("keep", "2026-11-01", null, "Keep"))
            prefs.saveQuestion(AppointmentQuestion("old", "Already written", asked = true))
            prefs.restorePregnancyData(
                emptyList(),
                emptyList(),
                emptyList(),
                success.appointments,
                success.appointmentQuestions,
            )
            val stored = prefs.appointments.first()
            assertEquals(listOf("keep", "b", "a"), stored.map { it.id })
            assertEquals("Midwife", stored.first { it.id == "a" }.title)
            assertEquals(9 * 60, stored.first { it.id == "a" }.timeMinutes)
            assertEquals("Bring the notes", stored.first { it.id == "a" }.note)
            assertNull(stored.first { it.id == "b" }.timeMinutes)
            assertEquals(
                listOf("old", "q1", "q2"),
                prefs.appointmentQuestions.first().map { it.id },
            )
            assertTrue(prefs.appointmentQuestions.first().first { it.id == "q2" }.asked)
        } finally {
            scope.cancel()
        }
    }
}
