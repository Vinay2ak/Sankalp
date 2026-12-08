package com.vow.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vow.app.R

/*
 * Bundled static fonts (res/font/), instantiated from the official Google Fonts
 * variable masters. SIL OFL 1.1 licences ship in assets/licenses/.
 *
 *   space_grotesk_medium.ttf        Space Grotesk 500
 *   space_grotesk_bold.ttf          Space Grotesk 700
 *   plus_jakarta_sans_regular.ttf   Plus Jakarta Sans 400
 *   plus_jakarta_sans_medium.ttf    Plus Jakarta Sans 500
 *   plus_jakarta_sans_semibold.ttf  Plus Jakarta Sans 600
 *   jetbrains_mono_regular.ttf      JetBrains Mono 400
 *   jetbrains_mono_medium.ttf       JetBrains Mono 500
 *   jetbrains_mono_bold.ttf         JetBrains Mono 700
 *
 * JetBrains Mono has no ₹ (U+20B9) glyph; currency text draws ₹ in Space Grotesk.
 */

/** Display and numerals. */
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

/** Body text and notes. */
val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
)

/** Timers, telemetry, [GPAY]/[PHONEPE]/[PAYTM] tags, tabular numbers. */
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/** OpenType tabular figures: digits share one advance width, so counters don't jitter. */
const val TABULAR_FIGURES = "tnum"

val VowTypography = Typography(
    displayLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR_FIGURES),
    displayMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR_FIGURES),
    displaySmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.01).em, fontFeatureSettings = TABULAR_FIGURES),

    headlineLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.01).em),
    headlineMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.01).em),
    headlineSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),

    titleLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),

    bodyLarge = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),

    labelLarge = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.01.em),
    labelMedium = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.06.em, fontFeatureSettings = TABULAR_FIGURES),
    labelSmall = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.08.em, fontFeatureSettings = TABULAR_FIGURES),
)

/** VOW-specific styles outside the Material type scale. */
object VowTextStyles {
    /** Status pills and instrument readouts: LOCK ARMED, D07, 00:45. */
    val telemetry = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 14.sp, letterSpacing = 0.12.em, fontFeatureSettings = TABULAR_FIGURES)

    /** Focus timer face. */
    val timer = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-0.01).em, fontFeatureSettings = TABULAR_FIGURES)

    /** Hero currency and counters. */
    val numeralHero = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR_FIGURES)

    /** Ledger rows. */
    val ledger = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = TABULAR_FIGURES)

    /** [GPAY] [PHONEPE] [PAYTM] source tags. */
    val sourceTag = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 0.1.em)

    /** Execution notes in the block editor. */
    val note = TextStyle(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 24.sp)
}
