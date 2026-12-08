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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.solene.app.data.pregnancy.BellyDots
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.ui.components.animationsEnabled
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// The cloud is only the front shell, so dragging stops at about 60 degrees either way, well before its
// open back edge could come round the side.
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
private const val FACING_TO = 0.25f

// A coarse depth buffer hides dots behind a nearer part of the body, like the torso behind the bump.
private const val OCCLUSION_CELL = 0.015f
private const val OCCLUSION_GRID = 93
private const val OCCLUSION_GAP = 0.1f
private const val OCCLUSION_SOFT = 0.05f

/** A dot-matrix bump at [week]. Drag sideways to turn it. */
@Composable
fun BellyDotMatrix(
    week: Int,
    params: BodyParams,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val target = week.coerceIn(BellyDots.MIN_WEEK, BellyDots.MAX_WEEK).toFloat()
    val shownWeek by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "bellyWeek")
    val points = remember(shownWeek, params) { BellyDots.bellyPoints(shownWeek, params) }
    val normals = remember(points) { BellyDots.shellNormals(points) }
    val count = points.size / 3
    val order = remember(count) { LongArray(count) }
    val screen = remember(count) { FloatArray(count * 3) }
    val cells = remember(count) { IntArray(count) }
    val nearest = remember { FloatArray(OCCLUSION_GRID * OCCLUSION_GRID) }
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
            .semantics { contentDescription = "Illustration of a pregnant torso at week ${target.roundToInt()}" }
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
        nearest.fill(-9f)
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
            // Each dot that faces the viewer claims the depth buffer cells around it.
            val cellX = ((rx * perspective + VIEW_EXTENT / 2f) / OCCLUSION_CELL).toInt().coerceIn(1, OCCLUSION_GRID - 2)
            val cellY = ((y * perspective + VIEW_EXTENT / 2f) / OCCLUSION_CELL).toInt().coerceIn(1, OCCLUSION_GRID - 2)
            cells[i] = cellY * OCCLUSION_GRID + cellX
            if (-normals[i * 2] * s + normals[i * 2 + 1] * c > 0f) {
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val k = cells[i] + dy * OCCLUSION_GRID + dx
                        if (rz > nearest[k]) nearest[k] = rz
                    }
                }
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
            val hidden = smoothstep((nearest[cells[i]] - screen[i * 3 + 2] - OCCLUSION_GAP) / OCCLUSION_SOFT)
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

private fun smoothstep(v: Float): Float {
    val c = v.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}
