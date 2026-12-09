package com.vow.app.ui.editor

import com.vow.app.data.model.TaskWindow
import com.vow.app.data.repository.QuitOutcome

import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.model.formatClockTime
import com.vow.app.data.model.ChecklistPayload
import com.vow.app.data.proof.ProofPhotoStore
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.WorkspaceRepository
import com.vow.app.di.ApplicationScope
import com.vow.app.domain.VerifyTaskUseCase
import com.vow.app.ui.common.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class EditorUiState(
    val loading: Boolean = true,
    val task: TaskWithDetails? = null,
    val plan: DailyPlanEntity? = null,
) {
    val editable: Boolean
        get() = plan != null && plan.status != DayStatus.UNLOCKED && plan.status != DayStatus.SCARRED
    val canDeleteTask: Boolean get() = plan?.status == DayStatus.LOCKED

    /** Once the day is armed a task can't be deleted, but it can be quit. */
    val canQuitTask: Boolean get() = plan?.status == DayStatus.ARMED && task?.gate?.isVerified != true

    /** The task name is part of the promise: it can change only while the day is still being planned. */
    val titleEditable: Boolean get() = plan?.status == DayStatus.LOCKED
    val verifyState: VerifyState
        get() {
            val gate = task?.gate ?: return VerifyState.Unavailable
            return when {
                gate.isVerified -> VerifyState.Verified
                plan?.status == DayStatus.LOCKED -> VerifyState.DayNotArmed
                !editable -> VerifyState.Unavailable
                gate.meetsRequirements() -> VerifyState.Ready
                else -> VerifyState.ProofIncomplete
            }
        }
    val runningTimerId: Long?
        get() = task?.blocks?.firstOrNull {
            it.type == BlockType.TIMER && BlockPayloads.timer(it.payloadJson).isRunning
        }?.id
}

enum class VerifyState { Ready, ProofIncomplete, DayNotArmed, Verified, Unavailable }

sealed interface EditorEvent {
    data class Message(val text: String) : EditorEvent
    data class FocusBlock(val blockId: Long) : EditorEvent
    data class DayUnlocked(val contractId: Long, val dayNumber: Int) : EditorEvent
    data object TaskDeleted : EditorEvent
}

