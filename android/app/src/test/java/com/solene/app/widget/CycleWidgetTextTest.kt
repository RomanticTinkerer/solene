package com.solene.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CycleWidgetTextTest {

    private val sensitiveTerms = listOf("period", "cycle", "bleeding", "fertil")

    @Test
    fun discreetModeShowsNeutralTextEvenWithCycleData() {
        val text = buildCycleWidgetText(cycleDay = 14, daysUntilPeriod = 5, discreet = true)

        assertEquals("Solene", text.title)
        assertEquals("Tap to open", text.subtitle)
        val combined = "${text.title} ${text.subtitle}".lowercase()
        sensitiveTerms.forEach { term ->
            assertFalse("Unexpected sensitive term '$term' in '$combined'", term in combined)
        }
    }

    @Test
    fun noCycleDataShowsOpenSolenePrompt() {
        assertEquals(
            CycleWidgetText("Solene", "Open Solene to start"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Solene", "Open Solene to start"),
            buildCycleWidgetText(cycleDay = 0, daysUntilPeriod = 10, discreet = false),
        )
    }

    @Test
    fun nonDiscreetFormatsCycleDayAndPeriodEstimate() {
        assertEquals(
            CycleWidgetText("Day 12 of your cycle", "Period in 5 days"),
            buildCycleWidgetText(cycleDay = 12, daysUntilPeriod = 5, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 27 of your cycle", "Period tomorrow"),
            buildCycleWidgetText(cycleDay = 27, daysUntilPeriod = 1, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 28 of your cycle", "Period expected today"),
            buildCycleWidgetText(cycleDay = 28, daysUntilPeriod = 0, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 31 of your cycle", "Period may be late"),
            buildCycleWidgetText(cycleDay = 31, daysUntilPeriod = -3, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 4 of your cycle", "Tap to open"),
            buildCycleWidgetText(cycleDay = 4, daysUntilPeriod = null, discreet = false),
        )
    }

    @Test
    fun pregnancyShowsPregnancyModeUnlessDiscreet() {
        assertEquals(
            CycleWidgetText("Solene", "Pregnancy mode"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false, pregnant = true),
        )
        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = true, pregnant = true),
        )
    }
}
