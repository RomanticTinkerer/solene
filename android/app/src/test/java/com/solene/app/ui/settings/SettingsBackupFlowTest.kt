package com.solene.app.ui.settings

import com.solene.app.R
import com.solene.app.data.backup.BackupCrypto
import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.importers.FloImport
import com.solene.app.data.importers.parseOtherAppExport
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SettingsBackupFlowTest {

    private val passphrase = "correct horse"

    private fun state() = SettingsUiState(
        today = LocalDate.of(2026, 6, 1),
        stepGoalInput = "8000",
        pendingEncryptedBackup = "old-secret",
        unlockingBackup = true,
        encryptedBackupError = ShownText(literal = "Wrong passphrase, or this backup was changed."),
    )

    @Test
    fun passphraseForcesEncryptedJsonAndNeverReturnsPlaintext() {
        val json = """{"app":"Solene","cycle_days":[{"date":"2024-01-01","note":"hi"}]}"""
        val csv = "date,bleeding\n2024-01-01,heavy\n"

        assertEquals(ExportFormat.JSON, exportFormatFor("CSV", passphrase))
        assertEquals(ExportFormat.JSON, exportFormatFor("CSV", "  secret"))
        assertEquals(ExportFormat.CSV, exportFormatFor("CSV", null))
        assertEquals(ExportFormat.CSV, exportFormatFor("CSV", ""))
        assertEquals(ExportFormat.CSV, exportFormatFor("nope", null))
        assertEquals(ExportFormat.JSON, exportFormatFor("JSON", null))

        val format = exportFormatFor("CSV", passphrase)
        val body = if (format == ExportFormat.JSON) json else csv
        val locked = protectExport(format, passphrase, body)!!
        assertTrue(BackupCrypto.isEncryptedBackup(locked))
        assertFalse(locked.contains(json))
        assertEquals(json, BackupCrypto.decryptBackup(locked, passphrase).getOrThrow())

        assertNull(protectExport(ExportFormat.CSV, passphrase, csv))
        assertEquals(csv, protectExport(ExportFormat.CSV, null, csv))
        assertEquals(json, protectExport(ExportFormat.JSON, "", json))
        assertEquals(json, protectExport(ExportFormat.JSON, null, json))
        assertFalse(BackupCrypto.isEncryptedBackup(json))
    }

    @Test
    fun encryptedExportRoundTripsDaysPregnanciesKicksContractionsAndSettings() {
        val note = "café 🩸 " + "n".repeat(20_000)
        val day = CycleDay(
            date = LocalDate.of(2024, 2, 29),
            bleeding = BleedingIntensity.HEAVY,
            temperature = 36.6,
            note = note,
        )
        val pregnancies = listOf(
            PregnancyRecord("p1", "2024-03-01", "2024-12-06", endedDate = "2024-11-20", hideAfterEnd = true, outcome = "birth"),
        )
        val contractions = listOf(
            ContractionSession("c1", 1_000L, listOf(ContractionEntry(1_000L, 70_000L), ContractionEntry(200_000L))),
        )
        val kicks = listOf(KickSession("k1", 5_000L, 65_000L, 10))
        val settings = BackupSettings(nfpMethod = "Off, periods only", reminderEnabled = true)
        val exported = buildJsonExport(
            days = listOf(day),
            pregnancies = pregnancies,
            exportDate = LocalDate.of(2024, 12, 1),
            appVersion = "1.2.3",
            contractionSessions = contractions,
            kickSessions = kicks,
            displayName = "Renée",
            settings = settings,
        )
        val wrapped = BackupCrypto.encryptBackup(exported, passphrase)
        assertTrue(BackupCrypto.isEncryptedBackup(wrapped))
        assertFalse(wrapped.contains(note))
        assertFalse(wrapped.contains("Renée"))

        val opened = BackupCrypto.decryptBackup(wrapped, passphrase).getOrThrow()
        val parsed = parseJsonBackup(opened) as BackupParseResult.Success
        assertEquals(listOf(day), parsed.days)
        assertEquals(pregnancies, parsed.pregnancies)
        assertEquals(contractions, parsed.contractionSessions)
        assertEquals(kicks, parsed.kickSessions)
        assertEquals("Renée", parsed.displayName)
        assertEquals(settings, parsed.settings)

        val wrong = BackupCrypto.decryptBackup(wrapped, "wrong horse")
        assertTrue(wrong.isFailure)
        assertFalse(wrong.exceptionOrNull()!!.message!!.contains("Renée"))
    }

    @Test
    fun nestedLockAndForeignPlaintextDoNotRestoreAsSolene() {
        val day = CycleDay(date = LocalDate.of(2024, 8, 1), bleeding = BleedingIntensity.LIGHT, note = "inner")
        val json = buildJsonExport(
            days = listOf(day),
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2024, 8, 2),
            appVersion = "1.0.0",
        )
        val inner = BackupCrypto.encryptBackup(json, "inner secret")
        val outer = BackupCrypto.encryptBackup(inner, "outer secret")
        assertTrue(readImportFile(outer) is IncomingFile.Encrypted)

        val peeled = BackupCrypto.decryptBackup(outer, "outer secret").getOrThrow()
        val stillLocked = readBackupFile(peeled)
        assertTrue(stillLocked is IncomingFile.Encrypted)
        val shown = state().withIncoming(stillLocked)
        assertTrue(shown.pendingEncryptedBackup!!.contains("soleneEncryptedBackup"))
        assertFalse(shown.unlockingBackup)
        assertNull(shown.pendingRestore)
        assertEquals("8000", shown.stepGoalInput)

        val plain = BackupCrypto.decryptBackup(peeled, "inner secret").getOrThrow()
        val ready = readBackupFile(plain) as IncomingFile.Solene
        assertEquals("inner", ready.backup.days.single().note)

        val foreign = BackupCrypto.decryptBackup(
            BackupCrypto.encryptBackup("""{"app":"Nope","cycles":[]}""", passphrase),
            passphrase,
        ).getOrThrow()
        val failed = readBackupFile(foreign) as IncomingFile.RestoreFailed
        assertEquals(R.string.settings_backup_not_solene, failed.messageRes)
        val cleared = state().withIncoming(failed)
        assertNull(cleared.pendingEncryptedBackup)
        assertFalse(cleared.unlockingBackup)
        assertEquals(ShownText(res = R.string.settings_backup_not_solene), cleared.restoreError)

        val junk = BackupCrypto.decryptBackup(BackupCrypto.encryptBackup("]", passphrase), passphrase).getOrThrow()
        assertEquals(
            R.string.settings_backup_not_json,
            (readBackupFile(junk) as IncomingFile.RestoreFailed).messageRes,
        )
    }

    @Test
    fun lockedFileIsNotParsedAsPlaintextEvenWhenDaysAreEmbedded() {
        val sneaky = """
            {"soleneEncryptedBackup":1,"app":"Solene","cycle_days":[
              {"date":"2024-01-01","bleeding":"heavy","note":"secret day"}
            ]}
        """.trimIndent()
        assertTrue(BackupCrypto.isEncryptedBackup(sneaky))
        assertEquals(
            BackupParseResult.Error(R.string.settings_backup_locked),
            parseJsonBackup(sneaky),
        )
        assertTrue(readImportFile(sneaky) is IncomingFile.Encrypted)
        val shown = state().withIncoming(readBackupFile(sneaky))
        assertEquals(sneaky, shown.pendingEncryptedBackup)
        assertNull(shown.pendingRestore)
        assertNull(shown.restoreError)
    }

    @Test
    fun bomPlainBackupStillParsesAndImportClearsAStaleLock() {
        val exported = buildJsonExport(
            days = listOf(CycleDay(date = LocalDate.of(2024, 1, 2), note = "plain")),
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2024, 1, 3),
            appVersion = "1.0.0",
        )
        val withBom = "\uFEFF$exported"
        assertFalse(BackupCrypto.isEncryptedBackup(withBom))
        val parsed = parseJsonBackup(withBom) as BackupParseResult.Success
        assertEquals("plain", parsed.days.single().note)

        val shown = state().withIncoming(readImportFile(withBom))
        assertNull(shown.pendingEncryptedBackup)
        assertFalse(shown.unlockingBackup)
        assertEquals("plain", shown.pendingRestore?.days?.single()?.note)
        assertEquals("8000", shown.stepGoalInput)

        val flo = """{"operational_data":{"cycles":[{"period_start_date":"2024-01-01","period_end_date":"2024-01-02"}]}}"""
        val imported = state().withIncoming(readImportFile(flo))
        assertEquals("Flo", imported.pendingAppImport?.source)
        assertNull(imported.pendingEncryptedBackup)
        assertNull(imported.pendingRestore)
        assertNull(imported.appImportMessage)

        val clue = """[{"type":"period","date":"2024-01-01","value":{"option":"heavy"}}]"""
        assertEquals("Clue", (state().withIncoming(readImportFile(clue)).pendingAppImport)?.source)
        val drip = "date,bleeding.value,temperature.value\n2024-01-01,2,36.5\n"
        assertEquals("drip", (readImportFile(drip) as IncomingFile.FromApp).import.source)

        assertEquals(
            R.string.settings_import_unknown,
            (readImportFile("hello") as IncomingFile.Notice).messageRes,
        )
        assertEquals(
            R.string.settings_backup_not_solene,
            (readBackupFile(flo) as IncomingFile.RestoreFailed).messageRes,
        )
    }

    @Test
    fun hostileInputsDoNotThrow() {
        val samples = listOf(
            "",
            "\uFEFF",
            "\uFEFF\r\n",
            "{",
            "\uFEFF{",
            "[]",
            "null",
            "date,notes\n\"unterminated",
            ",,,\n\n",
            "date,period,symptoms\nnot-a-date,yes,cramps\n",
            """{"operational_data":{"cycles":[{"period_start_date":"+999999999-12-31","period_end_date":"+999999999-12-31"}]}}""",
            """{"operational_data":{"temperature":[{"date":"2024-01-01","value":"NaN"},{"date":"2024-01-01","value":null}]}}""",
            """{"operational_data":{"cycles":[null,1,"x",{"period_start_date":5}],"symptoms":[1,"x",null]}}""",
            """{"soleneEncryptedBackup":1,"iterations":0,"kdf":"nope"}""",
            """{"soleneEncryptedBackup":"1","app":"Solene","cycle_days":[]}""",
            """{"soleneEncryptedBackup":2,"ciphertext":"aaaa"}""",
        )
        samples.forEach { sample ->
            FloImport.parse(sample)
            parseOtherAppExport(sample)
            BackupCrypto.isEncryptedBackup(sample)
            BackupCrypto.decryptBackup(sample, "x")
            BackupCrypto.decryptBackup(sample, "")
            parseJsonBackup(sample)
            readBackupFile(sample)
            readImportFile(sample)
        }
    }
}
