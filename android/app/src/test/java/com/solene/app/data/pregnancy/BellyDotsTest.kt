package com.solene.app.data.pregnancy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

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
    fun torsoHasRoundedBackAndWideOvalProfile() {
        val perRing = BellyDots.POINTS_PER_RING
        for (week in listOf(6f, 20f, 40f)) {
            val points = BellyDots.bellyPoints(week, params)
            for (ring in 0 until BellyDots.RINGS) {
                var minZ = Float.POSITIVE_INFINITY
                var maxZ = Float.NEGATIVE_INFINITY
                var minX = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                for (p in 0 until perRing) {
                    val idx = (ring * perRing + p) * 3
                    val x = points[idx]
                    val z = points[idx + 2]
                    if (z < minZ) minZ = z
                    if (z > maxZ) maxZ = z
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
                assertTrue("week $week ring $ring flat back minZ=$minZ", minZ < -0.14f)
                if (week == 6f) {
                    assertTrue("ring $ring wider than deep", maxX - minX > maxZ - minZ)
                }
            }
        }
    }

    @Test
    fun closedRingsNeverFoldOrSelfIntersect() {
        val perRing = BellyDots.POINTS_PER_RING
        val twoPi = (2.0 * PI).toFloat()
        for (week in listOf(6f, 20f, 40f)) {
            val points = BellyDots.bellyPoints(week, params)
            for (ring in 0 until BellyDots.RINGS) {
                var sumX = 0f
                var sumZ = 0f
                for (p in 0 until perRing) {
                    val idx = (ring * perRing + p) * 3
                    sumX += points[idx]
                    sumZ += points[idx + 2]
                }
                val cx = sumX / perRing
                val cz = sumZ / perRing
                for (p in 0 until perRing) {
                    val a = (ring * perRing + p) * 3
                    val b = (ring * perRing + (p + 1) % perRing) * 3
                    val angA = atan2(points[a + 2] - cz, points[a] - cx)
                    val angB = atan2(points[b + 2] - cz, points[b] - cx)
                    var diff = (angB - angA) % twoPi
                    if (diff < -PI.toFloat()) diff += twoPi
                    if (diff > PI.toFloat()) diff -= twoPi
                    assertTrue("week $week ring $ring column $p folded: diff=$diff", diff > 0f)
                }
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
