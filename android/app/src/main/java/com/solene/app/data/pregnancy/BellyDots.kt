package com.solene.app.data.pregnancy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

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
 * A dot shell over the front of the torso, from just above the bust down to the lower abdomen, whose
 * belly grows with the week. There's no back.
 * x is left/right, y is up, z points forward out of the belly. The figure spans 1 unit vertically.
 */
object BellyDots {
    private const val HALF_PI = (PI / 2).toFloat()
    const val MIN_WEEK = 6
    const val MAX_WEEK = 40
    const val MIN_Y = -0.5f
    const val MAX_Y = 0.5f

    const val RINGS = 56
    const val POINTS_PER_RING = 60
    private const val NORMAL_SPAN = 3
    private const val EDGE_FADE_RINGS = 7
    private const val EDGE_FADE_COLUMNS = 8
    private const val ARC_SAMPLES = 128

    // Only the front shell is built. It runs from WRAP behind one side, across the front, to WRAP behind
    // the other, so the edge looks round and the open back stays hidden up to the viewer's max turn.
    private const val WRAP = (75.0 * PI / 180.0).toFloat()

    // Dots behind the sides are spaced this much more sparsely, since they're mostly faded or hidden.
    private const val BACK_SPACING = 2.5f
    private const val PROFILE_SAMPLES = 160
    private const val ROW_BLEND = 0.8f

    // The bump is an egg-shaped ellipsoid sitting partly inside the lower abdomen: taller above its
    // centre than below, narrowing toward the top. Radii are (week 6, week 40) and grow with growth().
    private const val DOME_Y = -0.17f
    private const val DOME_SAG = 0.04f
    private const val DOME_Z = -0.04f
    private const val DOME_RX_START = 0.17f
    private const val DOME_RX_END = 0.29f
    private const val DOME_RY_UP_START = 0.20f
    private const val DOME_RY_UP_END = 0.40f
    private const val DOME_RY_DOWN_START = 0.14f
    private const val DOME_RY_DOWN_END = 0.255f
    private const val DOME_RZ_START = 0.15f
    private const val DOME_RZ_END = 0.49f
    private const val DOME_TOP_TAPER = 0.35f
    private const val BLEND = 0.1f
    private const val SIDE_EXPANSION = 0.07f

    // The bump and bust ease in from just behind each side to just in front of it. Behind that, their
    // footprints would pull the wrap round the back forward over the body and fold the shell.
    private const val FRONT_FROM = 0.3f
    private const val FRONT_SPAN = 0.6f

    // Bust: one soft, slightly flattened ellipsoid per side, fuller below its centre, fused into the
    // chest the same way as the bump. It doesn't change with the week.
    private const val BUST_X = 0.13f
    private const val BUST_Y = 0.25f
    private const val BUST_Z = 0f
    private const val BUST_RX = 0.125f
    private const val BUST_RY_UP = 0.20f
    private const val BUST_RY_DOWN = 0.12f
    private const val BUST_RZ = 0.23f
    private const val BUST_BLEND = 0.1f

    // Angle of the column through the bust, used with the centre line to space the rows.
    private const val BUST_COLUMN = 1.17f

