package com.solene.app.data.datastore

import com.solene.app.ui.settings.BackupParseResult
import com.solene.app.ui.settings.buildJsonExport
import com.solene.app.ui.settings.parseJsonBackup
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ProfileNameAndPhotoTest {
    @Test
    fun `names are trimmed, folded and capped without splitting an emoji`() {
        assertEquals("Anna Lee", cleanDisplayName("  Anna \n  Lee "))
        assertNull(cleanDisplayName("   "))
        assertNull(cleanDisplayName(null))
        assertEquals(DISPLAY_NAME_MAX, cleanDisplayName("a".repeat(100))!!.length)
        val emojiAtEdge = "a".repeat(DISPLAY_NAME_MAX - 1) + "🌸"
        assertEquals("a".repeat(DISPLAY_NAME_MAX - 1), capDisplayName(emojiAtEdge))
    }

    @Test
    fun `sample size keeps the long side at or above the target`() {
        assertEquals(1, photoSampleSize(400, 512))
        assertEquals(1, photoSampleSize(1000, 512))
        assertEquals(2, photoSampleSize(1024, 512))
        assertEquals(4, photoSampleSize(4032, 512))
        assertEquals(8, photoSampleSize(4096, 512))
    }

    @Test
    fun `display name survives a json backup round trip`() {
        val day = CycleDay(date = LocalDate.of(2026, 1, 1), bleeding = BleedingIntensity.MEDIUM)
        val json = buildJsonExport(listOf(day), emptyList(), day.date, "test", displayName = "Anna")
        assertEquals("Anna", (parseJsonBackup(json) as BackupParseResult.Success).displayName)
    }
}
