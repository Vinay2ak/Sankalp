package com.vow.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Spatial Glass: the palette SANKALP ships (kept under the old object name so every screen
 * picks it up). A slate-blue room with soft light, frosted glass panels floating over it,
 * and one blue accent.
 *
 * Three signal colours still carry meaning and are never decorative:
 * - [Vermilion]: lock armed, active duty, over budget
 * - [Emerald]: verified, phone unlocked, under budget
 * - [Amber]: emergency override, warnings, scars
 * [Accent] is the calm action colour: primary buttons, selected tabs, focus progress.
 *
 * Glass is faked without real blur (slow on budget phones, and banned by
 * `ObsidianSignalGuardTest`): translucent fills over the soft light of [SpatialBackground],
 * with a brighter top edge ([GlassEdgeTop]) like light catching etched glass.
 * Still banned: purple, indigo or magenta hues, blur, dynamic colour.
 */
object ObsidianSignalTokens {

    // ── Room (background) ─────────────────────────────────────────────────
    val Canvas = Color(0xFF121925)
    val RoomTop = Color(0xFF1B2433)
    val RoomBottom = Color(0xFF0C111A)
    val LightSlate = Color(0xFF41536E)
    val LightBlue = Color(0xFF2B6FD6)
    val LightWarm = Color(0xFF8A6A44)

    // ── Surfaces ──────────────────────────────────────────────────────────
    val Surface = Color(0xFF182130)
    val Elevated = Color(0xFF1F2939)
    val HairlineBorder = Color(0xFF2C3A50)
    val ActiveBorder = Color(0xFF44567A)

    // ── Glass ─────────────────────────────────────────────────────────────
    /** Panel fill: Surface at 72%, so the room's light shows through. */
    val GlassFill = Color(0xB8182130)
    val GlassFillRaised = Color(0xC81F2939)
    val GlassEdge = Color(0x24FFFFFF)
    val GlassEdgeTop = Color(0x52FFFFFF)

    // ── Text ──────────────────────────────────────────────────────────────
    val TextPrimary = Color(0xFFEEF2F8)
    val TextSecondary = Color(0xFFA3B1C6)
    val TextMuted = Color(0xFF6F7E95)

    // ── Action ────────────────────────────────────────────────────────────
    val Accent = Color(0xFF3B8BF6)
    val AccentWash = Color(0xFF1C2F4D)

    // ── Signals ───────────────────────────────────────────────────────────
    val Vermilion = Color(0xFFFF5A1F)
    /** Soft mint: cooler and calmer than a pure green, so it sits with the blue room. */
    val Emerald = Color(0xFF6FD6BC)
    val Amber = Color(0xFFF5A623)

    // ── Opaque 15% signal washes over Surface (for M3 container slots) ────
    val VermilionWash = Color(0xFF3A2421)
    val EmeraldWash = Color(0xFF1A3536)
    val AmberWash = Color(0xFF382E21)

    /** Every colour token, for palette-guard tests. */
    val all: List<Color> = listOf(
        Canvas, RoomTop, RoomBottom, LightSlate, LightBlue, LightWarm,
        Surface, Elevated, HairlineBorder, ActiveBorder,
        GlassFill, GlassFillRaised, GlassEdge, GlassEdgeTop,
        TextPrimary, TextSecondary, TextMuted,
        Accent, AccentWash,
        Vermilion, Emerald, Amber,
        VermilionWash, EmeraldWash, AmberWash,
    )

    // ── Geometry ──────────────────────────────────────────────────────────
    val Hairline = 1.dp
    val PanelRadius = 22.dp
    val ControlRadius = 14.dp

    object Space {
        val xxs = 2.dp
        val xs = 4.dp
        val sm = 8.dp
        val md = 12.dp
        val lg = 16.dp
        val xl = 24.dp
        val xxl = 32.dp
    }
}
