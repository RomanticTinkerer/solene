package com.solene.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AutoBackupTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val working = AutoBackupSettings(on = true, folder = "content://folder", checkedOn = today)

    @Test
    fun `daily is due the next day and weekly after seven`() {
        assertFalse(working.isDue(today))
        assertTrue(working.isDue(today.plusDays(1)))
        val weekly = working.copy(weekly = true)
        assertFalse(weekly.isDue(today.plusDays(6)))
        assertTrue(weekly.isDue(today.plusDays(7)))
    }

    @Test
    fun `due at once when new, after a failure and after the clock went back`() {
        assertTrue(working.copy(checkedOn = null).isDue(today))
        assertTrue(working.copy(weekly = true, lastProblem = AutoBackupProblem.SAVING).isDue(today))
        assertTrue(working.isDue(today.minusDays(30)))
        assertFalse(AutoBackupSettings().isDue(today))
    }

    @Test
    fun `on without a folder is a problem, off never is`() {
        assertEquals(AutoBackupProblem.FOLDER, AutoBackupSettings(on = true).problem)
        assertEquals(null, working.problem)
        assertEquals(null, working.copy(on = false, lastProblem = AutoBackupProblem.SAVING).problem)
    }

    @Test
    fun `only the oldest of our own files go`() {
        val ours = (18..23).map { autoBackupName(LocalDate.of(2026, 12, it)) }
        val hers = listOf(
            "solene-backup-2026-01-01.json", "solene-auto-2026-01-01 (1).json", "solene-auto-2026-01-01.json.bak", "notes.txt",
        )
        assertEquals(setOf("solene-auto-2026-12-18.json", "solene-auto-2026-12-19.json"), oldAutoBackups(ours.shuffled() + hers))
        assertEquals(emptySet<String>(), oldAutoBackups(ours.takeLast(4) + hers))
    }

    @Test
    fun `the export date doesn't count as a change`() {
        fun json(date: String, days: String) = """{ "app": "Solene", "export_date": "$date", "days": [$days] }"""
        assertEquals(backupContentHash(json("2026-12-24", "1")), backupContentHash(json("2026-12-25", "1")))
        assertNotEquals(backupContentHash(json("2026-12-24", "1")), backupContentHash(json("2026-12-24", "1, 2")))
    }
}
