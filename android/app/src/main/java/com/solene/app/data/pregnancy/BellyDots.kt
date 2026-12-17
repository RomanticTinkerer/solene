package com.solene.app.data.pregnancy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Scales torso and belly width. A visual choice only, never a measurement. */
enum class BodyFrame(val label: Int, val widthScale: Float) {
    NARROW(com.solene.app.R.string.frame_narrow, 0.9f),
    AVERAGE(com.solene.app.R.string.frame_average, 1f),
    BROAD(com.solene.app.R.string.frame_broad, 1.1f),
}

data class BodyParams(
    val heightCm: Int? = null,
    val weightKg: Float? = null,
    val frame: BodyFrame = BodyFrame.AVERAGE,
)

/**
 * A closed dot torso from just above the bust down to the lower abdomen, whose belly grows with
 * the week. x is left/right, y is up, z points forward out of the belly. The figure spans 1 unit
 * vertically.
 */
object BellyDots {
    private const val HALF_PI = (PI / 2).toFloat()
    private const val TWO_PI = (2.0 * PI).toFloat()
    const val MIN_WEEK = 6
    const val MAX_WEEK = 40
    const val MIN_Y = -0.5f
    const val MAX_Y = 0.5f

    const val RINGS = 52
    const val POINTS_PER_RING = 64
    private const val NORMAL_SPAN = 3
    private const val EDGE_FADE_RINGS = 7
    private const val ARC_SAMPLES = 160
    private const val PROFILE_SAMPLES = 160
    private const val ROW_BLEND = 0.78f
    private const val ROW_Z_WEIGHT = 0.32f

    // The bump sits low and forward, growing mostly forward and gently down across the weeks.
    // Its vertical profile is an ellipse up to DOME_TANGENT_U and continues along its tangent so
    // smoothMax forms soft concave fillets at both the under-bust and the pubic crease.
    private const val DOME_Y = -0.125f
    private const val DOME_SAG = 0.025f
    private const val DOME_Z_START = -0.04f
    private const val DOME_Z_END = 0.025f
    private const val DOME_RY_UP_START = 0.170f
    private const val DOME_RY_UP_END = 0.245f
    private const val DOME_RY_DOWN_START = 0.165f
    private const val DOME_RY_DOWN_END = 0.250f
    private const val DOME_RZ_START = 0.220f
    private const val DOME_RZ_END = 0.410f
    private const val DOME_TANGENT_U = 0.82f
    private const val DOME_BLEND_UP = 0.155f
    private const val DOME_BLEND_DOWN = 0.092f

    // Smooth-ReLU angular sweep broadened into a round circular front arc.
    private const val BUMP_ANG_EPS = 0.22f
    private const val BUMP_BROADEN = 0.25f
    private const val BUMP_TOP_NARROW = 0.05f
    private const val FLANK_WIDEN = 0.052f
    private const val LUMBAR_SHIFT = 0.014f

    private val POS_MIN = 0.5f * (-1f + hypot(-1f, BUMP_ANG_EPS))
    private val POS_MAX = 0.5f * (1f + hypot(1f, BUMP_ANG_EPS))

    // Bust: one soft, rounded dome per side sitting above the belly's reach so it stays steady.
    private const val BUST_X = 0.132f
    private const val BUST_Y = 0.242f
    private const val BUST_Z = -0.075f
    private const val BUST_RX = 0.156f
    private const val BUST_RY_UP = 0.196f
    private const val BUST_RY_DOWN = 0.118f
    private const val BUST_RZ = 0.308f
    private const val BUST_BLEND = 0.118f

    // Torso silhouette from lower pelvis (0, pubic level) to just above the bust (1):
    // t, half width, front z, back z. The front and back z values encode the spine's S-curve:
    // upper back curves out, small of the back curves in, upper hips curve out below.
    private val profile = arrayOf(
        floatArrayOf(0.00f, 0.324f, 0.130f, -0.208f),
        floatArrayOf(0.11f, 0.354f, 0.165f, -0.226f),
        floatArrayOf(0.23f, 0.334f, 0.180f, -0.198f),
        floatArrayOf(0.36f, 0.288f, 0.178f, -0.168f),
        floatArrayOf(0.49f, 0.272f, 0.175f, -0.178f),
        floatArrayOf(0.62f, 0.294f, 0.180f, -0.204f),
        floatArrayOf(0.76f, 0.308f, 0.178f, -0.220f),
        floatArrayOf(0.89f, 0.302f, 0.158f, -0.212f),
        floatArrayOf(1.00f, 0.290f, 0.132f, -0.192f),
    )

