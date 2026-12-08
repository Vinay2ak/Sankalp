package com.vow.app.ui.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.repository.ActiveDay
import com.vow.app.data.repository.LockRepository
import com.vow.app.ui.common.toTelemetry
import com.vow.app.ui.components.TelemetryStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TelemetryUiState(
    val hasContract: Boolean = false,
    val dayNumber: Int = 0,
    val status: TelemetryStatus = TelemetryStatus.STANDBY,
    val totalXp: Int = 0,
    val planning: Boolean = false,
    val overdue: Boolean = false,
)

@HiltViewModel
class ShellViewModel @Inject constructor(
    private val lock: LockRepository,
) : ViewModel() {

    val telemetry: StateFlow<TelemetryUiState> = lock.observeActiveDay()
        .map { it.toTelemetryUi() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TelemetryUiState())

    /** Called on every app resume so a day that rolled over at midnight gets armed. */
    fun onResume() {
        viewModelScope.launch { lock.syncRollover() }
    }

    private fun ActiveDay?.toTelemetryUi(): TelemetryUiState = if (this == null) {
        TelemetryUiState()
    } else {
        TelemetryUiState(
            hasContract = true,
            dayNumber = plan.dayNumber,
            status = plan.status.toTelemetry(),
            totalXp = days.sumOf { it.xpAwarded },
            planning = isPlanning,
            overdue = isOverdue,
        )
    }
}
