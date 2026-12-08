package com.vow.app.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vow.app.ui.theme.ObsidianSignalTokens as T

/**
 * Every Material 3 colour slot is set explicitly. Nothing falls back to M3's default
 * purple baseline, and wallpaper-derived (Material You) schemes are never used;
 * ObsidianSignalGuardTest fails the build if they appear.
 * [ColorScheme.surfaceTint] is transparent, so tonal elevation adds no wallpaper-style tint:
 * elevation is shown with hairline borders and the Elevated surface instead.
 */
val ObsidianSignalColorScheme: ColorScheme = darkColorScheme(
    primary = T.Accent,
    onPrimary = T.Canvas,
    primaryContainer = T.AccentWash,
    onPrimaryContainer = T.Accent,
    inversePrimary = T.Accent,

    secondary = T.Emerald,
    onSecondary = T.Canvas,
    secondaryContainer = T.EmeraldWash,
    onSecondaryContainer = T.Emerald,

    tertiary = T.Amber,
    onTertiary = T.Canvas,
    tertiaryContainer = T.AmberWash,
    onTertiaryContainer = T.Amber,

    background = T.Canvas,
    onBackground = T.TextPrimary,
    surface = T.Surface,
    onSurface = T.TextPrimary,
    surfaceVariant = T.Elevated,
    onSurfaceVariant = T.TextSecondary,
    surfaceTint = Color.Transparent,
    inverseSurface = T.TextPrimary,
    inverseOnSurface = T.Canvas,

    error = T.Vermilion,
    onError = T.Canvas,
    errorContainer = T.VermilionWash,
    onErrorContainer = T.Vermilion,

    outline = T.ActiveBorder,
    outlineVariant = T.HairlineBorder,
    scrim = T.Canvas,

    surfaceBright = T.Elevated,
    surfaceDim = T.Canvas,
    surfaceContainerLowest = T.Canvas,
    surfaceContainerLow = T.Surface,
    surfaceContainer = T.Surface,
    surfaceContainerHigh = T.Elevated,
    surfaceContainerHighest = T.Elevated,
)

val VowShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(T.ControlRadius),
    medium = RoundedCornerShape(T.PanelRadius),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The "room" behind every screen: a slate gradient lit by three soft, unblurred radial
 * lights. Glass panels are translucent, so this light shows through them. Static on purpose:
 * nothing animates behind content, which keeps budget phones smooth.
 */
@Composable
fun SpatialBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier) {
        // The room is its own layer, built once per size: scrolling content above it never
        // repaints the gradients.
        Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer()
                .drawWithCache {
                    val base = Brush.verticalGradient(listOf(T.RoomTop, T.Canvas, T.RoomBottom))
                    fun light(color: Color, alpha: Float, cx: Float, cy: Float, r: Float): Triple<Brush, Offset, Float> {
                        val center = Offset(size.width * cx, size.height * cy)
                        val radius = size.minDimension * r
                        val brush = Brush.radialGradient(
                            colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                            center = center,
                            radius = radius,
                        )
                        return Triple(brush, center, radius)
                    }
                    val lights = listOf(
                        light(T.LightSlate, 0.55f, 0.15f, 0.08f, 0.75f),
                        light(T.LightBlue, 0.32f, 0.95f, 0.45f, 0.70f),
                        light(T.LightWarm, 0.22f, 0.25f, 0.92f, 0.65f),
                    )
                    onDrawBehind {
                        drawRect(base)
                        lights.forEach { (brush, center, radius) -> drawCircle(brush, radius, center) }
                    }
                },
        )
        content()
    }
}

/**
 * VOW is dark-only by design. There is deliberately no `darkTheme` or `dynamicColor`
 * parameter, so no call site can opt into the system palette.
 */
@Composable
fun ObsidianSignalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianSignalColorScheme,
        typography = VowTypography,
        shapes = VowShapes,
    ) {
        CompositionLocalProvider(LocalContentColor provides T.TextPrimary, content = content)
    }
}

/** Multi-preview: dark canvas, night mode. Use on every VOW preview. */
@Preview(
    name = "Obsidian Signal",
    showBackground = true,
    backgroundColor = 0xFF121925,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
annotation class VowPreview
