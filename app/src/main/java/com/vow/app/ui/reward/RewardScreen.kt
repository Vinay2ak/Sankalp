package com.vow.app.ui.reward

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.components.AnimatedCurrencyTicker
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.ShutterSweepTransition
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import kotlinx.coroutines.delay

@Composable
fun RewardScreen(
    onDone: () -> Unit,
    vm: RewardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var swept by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(SWEEP_DELAY_MS)
        swept = true
        // One soft tap as the XP starts counting: the "you did it" moment.
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    if (state.loading) return
    val plan = state.plan ?: return

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.lg),
    ) {
        if (plan.status != DayStatus.UNLOCKED) {
            Text(
                "Day ${plan.dayNumber} has not been unlocked.",
                style = MaterialTheme.typography.bodyLarge,
                color = T.TextSecondary,
            )
            VowButton("Back", onClick = onDone, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
            return@Column
        }

        val xp by animateIntAsState(
            targetValue = if (swept) plan.xpAwarded else 0,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow),
            label = "xp",
        )
        // Header: one calm line, the XP counting up once. No stripes, no shouting caps.
        Row(
            Modifier.padding(top = T.Space.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(T.EmeraldWash, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("✓", color = T.Emerald, style = MaterialTheme.typography.headlineSmall)
            }
            Column(Modifier.weight(1f)) {
                Text("Day ${plan.dayNumber} complete", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "+$xp XP · ${InrFormat.groupIndian(state.totalXp.toLong())} total",
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.TextSecondary,
                )
            }
        }

        HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
            val h = state.leisureMinutesLeft / 60
            val m = state.leisureMinutesLeft % 60
            Text("Free time left today", style = MaterialTheme.typography.bodyMedium, color = T.TextSecondary)
            Text(
                if (h > 0) "${h}h ${m}m" else "${m} min",
                style = MaterialTheme.typography.headlineMedium,
                color = T.Emerald,
            )
            Text(
                if (plan.dayNumber >= 30) {
                    "That was Day 30: the contract is complete."
                } else {
                    "Your apps stay open until midnight. Day ${plan.dayNumber + 1} starts after that."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = T.TextSecondary,
            )
        }

        val briefing = state.briefing
        if (briefing == null) {
            HairlinePanel(Modifier.fillMaxWidth()) {
                Text(
                    if (state.briefingFailed) "Briefing could not be generated." else "Generating briefing…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.TextSecondary,
                )
                if (state.briefingFailed) {
                    VowButton("Retry", onClick = vm::regenerate, kind = VowButtonKind.Secondary)
                }
            }
        } else {
            HairlinePanel(Modifier.fillMaxWidth()) {
                Text("Plan for tomorrow", style = MaterialTheme.typography.titleMedium)
                state.priorities.forEachIndexed { i, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(T.Space.md)) {
                        Text("${i + 1}", style = MaterialTheme.typography.bodyMedium, color = T.Accent, modifier = Modifier.width(16.dp))
                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }

            HairlinePanel(Modifier.fillMaxWidth()) {
                Text("Where you're heading", style = MaterialTheme.typography.titleMedium)
                Text(briefing.trajectory30d, style = MaterialTheme.typography.bodyMedium, color = T.TextSecondary)
            }
        }

        VowButton("Done", onClick = onDone, modifier = Modifier.fillMaxWidth())
    }
}

private const val SWEEP_DELAY_MS = 280L
