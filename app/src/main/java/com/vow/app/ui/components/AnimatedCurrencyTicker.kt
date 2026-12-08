package com.vow.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.SpaceGrotesk
import com.vow.app.ui.theme.TABULAR_FIGURES
import com.vow.app.ui.theme.VowPreview
import com.vow.app.ui.theme.VowTextStyles

private val TickerSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)

/**
 * Sets every ₹ in [text] in Space Grotesk, so mono styles (JetBrains Mono has no ₹ glyph)
 * never fall back to a system font for the rupee sign.
 */
fun rupeeSafe(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (true) {
        val idx = text.indexOf(InrFormat.RUPEE, cursor)
        if (idx < 0) {
            append(text.substring(cursor))
            break
        }
        append(text.substring(cursor, idx))
        withStyle(SpanStyle(fontFamily = SpaceGrotesk)) { append(InrFormat.RUPEE) }
        cursor = idx + InrFormat.RUPEE.length
    }
}

/**
 * Rolls a ₹ amount from its last shown value to [amountInPaise] on a critically damped
 * spring. Digits use tabular figures, so the width never jitters while counting.
 * The ₹ sign is always drawn in Space Grotesk (JetBrains Mono has no ₹ glyph), so a mono
 * [style] still never falls back to a system font. Interpolation is exact on Long paise.
 * Screen readers hear only the final amount.
 */
@Composable
fun AnimatedCurrencyTicker(
    amountInPaise: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = VowTextStyles.numeralHero,
    color: Color = T.TextPrimary,
    showPaise: Boolean = true,
) {
    var from by remember { mutableLongStateOf(amountInPaise) }
    var to by remember { mutableLongStateOf(amountInPaise) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(amountInPaise) {
        if (amountInPaise == to) return@LaunchedEffect
        from = InrFormat.lerp(from, to, progress.value)
        to = amountInPaise
        progress.snapTo(0f)
        progress.animateTo(1f, TickerSpring)
    }

    val shown = InrFormat.lerp(from, to, progress.value)
    val text = rupeeSafe(InrFormat.format(shown, showPaise))

    Text(
        text = text,
        modifier = modifier.semantics { contentDescription = InrFormat.format(amountInPaise, showPaise) },
        style = style.copy(fontFeatureSettings = TABULAR_FIGURES),
        color = color,
        maxLines = 1,
        softWrap = false,
    )
}

@VowPreview
@Composable
private fun AnimatedCurrencyTickerPreview() {
    ObsidianSignalTheme {
        Column(
            Modifier.fillMaxWidth().padding(T.Space.lg),
            verticalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            HairlinePanel(Modifier.fillMaxWidth()) {
                Text("SPENT · DEC", style = VowTextStyles.telemetry, color = T.TextSecondary)
                AnimatedCurrencyTicker(amountInPaise = 1_84_250_00L, color = T.Vermilion)
                AnimatedCurrencyTicker(amountInPaise = 12_000_00L, style = VowTextStyles.ledger, color = T.Emerald)
                AnimatedCurrencyTicker(amountInPaise = 450_00L, style = VowTextStyles.ledger, showPaise = false)
            }
        }
    }
}
