package com.solene.app.data.pregnancy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PregnancyWeeksTest {

    private val weeksFile: File by lazy {
        listOf(
            File("src/main/assets/pregnancy/weeks.json"),
            File("android/app/src/main/assets/pregnancy/weeks.json"),
        ).firstOrNull(File::isFile)
            ?: error("Could not find src/main/assets/pregnancy/weeks.json")
    }

    private fun loadBundledGuide(): PregnancyWeekGuide =
        PregnancyWeeks.parse(weeksFile.readText())

    @Test
    fun bundledAssetParsesAllWeeks4To42WithRequiredFieldsAndSources() {
        val guide = loadBundledGuide()

        assertTrue("Expected sources to be listed", guide.sources.isNotEmpty())
        assertTrue(guide.sources.any { "nhs.uk" in it })
        assertTrue(guide.sources.any { "acog.org" in it })
        assertEquals((4..42).toList(), guide.weeks.map { it.week })

        for (entry in guide.weeks) {
            assertTrue("Week ${entry.week} size blank", entry.size.isNotBlank())
            assertTrue("Week ${entry.week} size should include cm", "cm" in entry.size)
            assertTrue("Week ${entry.week} baby blank", entry.baby.isNotBlank())
            assertTrue("Week ${entry.week} you blank", entry.you.isNotBlank())
            entry.tip?.let { assertTrue("Week ${entry.week} tip blank", it.isNotBlank()) }
        }

        val week42 = guide.entryForWeek(42)
        assertTrue(
            "Week 42 should mention induction talk",
            week42.tip?.contains("induc", ignoreCase = true) == true,
        )
    }

    @Test
    fun bundledAssetContainsNoEmDashesOrEnDashes() {
        val raw = weeksFile.readText()
        assertFalse("Found em dash in weeks.json", '\u2014' in raw)
        assertFalse("Found en dash in weeks.json", '\u2013' in raw)
    }

    @Test
    fun entryForWeekClampsBelow4AndAbove42AndEarlyNoteAppliesBeforeWeek4() {
        val guide = loadBundledGuide()

        assertEquals(4, guide.entryForWeek(-1).week)
        assertEquals(4, guide.entryForWeek(0).week)
        assertEquals(4, guide.entryForWeek(3).week)
        assertEquals(14, guide.entryForWeek(14).week)
        assertEquals("about the size of a lemon, around 8.5 cm", guide.entryForWeek(14).size)
        assertEquals(42, guide.entryForWeek(42).week)
        assertEquals(42, guide.entryForWeek(45).week)

        assertEquals(
            "Your pregnancy is counted from the first day of your last period.",
            guide.earlyNoteForWeek(1),
        )
        assertEquals(
            "Your pregnancy is counted from the first day of your last period.",
            guide.earlyNoteForWeek(3),
        )
        assertNull(guide.earlyNoteForWeek(4))
        assertNull(guide.earlyNoteForWeek(20))
    }
}
