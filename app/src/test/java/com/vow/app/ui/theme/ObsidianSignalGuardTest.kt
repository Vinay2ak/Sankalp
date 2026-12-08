package com.vow.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Build-time enforcement of the anti-slop rules:
 * 1. No token or Material colour slot may sit in the purple/indigo/magenta hue band.
 * 2. No source file may use dynamic colour, blur or RenderEffect (glass is faked with
 *    translucent fills, which stay fast on budget phones).
 * 3. Brand tokens are byte-exact.
 */
class ObsidianSignalGuardTest {

    @Test
    fun brandTokens_areExact() {
        assertEquals(Color(0xFF121925), ObsidianSignalTokens.Canvas)
        assertEquals(Color(0xFF182130), ObsidianSignalTokens.Surface)
        assertEquals(Color(0xFF1F2939), ObsidianSignalTokens.Elevated)
        assertEquals(Color(0xFF2C3A50), ObsidianSignalTokens.HairlineBorder)
        assertEquals(Color(0xFF44567A), ObsidianSignalTokens.ActiveBorder)
        assertEquals(Color(0xFFEEF2F8), ObsidianSignalTokens.TextPrimary)
        assertEquals(Color(0xFFA3B1C6), ObsidianSignalTokens.TextSecondary)
        assertEquals(Color(0xFF6F7E95), ObsidianSignalTokens.TextMuted)
        assertEquals(Color(0xFF3B8BF6), ObsidianSignalTokens.Accent)
        assertEquals(Color(0xFFFF5A1F), ObsidianSignalTokens.Vermilion)
        assertEquals(Color(0xFF6FD6BC), ObsidianSignalTokens.Emerald)
        assertEquals(Color(0xFFF5A623), ObsidianSignalTokens.Amber)
    }

    @Test
    fun noTokenIsPurpleIndigoOrMagenta() {
        ObsidianSignalTokens.all.forEach { assertNotBanned(it, "token") }
    }

    @Test
    fun noMaterialSlotIsPurpleIndigoOrMagenta() {
        val s = ObsidianSignalColorScheme
        listOf(
            "primary" to s.primary, "onPrimary" to s.onPrimary,
            "primaryContainer" to s.primaryContainer, "onPrimaryContainer" to s.onPrimaryContainer,
            "inversePrimary" to s.inversePrimary,
            "secondary" to s.secondary, "onSecondary" to s.onSecondary,
            "secondaryContainer" to s.secondaryContainer, "onSecondaryContainer" to s.onSecondaryContainer,
            "tertiary" to s.tertiary, "onTertiary" to s.onTertiary,
            "tertiaryContainer" to s.tertiaryContainer, "onTertiaryContainer" to s.onTertiaryContainer,
            "background" to s.background, "onBackground" to s.onBackground,
            "surface" to s.surface, "onSurface" to s.onSurface,
            "surfaceVariant" to s.surfaceVariant, "onSurfaceVariant" to s.onSurfaceVariant,
            "inverseSurface" to s.inverseSurface, "inverseOnSurface" to s.inverseOnSurface,
            "error" to s.error, "onError" to s.onError,
            "errorContainer" to s.errorContainer, "onErrorContainer" to s.onErrorContainer,
            "outline" to s.outline, "outlineVariant" to s.outlineVariant, "scrim" to s.scrim,
            "surfaceBright" to s.surfaceBright, "surfaceDim" to s.surfaceDim,
            "surfaceContainerLowest" to s.surfaceContainerLowest, "surfaceContainerLow" to s.surfaceContainerLow,
            "surfaceContainer" to s.surfaceContainer, "surfaceContainerHigh" to s.surfaceContainerHigh,
            "surfaceContainerHighest" to s.surfaceContainerHighest,
        ).forEach { (name, color) -> assertNotBanned(color, "ColorScheme.$name") }

        assertEquals("surfaceTint must be transparent (no tonal tint)", 0f, s.surfaceTint.alpha)
    }

