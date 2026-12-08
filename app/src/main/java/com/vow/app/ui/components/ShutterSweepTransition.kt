package com.vow.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowPreview
import com.vow.app.ui.theme.VowTextStyles

/** Spring for the shutter: no overshoot, so the blades land like a mechanical stop. */
private val ShutterSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)

/**
 * Mechanical unlock transition. Horizontal blades wipe Vermilion → Emerald left to right,
 * each starting slightly after the one above, with a dark blade edge at the seam. Setting
 * [unlocked] back to false sweeps them home again.
 *
 * Colours are flat signal fills, never a gradient.
 *
 * @param onSweepSettled called when a real transition finishes (not on first composition).
 * @param content receives the current sweep (0 = armed, 1 = unlocked) to swap labels.
 */
@Composable
fun ShutterSweepTransition(
    unlocked: Boolean,
    modifier: Modifier = Modifier,
    blades: Int = 5,
    armedColor: Color = T.Vermilion,
    unlockedColor: Color = T.Emerald,
    shape: Shape = RoundedCornerShape(T.PanelRadius),
    onSweepSettled: (unlocked: Boolean) -> Unit = {},
    content: @Composable BoxScope.(sweep: Float) -> Unit = {},
) {
    val sweep = remember { Animatable(if (unlocked) 1f else 0f) }
    val settled by rememberUpdatedState(onSweepSettled)

    LaunchedEffect(unlocked) {
        val target = if (unlocked) 1f else 0f
        if (sweep.value == target) return@LaunchedEffect
        sweep.animateTo(target, ShutterSpring)
        settled(unlocked)
    }

    ShutterSweepSurface(
        sweep = { sweep.value },
        modifier = modifier,
        blades = blades,
        armedColor = armedColor,
        unlockedColor = unlockedColor,
        shape = shape,
    ) {
        content(sweep.value)
    }
}

/**
 * Stateless renderer for one frame of the shutter. [sweep] is read only at draw time,
 * so animating it redraws without recomposing.
 */
@Composable
fun ShutterSweepSurface(
    sweep: () -> Float,
    modifier: Modifier = Modifier,
    blades: Int = 5,
    armedColor: Color = T.Vermilion,
    unlockedColor: Color = T.Emerald,
    shape: Shape = RoundedCornerShape(T.PanelRadius),
    content: @Composable BoxScope.() -> Unit = {},
) {
    require(blades >= 1) { "blades must be >= 1" }
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                val p = sweep().coerceIn(0f, 1f)
                val gap = 1.dp.toPx()
                val seam = 2.dp.toPx()
                val bladeHeight = (size.height - gap * (blades - 1)) / blades
                val span = 1f + STAGGER * (blades - 1)

                drawRect(T.Canvas)
                for (i in 0 until blades) {
                    val local = (p * span - i * STAGGER).coerceIn(0f, 1f)
                    val top = i * (bladeHeight + gap)
                    val edge = size.width * local
                    if (edge > 0f) {
                        drawRect(unlockedColor, Offset(0f, top), Size(edge, bladeHeight))
                    }
                    if (edge < size.width) {
                        drawRect(armedColor, Offset(edge, top), Size(size.width - edge, bladeHeight))
                    }
                    if (local > 0f && local < 1f) {
                        drawRect(T.Canvas, Offset(edge - seam / 2f, top), Size(seam, bladeHeight))
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Delay between consecutive blades, as a fraction of one blade's travel. */
private const val STAGGER = 0.14f

@VowPreview
@Composable
private fun ShutterSweepFramesPreview() {
    ObsidianSignalTheme {
        Column(Modifier.padding(T.Space.lg), verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
            listOf(0f, 0.45f, 1f).forEach { frame ->
                ShutterSweepSurface(sweep = { frame }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                    Text(
                        text = if (frame < 0.5f) "LOCK ARMED" else "UNLOCKED",
                        style = VowTextStyles.telemetry.copy(fontSize = VowTextStyles.telemetry.fontSize * 1.4f),
                        color = T.Canvas,
                    )
                }
            }
        }
    }
}

@VowPreview
@Composable
private fun ShutterSweepInteractivePreview() {
    ObsidianSignalTheme {
        var unlocked by remember { mutableStateOf(false) }
        ShutterSweepTransition(
            unlocked = unlocked,
            modifier = Modifier
                .padding(T.Space.lg)
                .fillMaxWidth()
                .height(96.dp)
                .clickable { unlocked = !unlocked },
        ) { sweep ->
            Text(
                text = if (sweep < 0.5f) "LOCK ARMED · TAP" else "UNLOCKED · TAP",
                style = VowTextStyles.telemetry.copy(fontSize = VowTextStyles.telemetry.fontSize * 1.4f),
                color = T.Canvas,
            )
        }
    }
}
