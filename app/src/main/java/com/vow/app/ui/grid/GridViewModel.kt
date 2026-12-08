package com.vow.app.ui.grid

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.EmergencyOverrideEntity
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.repository.ActiveDay
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.WorkspaceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class GridUiState(
    val loading: Boolean = true,
    val active: ActiveDay? = null,
    val overrides: List<EmergencyOverrideEntity> = emptyList(),
    val selectedDay: Int = 1,
    val selectedTasks: List<TaskWithDetails> = emptyList(),
) {
    val cleanDays: Int get() = active?.days?.count { it.status == DayStatus.UNLOCKED } ?: 0
    val scars: Int get() = active?.days?.count { it.status == DayStatus.SCARRED } ?: 0
    val totalXp: Int get() = active?.days?.sumOf { it.xpAwarded } ?: 0
}

@HiltViewModel
class GridViewModel @Inject constructor(
    lock: LockRepository,
    private val workspace: WorkspaceRepository,
) : ViewModel() {

    private val selection = MutableStateFlow<Int?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<GridUiState> = lock.observeActiveDay()
        .flatMapLatest { active ->
            if (active == null) {
                flowOf(GridUiState(loading = false))
            } else {
                combine(lock.observeOverrides(active.contract.id), selection) { overrides, selected ->
                    overrides to (selected ?: active.plan.dayNumber)
                }.flatMapLatest { (overrides, day) ->
                    val plan = active.days.first { it.dayNumber == day }
                    workspace.observeTasksForDay(plan.id).map { tasks ->
                        GridUiState(false, active, overrides, day, tasks)
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridUiState())

    fun select(dayNumber: Int) {
        selection.value = dayNumber
    }
}
