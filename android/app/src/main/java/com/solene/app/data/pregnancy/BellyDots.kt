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
 * A dot cloud of a torso whose belly grows with the pregnancy week.
 * x is left/right, y is up, z points forward out of the belly. The torso is about 1 unit tall.
 */
object BellyDots {
    const val MIN_WEEK = 6
    const val MAX_WEEK = 40

    private const val RINGS = 56
    private const val POINTS_PER_RING = 44

    // Abdomen centre sits in front of the lower belly.
    private const val ABDOMEN_Y = -0.2f
    private const val ABDOMEN_Z = 0.1f
    private const val ABDOMEN_WIDTH = 0.2f
    private const val ABDOMEN_HEIGHT = 0.2f
    private const val ABDOMEN_DEPTH = 0.15f
    private const val MAX_FORWARD = 0.28f
    private const val SAG = 0.05f
    private const val SIDE_EXPANSION = 0.35f

    // Silhouette from hips (0) to shoulder line (1): half width, front depth, back depth.
    private val profile = arrayOf(
        floatArrayOf(0.00f, 0.30f, 0.15f, 0.16f),
        floatArrayOf(0.12f, 0.33f, 0.16f, 0.18f),
        floatArrayOf(0.30f, 0.29f, 0.16f, 0.15f),
        floatArrayOf(0.45f, 0.23f, 0.14f, 0.13f),
        floatArrayOf(0.60f, 0.25f, 0.15f, 0.13f),
        floatArrayOf(0.72f, 0.27f, 0.15f, 0.13f),
        floatArrayOf(0.84f, 0.28f, 0.13f, 0.12f),
        floatArrayOf(0.94f, 0.34f, 0.11f, 0.11f),
        floatArrayOf(1.00f, 0.30f, 0.09f, 0.09f),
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
            val y0 = (t - 0.5f) * heightScale
            // Every other ring is shifted half a step so the dots sit in a staggered grid.
            val offset = if (ring % 2 == 0) 0f else 0.5f
            for (p in 0 until POINTS_PER_RING) {
                val angle = 2f * PI.toFloat() * (p + offset) / POINTS_PER_RING
                val c = cos(angle)
                val s = sin(angle)
                val x0 = halfWidth * widthScale * c
                var z0 = (if (s > 0f) frontDepth else backDepth) * bodyScale * s
                if (s > 0f) z0 += bust(x0 / widthScale, t) * bodyScale

                var x = x0
                var y = y0
                var z = z0
                if (z0 > 0f) {
                    val dy = (y0 - ABDOMEN_Y * heightScale) / ABDOMEN_HEIGHT
                    val dz = (z0 - ABDOMEN_Z) / ABDOMEN_DEPTH
                    val dx = x0 / aw
                    // Fades in over the first few cm in front, so the sides don't tear and the back never moves.
                    val front = (z0 / 0.06f).coerceAtMost(1f)
                    val mask = exp(-dx * dx - dy * dy - dz * dz) * front * front * (3f - 2f * front)
                    z += g * MAX_FORWARD * mask
                    y -= g * g * SAG * mask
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

    private fun bust(x: Float, t: Float): Float {
        val dt = (t - 0.7f) / 0.07f
        val left = (x + 0.11f) / 0.08f
        val right = (x - 0.11f) / 0.08f
        return 0.045f * exp(-dt * dt) * (exp(-left * left) + exp(-right * right))
    }

    /** Stable hash noise in -1..1. */
    private fun noise(x: Float, y: Float, z: Float): Float {
        val v = sin(x * 12.9898f + y * 78.233f + z * 37.719f) * 43758.547f
        return (v - floor(v)) * 2f - 1f
    }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
}
