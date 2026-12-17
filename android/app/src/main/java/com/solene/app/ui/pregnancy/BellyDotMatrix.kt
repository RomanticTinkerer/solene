package com.solene.app.ui.pregnancy

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.solene.app.R
import com.solene.app.data.pregnancy.BellyDots
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.ui.components.animationsEnabled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// Dragging stops at about 60 degrees either way so the bump stays in front-to-side view.
private const val MAX_YAW = 1.05f

// The idle sway stays on one side, between about 25 and 55 degrees, so the bump's profile always shows.
private const val SWAY_MIN_YAW = 0.44f
private const val SWAY_MAX_YAW = 0.96f
private const val SWAY_CENTER = (SWAY_MAX_YAW + SWAY_MIN_YAW) / 2f
private const val SWAY_AMPLITUDE = (SWAY_MAX_YAW - SWAY_MIN_YAW) / 2f
private const val SWAY_PERIOD_SECONDS = 12f
private const val RESUME_EASE_SECONDS = 0.7f
private const val SETTLE_SECONDS = 1.4f
private const val TWO_PI = (2.0 * PI).toFloat()
private const val SWAY_SPEED = TWO_PI / SWAY_PERIOD_SECONDS
private const val DRAG_SENSITIVITY = 0.01f
private const val CAMERA_DISTANCE = 3f
private const val VIEW_EXTENT = 1.38f

// Dots turning away from the viewer fade out, so the far side never shows through the gaps.
private const val FACING_FROM = -0.05f
private const val FACING_TO = 0.35f

// The shell's triangles are drawn into a depth grid, which hides dots behind a nearer part of the body,
// like the torso behind the bump.
private const val DEPTH_GRID = 96
private const val DEPTH_CELL = VIEW_EXTENT / DEPTH_GRID
private const val OCCLUSION_GAP = 0.06f
private const val OCCLUSION_SOFT = 0.08f

// Horizontal offsets, in cells, where each dot samples the depth grid. Spreading them makes a dot fade
// over a few degrees of turn as it passes behind the bump, instead of blinking out.
private val OCCLUSION_TAPS = floatArrayOf(-2.25f, -0.75f, 0.75f, 2.25f)

/** A dot-matrix bump at [week]. Drag sideways to turn it. */
@Composable
fun BellyDotMatrix(
    week: Int,
    params: BodyParams,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val target = week.coerceIn(BellyDots.MIN_WEEK, BellyDots.MAX_WEEK).toFloat()
    val description = stringResource(R.string.pregnancy_belly_illustration, target.roundToInt())
    val shownWeek by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "bellyWeek")
    val points = remember(shownWeek, params) { BellyDots.bellyPoints(shownWeek, params) }
    val normals = remember(points) { BellyDots.shellNormals(points) }
    val count = points.size / 3
    val order = remember(count) { LongArray(count) }
    val screen = remember(count) { FloatArray(count * 3) }
    val grid = remember(count) { FloatArray(count * 2) }
    val nearest = remember { FloatArray(DEPTH_GRID * DEPTH_GRID) }
    val animate = animationsEnabled()
    var yaw by remember { mutableFloatStateOf(SWAY_CENTER) }
    var phase by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var movingForward by remember { mutableStateOf(true) }
    var resumeEase by remember { mutableFloatStateOf(1f) }
    // How far a drag left the view outside the sway, eased back to zero once the sway resumes.
    var drift by remember { mutableFloatStateOf(0f) }
    var settle by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(animate, dragging) {
        if (!animate || dragging) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (dragging) return@withFrameNanos
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    resumeEase = (resumeEase + dt / RESUME_EASE_SECONDS).coerceAtMost(1f)
                    settle = (settle + dt / SETTLE_SECONDS).coerceAtMost(1f)
                    phase = (phase + dt * SWAY_SPEED * smoothstep(resumeEase)) % TWO_PI
                    yaw = SWAY_CENTER + SWAY_AMPLITUDE * sin(phase) + drift * (1f - smoothstep(settle))
                }
                lastNanos = now
            }
        }
    }

    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                val finishDrag = {
                    // Pick up the sway at the nearest matching point, and ease out whatever is left over.
                    val base = asin(((yaw - SWAY_CENTER) / SWAY_AMPLITUDE).coerceIn(-1f, 1f))
                    phase = if (movingForward) base else PI.toFloat() - base
                    drift = yaw - (SWAY_CENTER + SWAY_AMPLITUDE * sin(phase))
                    resumeEase = 0f
                    settle = 0f
                    dragging = false
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        movingForward = cos(phase) >= 0f
                        dragging = true
                    },
                    onDragEnd = finishDrag,
                    onDragCancel = finishDrag,
                ) { change, dragAmount ->
                    change.consume()
                    if (dragAmount != 0f) movingForward = dragAmount > 0f
                    yaw = (yaw + dragAmount * DRAG_SENSITIVITY).coerceIn(-MAX_YAW, MAX_YAW)
                }
            },
    ) {
        val c = cos(yaw)
        val s = sin(yaw)
        val scale = size.minDimension / VIEW_EXTENT
        val baseRadius = size.minDimension * 0.0064f
        for (i in 0 until count) {
            val x = points[i * 3]
            val y = points[i * 3 + 1]
            val z = points[i * 3 + 2]
            val rx = x * c + z * s
            val rz = -x * s + z * c
            val perspective = CAMERA_DISTANCE / (CAMERA_DISTANCE - rz)
            screen[i * 3] = center.x + rx * perspective * scale
            screen[i * 3 + 1] = center.y - y * perspective * scale
            screen[i * 3 + 2] = rz
            // Depth in the high bits, index in the low bits, so one primitive sort orders back to front.
            order[i] = (((rz + 2f) * 100_000f).toLong() shl 32) or i.toLong()
            // Position in depth grid cells, with cell centres on whole numbers.
            grid[i * 2] = (rx * perspective + VIEW_EXTENT / 2f) / DEPTH_CELL - 0.5f
            grid[i * 2 + 1] = (y * perspective + VIEW_EXTENT / 2f) / DEPTH_CELL - 0.5f
        }
        nearest.fill(-9f)
        for (ring in 0 until BellyDots.RINGS - 1) {
            val row = ring * BellyDots.POINTS_PER_RING
            val nextRow = row + BellyDots.POINTS_PER_RING
            for (p in 0 until BellyDots.POINTS_PER_RING) {
                val nextP = if (p + 1 == BellyDots.POINTS_PER_RING) 0 else p + 1
                val a = row + p
                val b = row + nextP
                val below = nextRow + p
                val belowNext = nextRow + nextP
                fillTriangle(grid, screen, nearest, a, b, below)
                fillTriangle(grid, screen, nearest, b, belowNext, below)
            }
        }
        order.sort()
        for (key in order) {
            val i = (key and 0xFFFFFFFFL).toInt()
            val depth = ((screen[i * 3 + 2] + 0.48f) / 1.05f).coerceIn(0f, 1f)
            val near = depth * depth * (3f - 2f * depth)
            val fade = BellyDots.edgeFade(i)
            val radius = baseRadius * (0.68f + 0.56f * near) * fade
            val facing = -normals[i * 2] * s + normals[i * 2 + 1] * c
            val front = smoothstep((facing - FACING_FROM) / (FACING_TO - FACING_FROM))
            val hidden = hiddenAmount(grid, nearest, i, screen[i * 3 + 2])
            val dotAlpha = (0.26f + 0.66f * near) * fade * front * (1f - hidden)
            if (dotAlpha <= 0f) continue
            val pos = Offset(screen[i * 3], screen[i * 3 + 1])
            if (dotAlpha > 0.2f) {
                drawCircle(color = color, radius = radius * 1.45f, center = pos, alpha = dotAlpha * 0.16f)
            }
            drawCircle(color = color, radius = radius, center = pos, alpha = dotAlpha)
        }
    }
}

