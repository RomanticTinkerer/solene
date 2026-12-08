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

private const val DEFAULT_YAW = 0.7f // about 40 degrees, so the belly shows in profile
private const val MAX_YAW = 1.45f // about 83 degrees each side, so the back never shows
private const val SWAY_PERIOD_SECONDS = 18f
private const val RESUME_EASE_SECONDS = 0.7f
private const val TWO_PI = (2.0 * PI).toFloat()
private const val SWAY_SPEED = TWO_PI / SWAY_PERIOD_SECONDS
private const val DRAG_SENSITIVITY = 0.01f
private const val CAMERA_DISTANCE = 3f
private const val VIEW_EXTENT = 1.38f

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
    val count = points.size / 3
    val order = remember(count) { LongArray(count) }
    val screen = remember(count) { FloatArray(count * 3) }
    val animate = animationsEnabled()
    var yaw by remember { mutableFloatStateOf(DEFAULT_YAW) }
    var phase by remember { mutableFloatStateOf(asin((DEFAULT_YAW / MAX_YAW).coerceIn(-1f, 1f))) }
    var dragging by remember { mutableStateOf(false) }
    var movingForward by remember { mutableStateOf(true) }
    var resumeEase by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(animate, dragging) {
        if (!animate || dragging) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (dragging) return@withFrameNanos
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    resumeEase = (resumeEase + dt / RESUME_EASE_SECONDS).coerceAtMost(1f)
                    val ease = resumeEase * resumeEase * (3f - 2f * resumeEase)
                    phase = (phase + dt * SWAY_SPEED * ease) % TWO_PI
                    yaw = MAX_YAW * sin(phase)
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
                    val base = asin((yaw / MAX_YAW).coerceIn(-1f, 1f))
                    phase = if (movingForward) base else PI.toFloat() - base
                    resumeEase = 0f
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
        }
        order.sort()
        for (key in order) {
            val i = (key and 0xFFFFFFFFL).toInt()
            val depth = ((screen[i * 3 + 2] + 0.48f) / 1.05f).coerceIn(0f, 1f)
            val near = depth * depth * (3f - 2f * depth)
            val radius = baseRadius * (0.68f + 0.56f * near)
            val dotAlpha = (0.26f + 0.66f * near) * BellyDots.edgeAlpha(i)
            val pos = Offset(screen[i * 3], screen[i * 3 + 1])
            if (dotAlpha > 0.2f) {
                drawCircle(color = color, radius = radius * 1.45f, center = pos, alpha = dotAlpha * 0.16f)
            }
            drawCircle(color = color, radius = radius, center = pos, alpha = dotAlpha)
        }
    }
}
