package com.vow.app.ui.common

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.repository.VowRuleViolation
import com.vow.app.ui.components.TelemetryStatus
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.cancellation.CancellationException

/** Shell-wide snackbar host, so any screen can report rule violations and confirmations. */
val LocalVowSnackbar = staticCompositionLocalOf<SnackbarHostState> {
    error("LocalVowSnackbar not provided; wrap content in VowApp.")
}

/** Shows every message from [messages] in the shell snackbar. */
@Composable
fun CollectMessages(messages: Flow<String>, snackbar: SnackbarHostState) {
    LaunchedEffect(messages) {
        messages.collect { snackbar.showSnackbar(it) }
    }
}

/** Human-readable text for a failed action. Contract rule violations explain themselves. */
fun Throwable.userMessage(): String = when (this) {
    is CancellationException -> throw this
    is VowRuleViolation -> message ?: "That action breaks the contract rules."
    is IllegalArgumentException -> message ?: "Invalid input."
    else -> "Something went wrong. Your last change was not saved."
}

fun DayStatus.toTelemetry(): TelemetryStatus = when (this) {
    DayStatus.LOCKED -> TelemetryStatus.STANDBY
    DayStatus.ARMED -> TelemetryStatus.LOCK_ARMED
    DayStatus.UNLOCKED -> TelemetryStatus.UNLOCKED
    DayStatus.SCARRED -> TelemetryStatus.SCARRED
}

fun Int.twoDigits(): String = toString().padStart(2, '0')

/** 1500s → "25:00"; 3725s → "1:02:05". */
fun formatClock(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}