    fun weekT(week: Float): Float = ((week - MIN_WEEK) / (MAX_WEEK - MIN_WEEK)).coerceIn(0f, 1f)

    fun growth(week: Float): Float = 1f / (1f + exp(-6.5f * (weekT(week) - 0.5f)))

    fun heightScale(heightCm: Int?): Float = ((heightCm ?: 165) / 165f).coerceIn(0.9f, 1.1f)

    /** 1 at BMI 22, a little wider or slimmer either side. 1 when height or weight is missing. */
    fun bmiVisualScale(heightCm: Int?, weightKg: Float?): Float {
        if (heightCm == null || weightKg == null || heightCm <= 0 || weightKg <= 0f) return 1f
        val meters = heightCm / 100f
        val bmi = weightKg / (meters * meters)
        return (1f + (bmi - 22f) * 0.025f).coerceIn(0.85f, 1.2f)
    }

    /**
     * 1 for most dots, easing to 0 over the top and bottom cut rings so the figure dissolves
     * softly at both ends instead of stopping hard. Use it for dot size and alpha.
     */
    fun edgeFade(pointIndex: Int): Float {
        val ring = pointIndex / POINTS_PER_RING
        val fromRingEdge = minOf(ring, RINGS - 1 - ring)
        return smoothstep((fromRingEdge + 0.5f) / EDGE_FADE_RINGS)
    }

    /**
     * Packed outward normal (x, z) for every dot in [points], using wrapped neighbors a few steps
     * either side on the same closed ring. There's no tilt, so the y part never matters for which
     * way a dot faces.
     */
    fun shellNormals(points: FloatArray): FloatArray {
        val count = points.size / 3
        val out = FloatArray(count * 2)
        for (ring in 0 until RINGS) {
            val base = ring * POINTS_PER_RING
            for (p in 0 until POINTS_PER_RING) {
                val a = base + (p - NORMAL_SPAN + POINTS_PER_RING) % POINTS_PER_RING
                val b = base + (p + NORMAL_SPAN) % POINTS_PER_RING
                val tx = points[b * 3] - points[a * 3]
                val tz = points[b * 3 + 2] - points[a * 3 + 2]
                val length = hypot(tx, tz).takeIf { it > 0f } ?: 1f
                val i = base + p
                out[i * 2] = tz / length
                out[i * 2 + 1] = -tx / length
            }
        }
        return out
    }

