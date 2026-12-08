package com.vow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowPreview
import com.vow.app.ui.theme.VowTextStyles
import kotlin.math.cos
import kotlin.math.sin

/** Spring used by the focus gauge: critically damped (no overshoot), stiffness 380. */
val FocusRingSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)

/**
 * Circular instrument gauge drawn on a Canvas: a 60-tick bezel, a flat track, and a
 * butt-capped progress arc with a bone-coloured needle at its head. The arc turns
 * Emerald when progress reaches 1.
 *
 * @param progress 0..1, values outside are clamped.
 * @param content centre readout (for example the MM:SS timer).
 */
@Composable
fun FocusProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    diameter: Dp = 220.dp,
    strokeWidth: Dp = 10.dp,
    activeColor: Color = T.Vermilion,
    completeColor: Color = T.Emerald,
    trackColor: Color = T.Elevated,
    tickColor: Color = T.TextMuted,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val target = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(targetValue = target, animationSpec = FocusRingSpring, label = "ringProgress")
    val arcColor by animateColorAsState(
        targetValue = if (target >= 1f) completeColor else activeColor,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f),
        label = "ringColor",
    )

    Box(
        modifier = modifier
            .size(diameter)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val majorTick = 8.dp.toPx()
            val minorTick = 4.dp.toPx()
            val tickGap = 6.dp.toPx()
            val outerRadius = size.minDimension / 2f
            val arcRadius = outerRadius - majorTick - tickGap - stroke / 2f
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val swept = animated.coerceIn(0f, 1f)

            // Bezel: 60 ticks, every fifth major. Ticks the arc has passed take the arc colour.
            for (i in 0 until TICKS) {
                val major = i % 5 == 0
                val length = if (major) majorTick else minorTick
                val angle = Math.toRadians(i * (360.0 / TICKS) - 90.0)
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                val passed = i.toFloat() / TICKS < swept
                drawLine(
                    color = if (passed) arcColor else tickColor,
                    start = Offset(center.x + dx * (outerRadius - length), center.y + dy * (outerRadius - length)),
                    end = Offset(center.x + dx * outerRadius, center.y + dy * outerRadius),
                    strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                )
            }

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt),
            )

            if (swept > 0f) {
                drawArc(
                    color = arcColor,
                    startAngle = -90f,
                    sweepAngle = 360f * swept,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            }

            // Needle at the arc head while in motion.
            if (swept > 0.002f && swept < 0.998f) {
                val headAngle = Math.toRadians(swept * 360.0 - 90.0)
                val hx = cos(headAngle).toFloat()
                val hy = sin(headAngle).toFloat()
                val inner = arcRadius - stroke / 2f - 3.dp.toPx()
                val outer = arcRadius + stroke / 2f + 3.dp.toPx()
                drawLine(
                    color = T.TextPrimary,
                    start = Offset(center.x + hx * inner, center.y + hy * inner),
                    end = Offset(center.x + hx * outer, center.y + hy * outer),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }
        content()
    }
}

private const val TICKS = 60

@VowPreview
@Composable
private fun FocusProgressRingPreview() {
    ObsidianSignalTheme {
        Row(Modifier.padding(T.Space.lg), horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
            FocusProgressRing(progress = 0.62f, diameter = 180.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("17:06", style = VowTextStyles.timer.copy(fontSize = VowTextStyles.timer.fontSize * 0.75f), color = T.TextPrimary)
                    Text("FOCUS", style = VowTextStyles.telemetry, color = T.TextSecondary)
                }
            }
            FocusProgressRing(progress = 1f, diameter = 180.dp) {
                Text("VERIFIED", style = VowTextStyles.telemetry, color = T.Emerald)
            }
        }
    }
}
