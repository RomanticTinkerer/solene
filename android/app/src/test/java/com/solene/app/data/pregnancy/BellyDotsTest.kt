package com.solene.app.data.pregnancy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BellyDotsTest {

    private val params = BodyParams()

    private fun maxZ(points: FloatArray) = (2 until points.size step 3).maxOf { points[it] }

    @Test
    fun growthIsTinyEarlyAndNearlyFullAtTerm() {
        assertTrue(BellyDots.growth(6f) < 0.05f)
        assertTrue(BellyDots.growth(40f) > 0.9f)
    }

    @Test
    fun bellyOnlyGrowsForwardAcrossWeeks() {
        val depths = listOf(6f, 20f, 32f, 40f).map { maxZ(BellyDots.bellyPoints(it, params)) }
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
    fun missingHeightOrWeightKeepsDefaultScale() {
        assertEquals(1f, BellyDots.bmiVisualScale(null, 60f), 0f)
        assertEquals(1f, BellyDots.bmiVisualScale(165, null), 0f)
    }
}