    /** Packed x, y, z for every dot. Callers should cache it per week and params. */
    fun bellyPoints(week: Float, params: BodyParams): FloatArray {
        val heightScale = heightScale(params.heightCm)
        val bodyScale = bmiVisualScale(params.heightCm, params.weightKg)
        val widthScale = bodyScale * params.frame.widthScale
        val g = growth(week)
        val cy = (DOME_Y - DOME_SAG * g * g) * heightScale
        val cz = lerp(DOME_Z_START, DOME_Z_END, g) * bodyScale
        val ryUp = lerp(DOME_RY_UP_START, DOME_RY_UP_END, g) * heightScale
        val ryDown = lerp(DOME_RY_DOWN_START, DOME_RY_DOWN_END, g) * heightScale
        val rz = lerp(DOME_RZ_START, DOME_RZ_END, g) * bodyScale
        val blendUp = DOME_BLEND_UP * bodyScale
        val blendDown = DOME_BLEND_DOWN * bodyScale
        val minY = MIN_Y * heightScale
        val maxY = MAX_Y * heightScale
        val hit = FloatArray(2)

        fun breast(z: Float, x: Float, y: Float, side: Float): Float {
            val dx = (x - side * BUST_X * widthScale) / (BUST_RX * widthScale)
            val rel = y - BUST_Y * heightScale
            val dy = rel / ((if (rel >= 0f) BUST_RY_UP else BUST_RY_DOWN) * heightScale)
            val q = 1f - dx * dx - dy * dy
            val domeZ = if (q > 0f) (BUST_Z + BUST_RZ * sqrt(q)) * bodyScale else BUST_Z * bodyScale
            return smoothMax(z, domeZ, BUST_BLEND * bodyScale)
        }

        // Closed oval torso point at this angle and height, with the belly and bust fused into
        // the front and smoothly tapering off around the flanks.
        fun surface(angle: Float, y: Float) {
            val t = ((y / heightScale - MIN_Y) / (MAX_Y - MIN_Y)).coerceIn(0f, 1f)
            val (halfWidth, frontZRaw, backZRaw) = silhouette(t)
            val lumbarDelta = (t - 0.36f) / 0.14f
            val backZ = (backZRaw + LUMBAR_SHIFT * g * exp(-lumbarDelta * lumbarDelta)) * bodyScale
            val frontZ = frontZRaw * bodyScale
            val centerZ = 0.5f * (frontZ + backZ)
            val halfDepth = 0.5f * (frontZ - backZ)
            val s = sin(angle)
            val c = cos(angle)

            val dy = (y - cy) / (if (y >= cy) ryUp else ryDown)
            val domeFront = cz + rz * softEllipse(dy, DOME_TANGENT_U)
            val blend = lerp(blendDown, blendUp, smoothstep((dy + 0.5f) / 1f))
            val bump = max(smoothMax(frontZ, domeFront, blend) - frontZ, 0f)

            val waistDelta = (t - 0.38f) / 0.16f
            val waistBell = exp(-waistDelta * waistDelta)
            val widenMask = smoothstep((s + 0.45f) / 0.95f)
            val x = halfWidth * widthScale * (1f + g * FLANK_WIDEN * waistBell * widenMask) * c
            val base = centerZ + halfDepth * s

            val above = max(dy, 0f)
            val fw = frontWave(s)
            val angPower = 1f + BUMP_TOP_NARROW * above * above
            var z = base + bump * (if (fw > 0f) fw.pow(angPower) else 0f)

            val bustMask = smoothstep((s - 0.05f) / 0.55f)
            if (bustMask > 0f) {
                val zb = breast(breast(z, x, y, 1f), x, y, -1f)
                z += (zb - z) * bustMask
            }
            hit[0] = x
            hit[1] = z
        }

        fun profileY(j: Int) = (MIN_Y + (MAX_Y - MIN_Y) * j / PROFILE_SAMPLES) * heightScale

        // Re-space front rows softly along the front centre line so slopes stay filled without
        // bunching dots into a horizontal band under the bust.
        val profileLength = FloatArray(PROFILE_SAMPLES + 1)
        surface(HALF_PI, profileY(0))
        var previousZ = hit[1]
        for (j in 1..PROFILE_SAMPLES) {
            surface(HALF_PI, profileY(j))
            val z = hit[1]
            profileLength[j] = profileLength[j - 1] + hypot(profileY(j) - profileY(j - 1), ROW_Z_WEIGHT * (z - previousZ))
            previousZ = z
        }

        val arcX = FloatArray(ARC_SAMPLES + 1)
        val arcY = FloatArray(ARC_SAMPLES + 1)
        val arcZ = FloatArray(ARC_SAMPLES + 1)
        val arcLength = FloatArray(ARC_SAMPLES + 1)
        val out = FloatArray(RINGS * POINTS_PER_RING * 3)
        var i = 0
        var row = 0
        for (ring in 0 until RINGS) {
            val t = ring / (RINGS - 1f)
            val y = (MIN_Y + t * (MAX_Y - MIN_Y)) * heightScale
            val rowTarget = t * profileLength[PROFILE_SAMPLES]
            row = segment(profileLength, rowTarget, row)
            val rowY = lerp(profileY(row), profileY(row + 1), fraction(profileLength, row, rowTarget))

            // Sample the closed ring from the back centre line all the way round, then space dots
            // evenly by arc length. Row height eases back to the ring's own height toward the sides.
            for (j in 0..ARC_SAMPLES) {
                val angle = -HALF_PI + TWO_PI * j / ARC_SAMPLES
                val frontY = y + (rowY - y) * smoothstep(sin(angle) / ROW_BLEND)
                surface(angle, frontY)
                arcX[j] = hit[0]
                arcY[j] = frontY
                arcZ[j] = hit[1]
                if (j > 0) {
                    val dx = arcX[j] - arcX[j - 1]
                    val dy = arcY[j] - arcY[j - 1]
                    val dz = arcZ[j] - arcZ[j - 1]
                    arcLength[j] = arcLength[j - 1] + sqrt(dx * dx + dy * dy + dz * dz)
                }
            }

            // Every other ring is shifted half a step so the dots sit in a staggered grid.
            val offset = if (ring % 2 == 0) 0.25f else 0.75f
            var arc = 0
            for (p in 0 until POINTS_PER_RING) {
                val target = (p + offset) / POINTS_PER_RING * arcLength[ARC_SAMPLES]
                arc = segment(arcLength, target, arc)
                val u = fraction(arcLength, arc, target)
                out[i++] = lerp(arcX[arc], arcX[arc + 1], u)
                out[i++] = lerp(arcY[arc], arcY[arc + 1], u).coerceIn(minY, maxY)
                out[i++] = lerp(arcZ[arc], arcZ[arc + 1], u)
            }
        }
        return out
    }

