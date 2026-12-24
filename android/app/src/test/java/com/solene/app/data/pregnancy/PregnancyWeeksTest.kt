package com.solene.app.data.pregnancy

import com.solene.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PregnancyWeeksTest {

    private val stringsFile: File by lazy {
        listOf(
            File("src/main/res/values/strings_content.xml"),
            File("android/app/src/main/res/values/strings_content.xml"),
        ).firstOrNull(File::isFile)
            ?: error("Could not find strings_content.xml")
    }

    @Test
    fun guideCoversWeeks4To42WithResourceIds() {
        val guide = PregnancyWeeks.guide()

        assertTrue(guide.sources.any { "nhs.uk" in it })
        assertTrue(guide.sources.any { "acog.org" in it })
        assertEquals((4..42).toList(), guide.weeks.map { it.week })
        guide.weeks.forEach { entry ->
            assertTrue(entry.size != 0)
            assertTrue(entry.baby != 0)
            assertTrue(entry.you != 0)
        }
        assertEquals(R.string.week_14_size, guide.entryForWeek(14).size)
        assertEquals(R.string.week_42_tip, guide.entryForWeek(42).tip)
        assertEquals(null, guide.entryForWeek(4).tip)
    }

    @Test
    fun englishCopyKeepsTheOldWordingAndHasNoDashes() {
        val raw = stringsFile.readText()
        assertTrue(raw.contains("about the size of a lemon, around 8.5\\u00A0cm"))
        assertTrue(raw.contains("Talk with your midwife or doctor about inducing labour and extra monitoring."))
        assertFalse("Found em dash", '\u2014' in raw)
        assertFalse("Found en dash", '\u2013' in raw)
    }

    @Test
    fun entryForWeekClampsBelow4AndAbove42() {
        val guide = PregnancyWeeks.guide()

        assertEquals(4, guide.entryForWeek(-1).week)
        assertEquals(4, guide.entryForWeek(0).week)
        assertEquals(4, guide.entryForWeek(3).week)
        assertEquals(14, guide.entryForWeek(14).week)
        assertEquals(42, guide.entryForWeek(42).week)
        assertEquals(42, guide.entryForWeek(45).week)
    }
}
