package com.solene.app.ui.pregnancy

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.solene.app.data.pregnancy.BellyDots
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.ui.components.animationsEnabled
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DEFAULT_YAW = 0.7f // about 40 degrees, so the belly shows in profile
private const val SWAY = 0.12f
private const val CAMERA_DISTANCE = 3f
private const val VIEW_EXTENT = 1.3f

/** A dot-matrix torso at [week]. Drag sideways to turn it. */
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
    var dragYaw by remember { mutableFloatStateOf(0f) }
    val sway = if (animationsEnabled()) {
        rememberInfiniteTransition(label = "bellySway").animateFloat(
            initialValue = -SWAY,
            targetValue = SWAY,
            animationSpec = infiniteRepeatable(tween(6000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bellySwayAngle",
        )
    } else {
        null
    }

    Canvas(
        modifier
            .semantics { contentDescription = "Illustration of a pregnant torso at week ${target.roundToInt()}" }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    dragYaw += dragAmount * 0.01f
                }
            },
    ) {
        val yaw = DEFAULT_YAW + dragYaw + (sway?.value ?: 0f)
        val c = cos(yaw)
        val s = sin(yaw)
        val scale = size.minDimension / VIEW_EXTENT
        val baseRadius = size.minDimension * 0.0055f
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
            val near = (screen[i * 3 + 2] + 0.5f).coerceIn(0f, 1f)
            drawCircle(
                color = color,
                radius = baseRadius * (0.55f + 0.9f * near),
                center = Offset(screen[i * 3], screen[i * 3 + 1]),
                alpha = 0.18f + 0.82f * near,
            )
        }
    }
}
