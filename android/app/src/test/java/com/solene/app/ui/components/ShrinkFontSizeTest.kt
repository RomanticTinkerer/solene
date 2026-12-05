package com.solene.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShrinkFontSizeTest {

    @Test
    fun stepsDownByTenPercent() {
        assertEquals(64.8f, shrinkFontSize(72f, 8f), 0.001f)
    }

    @Test
    fun neverGoesBelowTheFloor() {
        assertEquals(12f, shrinkFontSize(12.5f, 12f), 0.001f)
        assertEquals(12f, shrinkFontSize(12f, 12f), 0.001f)
    }

    @Test
    fun reachesTheFloorInAFewSteps() {
        var size = 72f
        var steps = 0
        while (size > 8f) {
            size = shrinkFontSize(size, 8f)
            steps++
        }
        assertEquals(8f, size, 0.001f)
        assertTrue("took $steps steps", steps in 1..25)
    }
}
