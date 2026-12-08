package com.vow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowPreview
import com.vow.app.ui.theme.VowTextStyles

/**
 * Base container: a frosted-glass panel (translucent fill over the room's light, 22dp radius,
 * a 1dp edge that is brighter on top). No real blur, no shadow: depth comes from the light
 * showing through and the [elevated] step.
 *
 * @param active brightens the border to Active Border (focus, selection).
 * @param accent overrides the border with a signal colour (armed, verified, scarred).
 */
@Composable
fun HairlinePanel(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    elevated: Boolean = false,
    accent: Color? = null,
    contentPadding: PaddingValues = PaddingValues(T.Space.lg),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(T.Space.sm),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(T.PanelRadius)
    // Glass edge: brighter on top, as if light hits it from above. A signal accent or the
    // active state replaces it with a solid colour.
    val edgeBottom by animateColorAsState(
        targetValue = accent ?: if (active) T.ActiveBorder else T.GlassEdge,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "glassEdgeBottom",
    )
    val edgeTop by animateColorAsState(
        targetValue = accent ?: if (active) T.ActiveBorder else T.GlassEdgeTop,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "glassEdgeTop",
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(if (elevated) T.GlassFillRaised else T.GlassFill, shape)
            .border(T.Hairline, Brush.verticalGradient(listOf(edgeTop, edgeBottom, edgeBottom)), shape)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
    ) {
        CompositionLocalProvider(LocalContentColor provides T.TextPrimary) {
            content()
        }
    }
}

@VowPreview
@Composable
private fun HairlinePanelPreview() {
    ObsidianSignalTheme {
        Column(
            modifier = Modifier.padding(T.Space.lg),
            verticalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            HairlinePanel(Modifier.fillMaxWidth()) {
                Text("DAY 07 / 30", style = VowTextStyles.telemetry, color = T.TextSecondary)
                Text("Ship the auth module", style = MaterialTheme.typography.titleLarge)
                Text("45 min focus · 120 words · photo proof", style = MaterialTheme.typography.bodyMedium, color = T.TextSecondary)
            }
            HairlinePanel(Modifier.fillMaxWidth(), active = true, elevated = true) {
                Text("Active border · elevated", style = MaterialTheme.typography.bodyMedium)
            }
            HairlinePanel(Modifier.fillMaxWidth(), accent = T.Vermilion) {
                Text("Accent: armed", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