    // Silhouette from lower abdomen (0, top of pubic area) to just above the bust (1):
    // t, half width, front depth, back depth.
    private val profile = arrayOf(
        floatArrayOf(0.00f, 0.320f, 0.145f, 0.185f),
        floatArrayOf(0.14f, 0.355f, 0.180f, 0.185f),
        floatArrayOf(0.30f, 0.315f, 0.175f, 0.155f),
        floatArrayOf(0.48f, 0.242f, 0.155f, 0.130f),
        floatArrayOf(0.63f, 0.290f, 0.158f, 0.158f),
        floatArrayOf(0.78f, 0.340f, 0.172f, 0.175f),
        floatArrayOf(0.91f, 0.330f, 0.145f, 0.168f),
        floatArrayOf(1.00f, 0.305f, 0.120f, 0.155f),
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
     * 1 for most dots, easing to 0 over the top and bottom cut rings and the columns at both ends of the
     * shell, so the figure dissolves at its edges instead of stopping. Use it for dot size and alpha.
     */
    fun edgeFade(pointIndex: Int): Float {
        val ring = pointIndex / POINTS_PER_RING
        val column = pointIndex % POINTS_PER_RING
        val fromRingEdge = minOf(ring, RINGS - 1 - ring)
        val fromColumnEdge = minOf(column, POINTS_PER_RING - 1 - column)
        return smoothstep((fromRingEdge + 0.5f) / EDGE_FADE_RINGS) *
            smoothstep((fromColumnEdge + 0.5f) / EDGE_FADE_COLUMNS)
    }

    /**
     * Packed outward normal (x, z) for every dot in [points], from the dots a few steps either side on the
     * same ring, so the domes' blends don't make it jitter. There's no tilt, so the y part never matters
     * for which way a dot faces.
     */
    fun shellNormals(points: FloatArray): FloatArray {
        val count = points.size / 3
        val out = FloatArray(count * 2)
        for (i in 0 until count) {
            val p = i % POINTS_PER_RING
            val a = i - minOf(p, NORMAL_SPAN)
            val b = i + minOf(POINTS_PER_RING - 1 - p, NORMAL_SPAN)
            val tx = points[b * 3] - points[a * 3]
            val tz = points[b * 3 + 2] - points[a * 3 + 2]
            val length = hypot(tx, tz).takeIf { it > 0f } ?: 1f
            out[i * 2] = tz / length
            out[i * 2 + 1] = -tx / length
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
        val rx = lerp(DOME_RX_START, DOME_RX_END, g) * widthScale
        val ryUp = lerp(DOME_RY_UP_START, DOME_RY_UP_END, g) * heightScale
        val ryDown = lerp(DOME_RY_DOWN_START, DOME_RY_DOWN_END, g) * heightScale
        val rz = lerp(DOME_RZ_START, DOME_RZ_END, g) * bodyScale
        val cz = DOME_Z * bodyScale
        val blend = BLEND * bodyScale
        val minY = MIN_Y * heightScale
        val maxY = MAX_Y * heightScale
        val hit = FloatArray(2)

        fun breast(z: Float, x: Float, y: Float, side: Float): Float {
            val dx = (x - side * BUST_X * widthScale) / (BUST_RX * widthScale)
            val rel = y - BUST_Y * heightScale
            val dy = rel / ((if (rel >= 0f) BUST_RY_UP else BUST_RY_DOWN) * heightScale)
            val q = 1f - dx * dx - dy * dy
            return if (q > 0f) smoothMax(z, (BUST_Z + BUST_RZ * sqrt(q)) * bodyScale, BUST_BLEND * bodyScale) else z
        }

        // Front torso point at this angle and height, pushed out to the bust and bump domes where they're
        // in front. The smooth max fuses them without a crease, and outside a dome's footprint nothing moves.
        fun surface(angle: Float, y: Float) {
            val t = ((y / heightScale - MIN_Y) / (MAX_Y - MIN_Y)).coerceIn(0f, 1f)
            val (halfWidth, frontDepth, backDepth) = silhouette(t)
            val s = sin(angle)
            var x = halfWidth * widthScale * cos(angle)
            val depth = if (s > 0f) frontDepth else backDepth
            val base = depth * bodyScale * s
            var z = breast(breast(base, x, y, 1f), x, y, -1f)
            val dy = (y - cy) / (if (y >= cy) ryUp else ryDown)
            val above = max(dy, 0f)
            val dx = x / (rx * (1f - DOME_TOP_TAPER * above * above))
            val q = 1f - dx * dx - dy * dy
            if (q > 0f) z = smoothMax(z, cz + rz * sqrt(q), blend)
            z = base + (z - base) * smoothstep((s + FRONT_FROM) / FRONT_SPAN)
            x *= 1f + g * SIDE_EXPANSION * exp(-dy * dy) * smoothstep(s / 0.3f)
            hit[0] = x
            hit[1] = z
        }

        fun profileY(j: Int) = (MIN_Y + (MAX_Y - MIN_Y) * j / PROFILE_SAMPLES) * heightScale

        fun profileZ(y: Float): Float {
            surface(HALF_PI, y)
            val centre = hit[1]
            surface(BUST_COLUMN, y)
            return max(centre, hit[1])
        }

        // Front rows are re-spaced by arc length down the front (centre line or bust, whichever is
        // further out), so the domes' slopes don't open gaps.
        val profileLength = FloatArray(PROFILE_SAMPLES + 1)
        var previousZ = profileZ(profileY(0))
        for (j in 1..PROFILE_SAMPLES) {
            val z = profileZ(profileY(j))
            profileLength[j] = profileLength[j - 1] + hypot(profileY(j) - profileY(j - 1), z - previousZ)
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

            // Dense pass over the shell, then the dots are spaced evenly along it, more sparsely behind the sides. The row height fades
            // back to the ring's own height toward the sides.
            for (j in 0..ARC_SAMPLES) {
                val angle = -WRAP + (PI.toFloat() + 2f * WRAP) * j / ARC_SAMPLES
                val frontY = y + (rowY - y) * smoothstep(sin(angle) / ROW_BLEND)
                surface(angle, frontY)
                arcX[j] = hit[0]
                arcY[j] = frontY
                arcZ[j] = hit[1]
                if (j > 0) {
                    val dx = arcX[j] - arcX[j - 1]
                    val dy = arcY[j] - arcY[j - 1]
                    val dz = arcZ[j] - arcZ[j - 1]
                    val middle = -WRAP + (PI.toFloat() + 2f * WRAP) * (j - 0.5f) / ARC_SAMPLES
                    val behind = smoothstep(-sin(middle) / 0.5f)
                    arcLength[j] = arcLength[j - 1] + sqrt(dx * dx + dy * dy + dz * dz) / (1f + (BACK_SPACING - 1f) * behind)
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
