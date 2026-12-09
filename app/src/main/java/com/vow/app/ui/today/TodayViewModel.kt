package com.vow.app.ui.today

import com.vow.app.data.model.TaskWindow
import com.vow.app.data.repository.QuitOutcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.repository.ActiveDay
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.WorkspaceRepository
import com.vow.app.ui.common.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TodayUiState(
    val loading: Boolean = true,
    val active: ActiveDay? = null,
    val tasks: List<TaskWithDetails> = emptyList(),
) {
    val verifiedCount: Int get() = tasks.count { it.gate?.isVerified == true }
    val dayClosed: Boolean
        get() = active?.plan?.status == DayStatus.UNLOCKED || active?.plan?.status == DayStatus.SCARRED
    val canArm: Boolean get() = active?.isPlanning == true && tasks.isNotEmpty()
}

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val lock: LockRepository,
    private val workspace: WorkspaceRepository,
) : ViewModel() {

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<TodayUiState> = lock.observeActiveDay()
        .flatMapLatest { active ->
            if (active == null) {
                flowOf(TodayUiState(loading = false))
            } else {
                workspace.observeTasksForDay(active.plan.id).map { TodayUiState(false, active, it) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun addTask(points: List<String>, startMin: Int, endMin: Int, minWords: Int, requiresPhoto: Boolean, color: Int) = guarded {
        val plan = state.value.active?.plan ?: return@guarded
        val clean = points.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return@guarded
        val title = clean.first().let { if (it.length > 60) it.take(57) + "…" else it }
        if (!TaskWindow.isValid(startMin, endMin)) {
            _messages.send("Start and end time can't be the same.")
            return@guarded
        }
        val end = TaskWindow.endFor(startMin, endMin)
        workspace.createTask(plan.id, title, end - startMin, minWords, requiresPhoto, startMin, end, clean, color)
        _messages.send("Task added to Day ${plan.dayNumber}.")
    }

    fun quitTask(taskId: Long) = guarded {
        val outcome = workspace.quitTask(taskId)
        _messages.send(
            when (outcome) {
            QuitOutcome.DayEnded -> "Task quit. No tasks left, so today has ended and your blocked apps are free."
            is QuitOutcome.DayDone -> "Task quit. Every other task is done, so today is unlocked and your apps are free."
            is QuitOutcome.TasksLeft -> "Task quit. ${outcome.unfinished} task${if (outcome.unfinished == 1) "" else "s"} left, so apps stay blocked until ${if (outcome.unfinished == 1) "it is" else "they are"} done."
        },
        )
    }

    fun deleteTask(taskId: Long) = guarded {
        workspace.deleteTask(taskId)
        _messages.send("Task removed.")
    }

    fun armContract() = guarded {
        val contract = state.value.active?.contract ?: return@guarded
        lock.armContract(contract.id)
        _messages.send("Contract armed. Day 1 is live and the plan is frozen.")
    }

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (t: Throwable) {
                _messages.send(t.userMessage())
            }
        }
    }
}
