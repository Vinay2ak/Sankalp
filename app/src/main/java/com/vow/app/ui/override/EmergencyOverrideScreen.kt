package com.vow.app.ui.override

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.ui.common.CollectMessages
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.common.formatClock
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.components.FocusProgressRing
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.components.VowTextField
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

@Composable
fun EmergencyOverrideScreen(
    onExit: () -> Unit,
    vm: EmergencyOverrideViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    CollectMessages(vm.messages, LocalVowSnackbar.current)
    BackHandler(onBack = onExit)

    if (state.loading) return

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.lg),
    ) {
        Text("EMERGENCY OVERRIDE", style = VowTextStyles.telemetry, color = T.Amber)

        when {
            state.completed -> Completed(state.dayNumber, onExit)
            !state.eligible -> {
                HairlinePanel(Modifier.fillMaxWidth()) {
                    Text("No armed lock to override.", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "The override only exists while a contract day is on active duty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.TextSecondary,
                    )
                }
                VowButton("Back", onClick = onExit, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
            }
            else -> Countdown(state, vm::onTyped, vm::submit, onExit)
        }
    }
}

@Composable
private fun Countdown(
    state: OverrideUiState,
    onTyped: (String) -> Unit,
    onSubmit: () -> Unit,
    onAbort: () -> Unit,
) {
    HairlinePanel(Modifier.fillMaxWidth(), accent = T.Amber) {
        Text("You are about to break Day ${state.dayNumber}.", style = MaterialTheme.typography.titleLarge)
        Text(
            "· Today's tasks are released.\n" +
                "· Day ${state.dayNumber.twoDigits()} is stamped with a permanent amber scar.\n" +
                "· You earn 0 Discipline XP for today.\n" +
                "· Leaving this screen restarts the countdown.",
            style = MaterialTheme.typography.bodyMedium,
            color = T.TextSecondary,
        )
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val total = OverrideUiState.COUNTDOWN_SECONDS.toFloat()
        FocusProgressRing(
            progress = (total - state.remainingSeconds) / total,
            diameter = 200.dp,
            activeColor = T.Amber,
            completeColor = T.Amber,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatClock(state.remainingSeconds.toLong()), style = VowTextStyles.timer.copy(color = T.Amber))
                Text(
                    if (state.remainingSeconds > 0) "COOLING DOWN" else "UNLOCKED",
                    style = VowTextStyles.sourceTag,
                    color = T.TextSecondary,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        Text("TYPE EXACTLY", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text(state.expected, style = VowTextStyles.ledger, color = T.Amber)
        VowTextField(
            value = state.typed,
            onValueChange = onTyped,
            label = "Statement",
            placeholder = state.expected,
            textStyle = VowTextStyles.ledger,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
            ),
        )
        Text(
            if (state.phraseMatches) "STATEMENT MATCHES" else "STATEMENT DOES NOT MATCH YET",
            style = VowTextStyles.sourceTag,
            color = if (state.phraseMatches) T.Amber else T.TextSecondary,
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        VowButton("Keep my vow", onClick = onAbort, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
        VowButton(
            when {
                state.remainingSeconds > 0 -> "Wait ${state.remainingSeconds}s"
                state.submitting -> "Stamping…"
                else -> "Break contract"
            },
            onClick = onSubmit,
            kind = VowButtonKind.Warning,
            enabled = state.canSubmit,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Completed(dayNumber: Int, onExit: () -> Unit) {
    HairlinePanel(Modifier.fillMaxWidth(), accent = T.Amber) {
        Text("DAY ${dayNumber.twoDigits()} SCARRED", style = VowTextStyles.telemetry, color = T.Amber)
        Text("Today's tasks are released.", style = MaterialTheme.typography.titleMedium)
        Text(
            "The scar stays on your 30-day grid. Tomorrow's lock arms at midnight as usual.",
            style = MaterialTheme.typography.bodyMedium,
            color = T.TextSecondary,
        )
    }
    VowButton("Return", onClick = onExit, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
}
