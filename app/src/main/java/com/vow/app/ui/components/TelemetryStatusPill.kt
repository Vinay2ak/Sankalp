package com.vow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowPreview
import com.vow.app.ui.theme.VowTextStyles

/** Instrument states. Each maps to exactly one signal colour. */
enum class TelemetryStatus(val label: String, val signal: Color, val spoken: String) {
    STANDBY("STANDBY", T.TextSecondary, "standby"),
    LOCK_ARMED("LOCK ARMED", T.Vermilion, "lock armed"),
    UNLOCKED("UNLOCKED", T.Emerald, "unlocked"),
    SCARRED("SCARRED", T.Amber, "scarred, emergency override used"),
}

/**
 * Hardware-style status readout: a square-edged LED, then a tabular mono label.
 * The LED pulses slowly only while LOCK ARMED; every other state is steady.
 */
@Composable
fun TelemetryStatusPill(
    status: TelemetryStatus,
    modifier: Modifier = Modifier,
    dayNumber: Int? = null,
) {
    val signal by animateColorAsState(
        targetValue = status.signal,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "pillSignal",
    )

    val ledAlpha: State<Float> = if (status == TelemetryStatus.LOCK_ARMED) {
        rememberInfiniteTransition(label = "ledPulse").animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Reverse),
            label = "ledAlpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val text = buildString {
        append(status.label)
        if (dayNumber != null) append(" · D").append(dayNumber.toString().padStart(2, '0'))
    }
    val shape = RoundedCornerShape(percent = 50)

    Row(
        modifier = modifier
            .height(26.dp)
            .background(signal.copy(alpha = 0.10f), shape)
            .border(T.Hairline, signal.copy(alpha = 0.55f), shape)
            .padding(horizontal = 10.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append("Status: ").append(status.spoken)
                    if (dayNumber != null) append(", day ").append(dayNumber)
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .graphicsLayer { alpha = ledAlpha.value }
                .background(signal, CircleShape),
        )
        Text(text = text, style = VowTextStyles.telemetry, color = signal, maxLines = 1)
    }
}

@VowPreview
@Composable
private fun TelemetryStatusPillPreview() {
    ObsidianSignalTheme {
        Column(Modifier.padding(T.Space.lg), verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            TelemetryStatusPill(TelemetryStatus.LOCK_ARMED, dayNumber = 7)
            TelemetryStatusPill(TelemetryStatus.UNLOCKED, dayNumber = 7)
            TelemetryStatusPill(TelemetryStatus.SCARRED, dayNumber = 12)
            TelemetryStatusPill(TelemetryStatus.STANDBY)
        }
    }
}
