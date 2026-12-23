package com.solene.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.pregnancy.Appointments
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

class AppointmentPreviewTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun contractionsAndKicksInThePreviewStayOutOfTheRealLists() = runBlocking {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "prefs.preferences_pb") },
            )
            fun open() = UserPreferencesRepository(
                dataStore,
                pregnancyPreviewSnapshot = File(dir, "snapshot.json"),
                appointmentPreviewFile = File(dir, "preview.json"),
            )
            val prefs = open()
            val rule = ContractionAlertRule(5, 60, 60)
            prefs.startContraction(0L)
            prefs.stopActiveContraction(60_000L)
            prefs.updateContractionAlertRule(rule)
            prefs.startKickSession(0L)
            prefs.finishKickSession(60_000L)
            val contractions = prefs.contractionSessions.first()
            val kicks = prefs.kickSessions.first()

            assertEquals(PregnancyPreviewResult.SHOWN, prefs.showPregnancyPreview { it })
            assertEquals(contractions, prefs.shownContractionSessions.first())
            assertEquals(kicks, prefs.shownKickSessions.first())
            prefs.startContraction(300_000L)
            prefs.updateContractionAlertRule(null)
            prefs.startKickSession(300_000L)

            // Also after the app starts again.
            listOf(prefs, open()).forEach {
                assertEquals(2, it.shownContractionSessions.first().single().entries.size)
                assertEquals(null, it.shownContractionAlertRule.first())
                assertEquals(2, it.shownKickSessions.first().size)
                assertEquals(contractions, it.contractionSessions.first())
                assertEquals(rule, it.contractionAlertRule.first())
                assertEquals(kicks, it.kickSessions.first())
            }

            assertTrue(prefs.endPregnancyPreview())
            assertEquals(contractions, prefs.shownContractionSessions.first())
            assertEquals(rule, prefs.shownContractionAlertRule.first())
            assertEquals(kicks, prefs.shownKickSessions.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun previewEditsStayOutOfTheRealLists() = runBlocking {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "prefs.preferences_pb") },
            )
            val previewFile = File(dir, "appointments.json")
            val prefs = UserPreferencesRepository(
                dataStore,
                pregnancyPreviewSnapshot = File(dir, "snapshot.json"),
                appointmentPreviewFile = previewFile,
            )
            val real = Appointment("real", "2026-12-20", 10 * 60, "Midwife", "Bring notes")
            val question = AppointmentQuestion("q", "Ask about iron")
            prefs.saveAppointment(real)
            prefs.saveQuestion(question)

            assertEquals(PregnancyPreviewResult.SHOWN, prefs.showPregnancyPreview { it })

            prefs.saveAppointment(Appointment("preview", "2026-12-21", null, "Scan"))
            prefs.saveAppointment(real.copy(title = "Changed in preview"))
            prefs.saveQuestion(AppointmentQuestion("q2", "Only in the preview"))
            prefs.setQuestionAsked("q", true)

            // Doctor's report and backup read these, not the preview copy.
            assertEquals(listOf(real), prefs.appointments.first())
            assertEquals(listOf(question), prefs.appointmentQuestions.first())
            assertEquals("Changed in preview", prefs.shownAppointments.first().first { it.id == "real" }.title)
            assertTrue(prefs.shownAppointments.first().any { it.id == "preview" })
            assertTrue(prefs.shownAppointmentQuestions.first().first { it.id == "q" }.asked)
            assertFalse(prefs.shownAppointmentQuestions.first().first { it.id == "q2" }.asked)
            assertEquals(1, Appointments.openCount(prefs.shownAppointmentQuestions.first()))

            assertTrue(prefs.endPregnancyPreview())
            assertFalse(prefs.pregnancyPreviewOn.value)
            assertFalse(previewFile.exists())
            assertEquals(listOf(real), prefs.appointments.first())
            assertEquals(listOf(real), prefs.shownAppointments.first())
            assertEquals(listOf(question), prefs.appointmentQuestions.first())
            assertEquals(listOf(question), prefs.shownAppointmentQuestions.first())
        } finally {
            scope.cancel()
        }
    }
}
