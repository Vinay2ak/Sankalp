package com.vow.app.ui.override

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.repository.LockRepository
import com.vow.app.ui.common.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

data class OverrideUiState(
    val loading: Boolean = true,
    val eligible: Boolean = false,
    val contractId: Long = 0,
    val dayNumber: Int = 0,
    val remainingSeconds: Int = COUNTDOWN_SECONDS,
    val typed: String = "",
    val submitting: Boolean = false,
    val completed: Boolean = false,
) {
    val expected: String get() = LockRepository.overrideStatementFor(dayNumber)
    val phraseMatches: Boolean get() = typed.trim() == expected
    val canSubmit: Boolean get() = eligible && remainingSeconds == 0 && phraseMatches && !submitting && !completed

    companion object {
        const val COUNTDOWN_SECONDS = (LockRepository.OVERRIDE_COUNTDOWN_MILLIS / 1000).toInt()
    }
}

/**
 * The countdown starts when this screen opens and restarts if the user leaves. It runs on
 * the monotonic clock, so changing the system time cannot shorten it, and it survives
 * rotation through [SavedStateHandle].
 */
@HiltViewModel
class EmergencyOverrideViewModel @Inject constructor(
    private val lock: LockRepository,
    private val clock: Clock,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val countdownStartElapsed: Long = run {
        val saved = savedState.get<Long>(KEY_START)
        val now = SystemClock.elapsedRealtime()
        if (saved != null && saved <= now) saved else now.also { savedState[KEY_START] = it }
    }

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val typed = MutableStateFlow("")
    private val phase = MutableStateFlow(Phase.Idle)

    private enum class Phase { Idle, Submitting, Completed }

    private val ticker = flow {
        while (true) {
            emit(SystemClock.elapsedRealtime())
            delay(200)
        }
    }

    val state: StateFlow<OverrideUiState> = combine(lock.observeActiveDay(), typed, phase, ticker) { active, text, ph, now ->
        val elapsedSec = ((now - countdownStartElapsed) / 1000).toInt()
        OverrideUiState(
            loading = false,
            eligible = active != null && active.contract.isFrozen &&
                (active.plan.status == DayStatus.ARMED || ph == Phase.Completed),
            contractId = active?.contract?.id ?: 0,
            dayNumber = active?.plan?.dayNumber ?: 0,
            remainingSeconds = (OverrideUiState.COUNTDOWN_SECONDS - elapsedSec).coerceAtLeast(0),
            typed = text,
            submitting = ph == Phase.Submitting,
            completed = ph == Phase.Completed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OverrideUiState())

    /**
     * Accepts typing only. Swipe keyboards commit a whole word per edit, so up to 12
     * characters at once are allowed (the longest word in the statement is "BREAKING ", 9). A
     * paste of the full statement (31+ characters) is rejected.
     */
    fun onTyped(next: String) {
        val current = typed.value
        if (next.length - current.length > MAX_INSERT_PER_EDIT) {
            viewModelScope.launch { _messages.send("Type it out. Pasting is disabled here.") }
            return
        }
        // Some keyboards ignore the all-caps hint; the words must still be typed exactly.
        typed.value = next.uppercase()
    }

    fun submit() {
        val s = state.value
        if (!s.canSubmit) return
        phase.value = Phase.Submitting
        viewModelScope.launch {
            try {
                // Express the monotonic countdown start on the wall clock for the repository's check.
                val startedAtWall = clock.millis() - (SystemClock.elapsedRealtime() - countdownStartElapsed)
                lock.emergencyOverride(s.contractId, s.dayNumber, s.typed, startedAtWall)
                phase.value = Phase.Completed
            } catch (t: Throwable) {
                phase.value = Phase.Idle
                _messages.send(t.userMessage())
            }
        }
    }

    private companion object {
        const val KEY_START = "override_countdown_start_elapsed"
        const val MAX_INSERT_PER_EDIT = 12
    }
}