    @Test
    fun sourceTree_hasNoDynamicColorBlurOrGlass() {
        val root = listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main from ${File(".").absolutePath}")
        val banned = listOf(
            Regex("""dynamic(Dark|Light)ColorScheme"""),
            Regex("""\.blur\("""),
            Regex("""RenderEffect"""),
            Regex("""BlurMaskFilter"""),
            Regex("""Theme\.Material3\.DynamicColors"""),
            Regex("""DynamicColors\.apply"""),
        )
        val offenders = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    banned.firstOrNull { it.containsMatchIn(line) }?.let { "${file.path}:${i + 1}: ${line.trim()}" }
                }
            }
            .toList()
        assertTrue("Anti-slop violations:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun everyColorLiteralInCodeAndResources_isOutsideBannedBand() {
        val root = mainRoot()
        val kotlinHex = Regex("""0x[Ff]{2}([0-9A-Fa-f]{6})""")
        val xmlHex = Regex("""#(?:[0-9A-Fa-f]{2})?([0-9A-Fa-f]{6})\b""")
        val offenders = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            // The user-chosen sticky-note palette (Amethyst, Rose) is allowed purple/pink on purpose.
            .filter { it.name != "TodayScreen.kt" }
            .flatMap { file ->
                val rx = if (file.extension == "kt") kotlinHex else xmlHex
                rx.findAll(file.readText()).mapNotNull { m ->
                    val rgb = m.groupValues[1].toLong(16)
                    val color = Color(0xFF000000 or rgb)
                    val (hue, sat) = hueSat(color)
                    if (hue in 235f..335f && sat > 0.25f) "${file.path}: #${m.groupValues[1]}" else null
                }
            }
            .toList()
        assertTrue("Banned purple/indigo literals:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    /** WCAG AA (4.5:1) for every token used as readable text, on every surface it sits on. */
    @Test
    fun readableTextTokens_meetWcagAaOnEverySurface() {
        val surfaces = mapOf(
            "Canvas" to ObsidianSignalTokens.Canvas,
            "Surface" to ObsidianSignalTokens.Surface,
            "Elevated" to ObsidianSignalTokens.Elevated,
        )
        val text = mapOf(
            "TextPrimary" to ObsidianSignalTokens.TextPrimary,
            "TextSecondary" to ObsidianSignalTokens.TextSecondary,
            "Vermilion" to ObsidianSignalTokens.Vermilion,
            "Emerald" to ObsidianSignalTokens.Emerald,
            "Amber" to ObsidianSignalTokens.Amber,
        )
        text.forEach { (tn, tc) ->
            surfaces.forEach { (sn, sc) ->
                val ratio = contrast(tc, sc)
                assertTrue("$tn on $sn is ${"%.2f".format(ratio)}:1", ratio >= 4.5)
            }
        }
        // Button labels: Canvas text on filled signal buttons.
        assertTrue(contrast(ObsidianSignalTokens.Canvas, ObsidianSignalTokens.Vermilion) >= 4.5)
        assertTrue(contrast(ObsidianSignalTokens.Canvas, ObsidianSignalTokens.Emerald) >= 4.5)
        assertTrue(contrast(ObsidianSignalTokens.Canvas, ObsidianSignalTokens.Accent) >= 4.5)
    }

    /** Glass panels are translucent: readable text must still pass over their darkest-case mix. */
    @Test
    fun textOnGlass_meetsWcagAa() {
        fun over(top: Color, bottom: Color): Color = Color(
            red = top.red * top.alpha + bottom.red * (1 - top.alpha),
            green = top.green * top.alpha + bottom.green * (1 - top.alpha),
            blue = top.blue * top.alpha + bottom.blue * (1 - top.alpha),
        )
        // Brightest light behind glass is the slate light at 55% over the room top.
        val brightestRoom = over(ObsidianSignalTokens.LightSlate.copy(alpha = 0.55f), ObsidianSignalTokens.RoomTop)
        listOf(ObsidianSignalTokens.GlassFill, ObsidianSignalTokens.GlassFillRaised).forEach { glass ->
            val mixed = over(glass, brightestRoom)
            listOf(ObsidianSignalTokens.TextPrimary, ObsidianSignalTokens.TextSecondary).forEach { t ->
                val ratio = contrast(t, mixed)
                assertTrue("text on glass is ${"%.2f".format(ratio)}:1", ratio >= 4.5)
            }
        }
    }

    /** Motion is damped springs. The only linear tween allowed is the armed-LED blink. */
    @Test
    fun motionUsesSpringsNotTweens() {
        val allowed = setOf("TelemetryStatusPill.kt")
        val offenders = File(mainRoot(), "java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in allowed }
            .filter { f -> Regex("""\btween\s*\(""").containsMatchIn(f.readText()) }
            .map { it.path }
            .toList()
        assertTrue("Use spring() instead of tween() in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    private fun mainRoot(): File = listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
        ?: error("Could not locate src/main from ${File(".").absolutePath}")

    private fun luminance(c: Color): Double {
        fun ch(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Banned band: hue 235..335° (indigo → violet → magenta) with HSL saturation > 0.25. */
    private fun assertNotBanned(color: Color, label: String) {
        if (color.alpha == 0f) return
        val (hue, sat) = hueSat(color)
        val banned = hue in 235f..335f && sat > 0.25f
        assertTrue("$label ${color.hex()} is in the banned purple/indigo band (h=$hue, s=$sat)", !banned)
    }

    private fun hueSat(c: Color): Pair<Float, Float> {
        val r = c.red; val g = c.green; val b = c.blue
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val l = (mx + mn) / 2f
        if (d == 0f) return 0f to 0f
        val s = d / (1f - abs(2f * l - 1f))
        val h = when (mx) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return h to s
    }

    private fun Color.hex(): String {
        val argb = (alpha * 255).toInt() shl 24 or ((red * 255).toInt() shl 16) or ((green * 255).toInt() shl 8) or (blue * 255).toInt()
        return "#%08X".format(argb)
    }
}
