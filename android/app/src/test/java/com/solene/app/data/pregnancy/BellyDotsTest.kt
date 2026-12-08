package com.solene.app.data.pregnancy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BellyDotsTest {

    private val params = BodyParams()

    // Belly region sits below the bust so we measure belly growth rather than bust depth.
    private fun maxBellyZ(points: FloatArray): Float {
        var max = Float.NEGATIVE_INFINITY
        for (i in points.indices step 3) {
            if (points[i + 1] < 0.15f && points[i + 2] > max) max = points[i + 2]
        }
        return max
    }

    @Test
    fun growthIsTinyEarlyAndNearlyFullAtTerm() {
        assertTrue(BellyDots.growth(6f) < 0.05f)
        assertTrue(BellyDots.growth(40f) > 0.9f)
    }

    @Test
    fun bellyOnlyGrowsForwardAcrossWeeks() {
        val depths = listOf(6f, 20f, 32f, 40f).map { maxBellyZ(BellyDots.bellyPoints(it, params)) }
        depths.zipWithNext().forEach { (earlier, later) -> assertTrue("$earlier then $later", later >= earlier) }
    }

    @Test
    fun backPointsNeverMove() {
        val early = BellyDots.bellyPoints(6f, params)
        val term = BellyDots.bellyPoints(40f, params)
        for (i in early.indices step 3) {
            if (early[i + 2] <= 0f) {
                assertEquals(early[i], term[i], 0f)
                assertEquals(early[i + 1], term[i + 1], 0f)
                assertEquals(early[i + 2], term[i + 2], 0f)
            }
        }
    }

    @Test
    fun allPointsStayWithinCropBoundsAtTerm() {
        val term = BellyDots.bellyPoints(40f, params)
        val scale = BellyDots.heightScale(params.heightCm)
        val minY = BellyDots.MIN_Y * scale
        val maxY = BellyDots.MAX_Y * scale
        for (i in term.indices step 3) {
            val y = term[i + 1]
            assertTrue("y=$y outside $minY..$maxY", y in minY..maxY)
        }
    }

    @Test
    fun missingHeightOrWeightKeepsDefaultScale() {
        assertEquals(1f, BellyDots.bmiVisualScale(null, 60f), 0f)
        assertEquals(1f, BellyDots.bmiVisualScale(165, null), 0f)
    }
}
