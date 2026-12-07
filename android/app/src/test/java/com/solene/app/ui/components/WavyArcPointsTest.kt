package com.solene.app.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class WavyArcPointsTest {
    private val center = Offset(100f, 100f)
    private val waves = 16
    private val minSweep = 360f / waves

    private fun points(progress: Float, phase: Float = 0f) =
        wavyArcPoints(center, radius = 80f, amplitude = 4f, progress = progress, phase = phase, waves = waves, minSweepDegrees = minSweep)

    /** Clockwise angle from 12 o'clock, in degrees 0..360. */
    private fun sweepOf(p: Offset): Float {
        val deg = Math.toDegrees(atan2((p.x - center.x).toDouble(), (center.y - p.y).toDouble())).toFloat()
        return if (deg < 0f) deg + 360f else deg
    }

    @Test
    fun zeroOrInvalidProgressDrawsNoArc() {
        assertTrue(points(0f).isEmpty())
        assertTrue(points(-0.1f).isEmpty())
        assertTrue(points(Float.NaN).isEmpty())
    }

    @Test
    fun shortArcGetsAtLeastOneWavelength() {
        val end = points(0.03f).last()
        assertEquals(minSweep, sweepOf(end), 0.01f)
    }

    @Test
    fun fullProgressGoesAllTheWayRound() {
        val pts = points(1f)
        // Last point lands back at 12 o'clock, on the start point (whole number of waves, no seam).
        assertEquals(pts.first().x, pts.last().x, 0.01f)
        assertEquals(pts.first().y, pts.last().y, 0.01f)
        assertEquals(359f, sweepOf(pts[pts.size - 2]), 0.01f)
    }

    @Test
    fun startsAtTwelveOClock() {
        for (phase in listOf(0f, 1f, 2.5f)) {
            val start = points(0.5f, phase).first()
            assertEquals(center.x, start.x, 0.001f)
            assertTrue(start.y < center.y)
        }
    }

    @Test
    fun staysWithinTheRingBand() {
        for (progress in listOf(0f, 0.03f, 0.5f, 1f)) for (phase in listOf(0f, 0.7f, 3f)) {
            for (p in points(progress, phase)) {
                val r = hypot(p.x - center.x, p.y - center.y)
                assertTrue("r=$r", r in 75.99f..84.01f)
            }
        }
    }
}