/** Writes the nearest depth of triangle [a], [b], [c] into every depth cell whose centre it covers. */
private fun fillTriangle(grid: FloatArray, screen: FloatArray, nearest: FloatArray, a: Int, b: Int, c: Int) {
    val x0 = grid[a * 2]
    val y0 = grid[a * 2 + 1]
    val x1 = grid[b * 2]
    val y1 = grid[b * 2 + 1]
    val x2 = grid[c * 2]
    val y2 = grid[c * 2 + 1]
    val den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
    if (abs(den) < 1e-9f) return
    val minX = ceil(minOf(x0, x1, x2)).toInt().coerceAtLeast(0)
    val maxX = floor(maxOf(x0, x1, x2)).toInt().coerceAtMost(DEPTH_GRID - 1)
    val minY = ceil(minOf(y0, y1, y2)).toInt().coerceAtLeast(0)
    val maxY = floor(maxOf(y0, y1, y2)).toInt().coerceAtMost(DEPTH_GRID - 1)
    for (cy in minY..maxY) {
        for (cx in minX..maxX) {
            val w0 = ((y1 - y2) * (cx - x2) + (x2 - x1) * (cy - y2)) / den
            val w1 = ((y2 - y0) * (cx - x2) + (x0 - x2) * (cy - y2)) / den
            val w2 = 1f - w0 - w1
            if (w0 < 0f || w1 < 0f || w2 < 0f) continue
            val z = w0 * screen[a * 3 + 2] + w1 * screen[b * 3 + 2] + w2 * screen[c * 3 + 2]
            val k = cy * DEPTH_GRID + cx
            if (z > nearest[k]) nearest[k] = z
        }
    }
}

/** 0 when nothing in the depth grid sits in front of dot [i] at depth [z], easing to 1 when fully covered. */
private fun hiddenAmount(grid: FloatArray, nearest: FloatArray, i: Int, z: Float): Float {
    val gy = grid[i * 2 + 1]
    val y0 = floor(gy).toInt().coerceIn(0, DEPTH_GRID - 2)
    val fy = (gy - y0).coerceIn(0f, 1f)
    var hidden = 0f
    for (tap in OCCLUSION_TAPS) {
        val gx = grid[i * 2] + tap
        val x0 = floor(gx).toInt().coerceIn(0, DEPTH_GRID - 2)
        val fx = (gx - x0).coerceIn(0f, 1f)
        val k = y0 * DEPTH_GRID + x0
        hidden += (1f - fx) * (1f - fy) * covered(nearest[k], z) +
            fx * (1f - fy) * covered(nearest[k + 1], z) +
            (1f - fx) * fy * covered(nearest[k + DEPTH_GRID], z) +
            fx * fy * covered(nearest[k + DEPTH_GRID + 1], z)
    }
    return hidden / OCCLUSION_TAPS.size
}

private fun covered(nearest: Float, z: Float): Float = smoothstep((nearest - z - OCCLUSION_GAP) / OCCLUSION_SOFT)

private fun smoothstep(v: Float): Float {
    val c = v.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}
