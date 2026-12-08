package com.solene.app.data.pregnancy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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
    fun everyPointIsOnTheFrontShell() {
        for (week in listOf(6f, 40f)) {
            val points = BellyDots.bellyPoints(week, params)
            for (i in points.indices step 3) {
                // Behind the side plane only the wrap round the sides is allowed, never the middle of the back.
                if (points[i + 2] < 0f) assertTrue("x=${points[i]} z=${points[i + 2]}", abs(points[i]) > 0.04f)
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
    fun termBumpIsRoundAtTheApexNotPeaked() {
        val term = BellyDots.bellyPoints(40f, params)
        val centre = (term.indices step 3).filter { term[it + 2] > 0f && term[it + 1] < 0.15f && abs(term[it]) < 0.03f }
        val apex = centre.maxBy { term[it + 2] }
        val near = centre.filter { abs(term[it + 1] - term[apex + 1]) <= 0.04f }.map { term[it + 2] }
        // Within 0.04 of its apex a round dome drops less than 0.015. A cone drops about 0.02 or more.
        assertTrue("apex spread ${near.max() - near.min()}", near.max() - near.min() < 0.015f)
    }

    @Test
    fun bustIsRoundAtTheApexNotPeaked() {
        for (week in listOf(6f, 40f)) {
            val points = BellyDots.bellyPoints(week, params)
            // Front points in the column through the right side of the bust, which is centred at x = 0.13.
            val column = (points.indices step 3).filter {
                points[it + 2] > 0f && points[it + 1] > 0.15f && abs(points[it] - 0.13f) < 0.03f
            }
            val apex = column.maxBy { points[it + 2] }
            val near = column.filter { abs(points[it + 1] - points[apex + 1]) <= 0.035f }.map { points[it + 2] }
            // A round dome drops about 0.01 within 0.035 of its apex. The old peaked bust dropped 0.015 or more.
            assertTrue("week $week apex spread ${near.max() - near.min()}", near.max() - near.min() < 0.014f)
        }
    }

    @Test
    fun missingHeightOrWeightKeepsDefaultScale() {
        assertEquals(1f, BellyDots.bmiVisualScale(null, 60f), 0f)
        assertEquals(1f, BellyDots.bmiVisualScale(165, null), 0f)
    }
}
