package com.solene.app.data.pregnancy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sign
import kotlin.math.sin

/** Scales torso and belly width. A visual choice only, never a measurement. */
enum class BodyFrame(val label: String, val widthScale: Float) {
    NARROW("Narrow", 0.9f),
    AVERAGE("Average", 1f),
    BROAD("Broad", 1.1f),
}

data class BodyParams(
    val heightCm: Int? = null,
    val weightKg: Float? = null,
    val frame: BodyFrame = BodyFrame.AVERAGE,
)

/**
 * A dot cloud from just above the bust down to the lower abdomen whose belly grows with the week.
 * x is left/right, y is up, z points forward out of the belly. The figure spans 1 unit vertically.
 */
object BellyDots {
    const val MIN_WEEK = 6
    const val MAX_WEEK = 40
    const val MIN_Y = -0.5f
    const val MAX_Y = 0.5f

    private const val RINGS = 50
    private const val POINTS_PER_RING = 52
    private const val EDGE_FADE_RINGS = 4

    // Abdomen centre sits low on the front of the belly, with room to round back in before the bottom edge.
    private const val ABDOMEN_Y = -0.15f
    private const val ABDOMEN_Z = 0.18f
    private const val ABDOMEN_WIDTH = 0.25f
    private const val ABDOMEN_HEIGHT = 0.22f
    private const val ABDOMEN_DEPTH = 0.16f
    private const val MAX_FORWARD = 0.35f
    private const val SAG = 0.065f
    private const val SIDE_EXPANSION = 0.32f

    // Silhouette from lower abdomen (0, top of pubic area) to just above the bust (1):
    // t, half width, front depth, back depth.
    private val profile = arrayOf(
        floatArrayOf(0.00f, 0.315f, 0.150f, 0.175f),
        floatArrayOf(0.12f, 0.335f, 0.180f, 0.170f),
        floatArrayOf(0.28f, 0.310f, 0.180f, 0.150f),
        floatArrayOf(0.46f, 0.270f, 0.165f, 0.140f),
        floatArrayOf(0.62f, 0.305f, 0.170f, 0.160f),
        floatArrayOf(0.78f, 0.330f, 0.175f, 0.175f),
        floatArrayOf(0.91f, 0.335f, 0.150f, 0.170f),
        floatArrayOf(1.00f, 0.315f, 0.125f, 0.155f),
    )

    fun weekT(week: Float): Float = ((week - MIN_WEEK) / (MAX_WEEK - MIN_WEEK)).coerceIn(0f, 1f)

    fun growth(week: Float): Float = 1f / (1f + exp(-8f * (weekT(week) - 0.55f)))

    fun heightScale(heightCm: Int?): Float = ((heightCm ?: 165) / 165f).coerceIn(0.9f, 1.1f)

    /** 1 at BMI 22, a little wider or slimmer either side. 1 when height or weight is missing. */
    fun bmiVisualScale(heightCm: Int?, weightKg: Float?): Float {
        if (heightCm == null || weightKg == null || heightCm <= 0 || weightKg <= 0f) return 1f
        val meters = heightCm / 100f
        val bmi = weightKg / (meters * meters)
        return (1f + (bmi - 22f) * 0.025f).coerceIn(0.85f, 1.2f)
    }

    /** Softens the top and bottom cut rings so the cropped figure doesn't end on a hard edge. */
    fun edgeAlpha(pointIndex: Int): Float {
        val ring = pointIndex / POINTS_PER_RING
        val fromEdge = minOf(ring, RINGS - 1 - ring)
        if (fromEdge >= EDGE_FADE_RINGS) return 1f
        val f = (fromEdge + 0.5f) / EDGE_FADE_RINGS
        return f * f * (3f - 2f * f)
    }

