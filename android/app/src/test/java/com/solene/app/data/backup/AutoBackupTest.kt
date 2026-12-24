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

    private fun saved(vararg days: Int) = days.mapIndexed { i, count -> SavedBackup("content://folder/document/$i", count) }

    @Test
    fun `the newest five stay`() {
        val files = saved(10, 11, 12, 13, 14, 15, 16)
        assertEquals(files.take(2), oldBackups(files))
        assertEquals(emptyList<SavedBackup>(), oldBackups(files.takeLast(5)))
    }

    @Test
    fun `backups made after her days got lost don't push out the last good one`() {
        val files = saved(298, 299, 300, 1, 2, 3, 4, 5, 6)
        assertEquals(listOf(files[0], files[1], files[3]), oldBackups(files))
    }

    @Test
    fun `a newer file with as many days takes the place of the fullest`() {
        val files = saved(300, 1, 2, 300, 1, 2, 3)
        assertEquals(files.take(2), oldBackups(files))
    }

    @Test
    fun `the export date doesn't count as a change`() {
        fun json(date: String, days: String) = """{ "app": "Solene", "export_date": "$date", "days": [$days] }"""
        assertEquals(backupContentHash(json("2026-12-24", "1")), backupContentHash(json("2026-12-25", "1")))
        assertNotEquals(backupContentHash(json("2026-12-24", "1")), backupContentHash(json("2026-12-24", "1, 2")))
    }
}