    private fun frontWave(s: Float): Float {
        val v = 0.5f * (s + hypot(s, BUMP_ANG_EPS))
        val u = ((v - POS_MIN) / (POS_MAX - POS_MIN)).coerceIn(0f, 1f)
        return u + BUMP_BROADEN * u * (1f - u * u)
    }

    /** Exact ellipse for |u| <= u0, continuing along its tangent past u0 for soft fillets. */
    private fun softEllipse(u: Float, u0: Float): Float {
        val a = abs(u)
        val r0 = sqrt(1f - u0 * u0)
        return if (a <= u0) sqrt(1f - a * a) else r0 - (u0 / r0) * (a - u0)
    }

    /** Index of the table segment holding [target], searching forward from [from]. */
    private fun segment(cumulative: FloatArray, target: Float, from: Int): Int {
        var j = from
        while (j < cumulative.size - 2 && cumulative[j + 1] < target) j++
        return j
    }

    private fun fraction(cumulative: FloatArray, j: Int, target: Float): Float {
        val length = cumulative[j + 1] - cumulative[j]
        return if (length > 0f) ((target - cumulative[j]) / length).coerceIn(0f, 1f) else 0f
    }

    /** Polynomial smooth max: equal to max(a, b) once they differ by more than [k]. */
    private fun smoothMax(a: Float, b: Float, k: Float): Float {
        val h = max(k - abs(a - b), 0f) / k
        return max(a, b) + h * h * k * 0.25f
    }

    private fun smoothstep(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun lerp(a: Float, b: Float, u: Float): Float = a + (b - a) * u

    private fun silhouette(t: Float): Triple<Float, Float, Float> {
        val upper = profile.indexOfFirst { it[0] >= t }.coerceAtLeast(1)
        val i1 = upper - 1
        val i2 = upper
        val i0 = (i1 - 1).coerceAtLeast(0)
        val i3 = (i2 + 1).coerceAtMost(profile.lastIndex)
        val a = profile[i1]
        val b = profile[i2]
        val u = ((t - a[0]) / (b[0] - a[0])).coerceIn(0f, 1f)
        return Triple(
            catmullRom(profile[i0][1], a[1], b[1], profile[i3][1], u),
            catmullRom(profile[i0][2], a[2], b[2], profile[i3][2], u),
            catmullRom(profile[i0][3], a[3], b[3], profile[i3][3], u),
        )
    }

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, u: Float): Float {
        val u2 = u * u
        val u3 = u2 * u
        return 0.5f * (
            2f * p1 +
                (-p0 + p2) * u +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * u2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * u3
            )
    }
}