    /** Packed x, y, z for every dot. Callers should cache it per week and params. */
    fun bellyPoints(week: Float, params: BodyParams): FloatArray {
        val heightScale = heightScale(params.heightCm)
        val bodyScale = bmiVisualScale(params.heightCm, params.weightKg)
        val widthScale = bodyScale * params.frame.widthScale
        val g = growth(week)
        val aw = ABDOMEN_WIDTH * params.frame.widthScale * bodyScale
        val out = FloatArray(RINGS * POINTS_PER_RING * 3)
        var i = 0
        for (ring in 0 until RINGS) {
            val t = ring / (RINGS - 1f)
            val (halfWidth, frontDepth, backDepth) = silhouette(t)
            val y0 = (MIN_Y + t * (MAX_Y - MIN_Y)) * heightScale
            // Taper deformation to zero at the bottom cut so the bump finishes inside the figure.
            val bottom = (t / 0.12f).coerceIn(0f, 1f)
            val bottomFade = bottom * bottom * (3f - 2f * bottom)
            // Every other ring is shifted half a step so the dots sit in a staggered grid.
            val offset = if (ring % 2 == 0) 0f else 0.5f
            for (p in 0 until POINTS_PER_RING) {
                val angle = 2f * PI.toFloat() * (p + offset) / POINTS_PER_RING
                val c = cos(angle)
                val s = sin(angle)
                val x0 = halfWidth * widthScale * c
                var z0 = (if (s > 0f) frontDepth else backDepth) * bodyScale * s
                if (s > 0f) z0 += bust(x0 / widthScale, t, s) * bodyScale

                var x = x0
                var y = y0
                var z = z0
                if (z0 > 0f) {
                    val dy = (y0 - ABDOMEN_Y * heightScale) / (ABDOMEN_HEIGHT * heightScale)
                    val dz = (z0 - ABDOMEN_Z * bodyScale) / (ABDOMEN_DEPTH * bodyScale)
                    val dx = x0 / aw
                    // Fades in over the first few cm in front, so the sides don't tear and the back never moves.
                    val front = (z0 / 0.06f).coerceAtMost(1f)
                    val mask = exp(-dx * dx - dy * dy - dz * dz) *
                        front * front * (3f - 2f * front) * bottomFade
                    z += g * MAX_FORWARD * bodyScale * mask
                    y -= g * g * SAG * heightScale * mask
                    x += sign(x0) * g * SIDE_EXPANSION * mask * abs(x0)
                    z += noise(x0 * 2f, y0 * 2f, z0 * 2f) * g * 0.01f * mask
                }
                out[i++] = x
                out[i++] = y
                out[i++] = z
            }
        }
        return out
    }

    private fun silhouette(t: Float): Triple<Float, Float, Float> {
        val upper = profile.indexOfFirst { it[0] >= t }.coerceAtLeast(1)
        val a = profile[upper - 1]
        val b = profile[upper]
        val f = ((t - a[0]) / (b[0] - a[0])).coerceIn(0f, 1f)
        val k = f * f * (3f - 2f * f)
        return Triple(lerp(a[1], b[1], k), lerp(a[2], b[2], k), lerp(a[3], b[3], k))
    }

    private fun bust(x: Float, t: Float, s: Float): Float {
        val verticalSpread = if (t >= 0.77f) 0.11f else 0.075f
        val dt = (t - 0.77f) / verticalSpread
        val left = (x + 0.13f) / 0.095f
        val right = (x - 0.13f) / 0.095f
        val front = (s / 0.35f).coerceIn(0f, 1f)
        val frontFade = front * front * (3f - 2f * front)
        return 0.10f * exp(-dt * dt) * (exp(-left * left) + exp(-right * right)) * frontFade
    }

    /** Stable hash noise in -1..1. */
    private fun noise(x: Float, y: Float, z: Float): Float {
        val v = sin(x * 12.9898f + y * 78.233f + z * 37.719f) * 43758.547f
        return (v - floor(v)) * 2f - 1f
    }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
}