@HiltViewModel
class TaskEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workspace: WorkspaceRepository,
    private val lock: LockRepository,
    private val verifyTask: VerifyTaskUseCase,
    private val photos: ProofPhotoStore,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val taskId: Long = checkNotNull(savedStateHandle.get<Long>("taskId")) { "taskId argument missing" }

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<EditorUiState> = workspace.observeTask(taskId)
        .flatMapLatest { task ->
            if (task == null) {
                flowOf(EditorUiState(loading = false))
            } else {
                lock.observePlan(task.task.dailyPlanId).map { EditorUiState(false, task, it) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EditorUiState())

    /** Monotonic clock for timer faces, ticking 4x per second while the editor is open. */
    val elapsedNow: StateFlow<Long> = flow {
        while (true) {
            emit(SystemClock.elapsedRealtime())
            delay(TICK_MS)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SystemClock.elapsedRealtime())

    // ── Auto-save ────────────────────────────────────────────────────────
    // Writes run on the application scope, so typing right before leaving the screen still
    // lands in Room. Structural edits flush pending text first, so they always see fresh content.

    private class PendingWrite(val job: Job, val action: suspend () -> Unit)

    private val pending = ConcurrentHashMap<String, PendingWrite>()

    private fun debounceWrite(key: String, action: suspend () -> Unit) {
        pending.remove(key)?.job?.cancel()
        lateinit var entry: PendingWrite
        val job = appScope.launch(start = CoroutineStart.LAZY) {
            delay(AUTOSAVE_DEBOUNCE_MS)
            runWrite(action)
            pending.remove(key, entry)
        }
        entry = PendingWrite(job, action)
        pending[key] = entry
        job.start()
    }

    private suspend fun flushPending() {
        pending.entries.toList().forEach { (key, entry) ->
            if (pending.remove(key, entry)) {
                entry.job.cancel()
                runWrite(entry.action)
            }
        }
    }

    private suspend fun runWrite(action: suspend () -> Unit) {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.send(EditorEvent.Message(e.userMessage()))
        }
    }

    private val finishedSessions = ConcurrentHashMap.newKeySet<Long>()

    init {
        // Auto-complete timers that reach their planned length, even if the face is off screen.
        viewModelScope.launch {
            combine(state, elapsedNow) { s, now -> s to now }.collect { (s, now) ->
                s.task?.blocks?.forEach { block ->
                    if (block.type != BlockType.TIMER) return@forEach
                    val p = BlockPayloads.timer(block.payloadJson)
                    if (!p.isRunning && p.hasWindow && s.editable && s.runningTimerId == null &&
                        autoStarted.add(block.id) && windowState(p) == WindowState.Open
                    ) {
                        startTimer(block.id)
                    }
                    val start = p.startedAtElapsedMillis ?: return@forEach
                    if (now >= start && now - start >= p.plannedMinutes * 60_000L) {
                        finishTimer(block, completed = true)
                    }
                }
            }
        }
    }

    // ── Text & structure ────────────────────────────────────────────────

    fun onTitleChange(title: String) {
        if (title.isBlank() || !state.value.titleEditable) return
        debounceWrite("title") { workspace.renameTask(taskId, title) }
    }

    fun onBlockTextChange(blockId: Long, text: String) {
        debounceWrite("block:$blockId") { workspace.updateBlockContent(blockId, text) }
    }

    fun onChecklistChange(blockId: Long, payload: ChecklistPayload) {
        debounceWrite("checklist:$blockId") { workspace.updateChecklist(blockId, payload) }
    }

    fun onTodoToggle(blockId: Long, checked: Boolean) = guarded {
        workspace.setBlockChecked(blockId, checked)
    }

    /** Slash command picked on [blockId]: drop the "/query" text and convert in place. */
    fun applySlashCommand(blockId: Long, type: BlockType, remainingText: String) = guarded {
        pending.remove("block:$blockId")?.job?.cancel()
        workspace.updateBlockContent(blockId, remainingText)
        workspace.convertBlock(blockId, type)
        _events.send(EditorEvent.FocusBlock(blockId))
    }

    /** Enter in a line block: split at the cursor, carrying [carriedText] into a new block below. */
    fun insertBlockAfter(blockId: Long, type: BlockType, carriedText: String = "") = guarded {
        flushPending()
        val blocks = state.value.task?.blocks.orEmpty()
        val index = blocks.indexOfFirst { it.id == blockId }
        val newId = workspace.addBlock(taskId, type, position = if (index < 0) null else index + 1, content = carriedText)
        _events.send(EditorEvent.FocusBlock(newId))
    }

    fun appendBlock(type: BlockType) = guarded {
        flushPending()
        val newId = workspace.addBlock(taskId, type)
        _events.send(EditorEvent.FocusBlock(newId))
    }

    fun moveBlock(blockId: Long, toIndex: Int) = guarded {
        flushPending()
        workspace.moveBlock(blockId, toIndex)
    }

    fun deleteBlock(blockId: Long) = guarded {
        pending.remove("block:$blockId")?.job?.cancel()
        pending.remove("checklist:$blockId")?.job?.cancel()
        workspace.deleteBlock(blockId)
    }

    fun quitTask() = guarded {
        pending.values.forEach { it.job.cancel() }
        pending.clear()
        val outcome = workspace.quitTask(taskId)
        _events.send(
            EditorEvent.Message(
                when (outcome) {
                    QuitOutcome.DayEnded -> "Task quit. No tasks left, so today has ended and your blocked apps are free."
                    is QuitOutcome.DayDone -> "Task quit. Every other task is done, so today is unlocked and your apps are free."
                    is QuitOutcome.TasksLeft -> "Task quit. ${outcome.unfinished} task${if (outcome.unfinished == 1) "" else "s"} left, so apps stay blocked until ${if (outcome.unfinished == 1) "it is" else "they are"} done."
                },
            ),
        )
        _events.send(EditorEvent.TaskDeleted)
    }

    fun deleteTask() = guarded {
        pending.values.forEach { it.job.cancel() }
        pending.clear()
        workspace.deleteTask(taskId)
        _events.send(EditorEvent.TaskDeleted)
    }

    // ── Focus Timer ─────────────────────────────────────────────────────

    fun startTimer(blockId: Long) = guarded {
        val s = state.value
        if (!s.editable) return@guarded
        if (s.runningTimerId != null && s.runningTimerId != blockId) {
            _events.send(EditorEvent.Message("Another focus timer is already running."))
            return@guarded
        }
        val block = s.task?.blocks?.firstOrNull { it.id == blockId } ?: return@guarded
        val p = BlockPayloads.timer(block.payloadJson)
        if (p.isRunning) return@guarded
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        if (p.hasWindow) {
            when (windowState(p)) {
                WindowState.Before -> {
                    _events.send(EditorEvent.Message("Starts at ${formatClockTime(p.windowStartMin!!)}. Not yet."))
                    return@guarded
                }
                WindowState.After -> {
                    _events.send(EditorEvent.Message("This task's time window is over."))
                    return@guarded
                }
                WindowState.Open -> Unit
            }
            // The session counts from the window start (or from now after a manual stop) and
            // always ends at the window end.
            // Minutes count from the window's own day, so a window past midnight keeps going.
            val zone = java.time.ZoneId.systemDefault()
            val nowMin = TaskWindow.minuteInWindowDay(wall, p.windowDay, zone)
            val fromMin = if (p.creditedMinutes == 0) p.windowStartMin!! else nowMin
            val midnight = TaskWindow.dayStartMillis(wall, p.windowDay, zone)
            val backMs = if (fromMin == nowMin && p.creditedMinutes > 0) 0L
                else (wall - (midnight + fromMin * 60_000L)).coerceIn(0L, elapsed)
            val planned = (p.windowEndMin!! - fromMin).coerceAtLeast(1)
            workspace.updateBlockPayload(
                blockId,
                BlockPayloads.encodeTimer(
                    p.copy(plannedMinutes = planned, startedAtWallMillis = wall - backMs, startedAtElapsedMillis = elapsed - backMs),
                ),
            )
            return@guarded
        }
        workspace.updateBlockPayload(
            blockId,
            BlockPayloads.encodeTimer(p.copy(startedAtWallMillis = wall, startedAtElapsedMillis = elapsed)),
        )
    }

    private val autoStarted = ConcurrentHashMap.newKeySet<Long>()

    private fun windowState(p: com.vow.app.data.model.TimerPayload): WindowState =
        when (TaskWindow.state(p, System.currentTimeMillis(), java.time.ZoneId.systemDefault())) {
            TaskWindow.State.Before -> WindowState.Before
            TaskWindow.State.Open -> WindowState.Open
            TaskWindow.State.After -> WindowState.After
        }

    private enum class WindowState { Before, Open, After }

    fun stopTimer(blockId: Long) = guarded {
        val block = state.value.task?.blocks?.firstOrNull { it.id == blockId } ?: return@guarded
        finishTimer(block, completed = false)
    }

    fun setTimerMinutes(blockId: Long, minutes: Int) = guarded {
        val block = state.value.task?.blocks?.firstOrNull { it.id == blockId } ?: return@guarded
        val p = BlockPayloads.timer(block.payloadJson)
        if (p.isRunning || p.hasWindow) return@guarded
        workspace.updateBlockPayload(blockId, BlockPayloads.encodeTimer(p.copy(plannedMinutes = minutes)))
    }

    /**
     * Credits whole minutes actually elapsed on the monotonic clock (capped at the plan).
     * A session whose monotonic start is in the future (the device rebooted) is void.
     */
    private suspend fun finishTimer(block: TaskBlockEntity, completed: Boolean) {
        val p = BlockPayloads.timer(block.payloadJson)
        val start = p.startedAtElapsedMillis ?: return
        if (!finishedSessions.add(start)) return

        val now = SystemClock.elapsedRealtime()
        val voided = now < start
        val minutes = if (voided) 0 else ((now - start) / 60_000L).toInt().coerceAtMost(p.plannedMinutes)
        val stopped = p.copy(
            startedAtWallMillis = null,
            startedAtElapsedMillis = null,
            creditedMinutes = p.creditedMinutes + minutes,
        )
        try {
            workspace.finishFocusSession(block.id, BlockPayloads.encodeTimer(stopped), minutes)
            val text = when {
                voided -> "Focus session voided: the device restarted mid-session."
                completed -> "Focus block complete: +$minutes min credited."
                minutes > 0 -> "Stopped early: +$minutes min credited."
                else -> "Stopped under a minute. Nothing credited."
            }
            _events.send(EditorEvent.Message(text))
        } catch (e: CancellationException) {
            finishedSessions.remove(start)
            throw e
        } catch (e: Exception) {
            // Not retried: a rule violation (for example the day closed) would fail on every tick.
            _events.send(EditorEvent.Message(e.userMessage()))
        }
    }

    // ── Photo proof ─────────────────────────────────────────────────────

    fun newCaptureTarget(): ProofPhotoStore.CaptureTarget = photos.newCaptureTarget(taskId)

    fun onPhotoCaptured(path: String, success: Boolean) = guarded {
        if (success && photos.isCaptured(path)) {
            workspace.attachProofArtifact(taskId, photos.toArtifactUri(path))
            _events.send(EditorEvent.Message("Photo proof attached."))
        } else {
            photos.isCaptured(path) // deletes an empty placeholder file
            _events.send(EditorEvent.Message("No photo captured."))
        }
    }

    fun reportCameraUnavailable() = guarded {
        _events.send(EditorEvent.Message("No camera app is available for photo proof."))
    }

    suspend fun loadThumbnail(artifactUri: String, maxPx: Int): ImageBitmap? = photos.loadThumbnail(artifactUri, maxPx)

    // ── Verification ────────────────────────────────────────────────────

    fun verify() = guarded {
        flushPending()
        when (val outcome = verifyTask(taskId)) {
            VerifyTaskUseCase.Outcome.TaskVerified ->
                _events.send(EditorEvent.Message("Task verified."))
            is VerifyTaskUseCase.Outcome.DayUnlocked ->
                _events.send(EditorEvent.DayUnlocked(outcome.contractId, outcome.dayNumber))
        }
    }

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(EditorEvent.Message(e.userMessage()))
            }
        }
    }

    private companion object {
        const val AUTOSAVE_DEBOUNCE_MS = 150L
        const val TICK_MS = 250L
    }
}
