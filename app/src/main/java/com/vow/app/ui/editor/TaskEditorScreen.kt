package com.vow.app.ui.editor

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.components.GateMeter
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import kotlinx.coroutines.launch

@Composable
fun TaskEditorScreen(
    onBack: () -> Unit,
    onDayUnlocked: (contractId: Long, dayNumber: Int) -> Unit,
    vm: TaskEditorViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val elapsed = vm.elapsedNow.collectAsStateWithLifecycle()
    val snackbar = LocalVowSnackbar.current
    val scope = rememberCoroutineScope()
    var focusTarget by remember { mutableStateOf<Long?>(null) }
    val latestOnBack by rememberUpdatedState(onBack)
    val latestOnUnlocked by rememberUpdatedState(onDayUnlocked)

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is EditorEvent.Message -> scope.launch { snackbar.showSnackbar(event.text) }
                is EditorEvent.FocusBlock -> focusTarget = event.blockId
                is EditorEvent.DayUnlocked -> latestOnUnlocked(event.contractId, event.dayNumber)
                EditorEvent.TaskDeleted -> latestOnBack()
            }
        }
    }

    var capturePath by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        capturePath?.let { vm.onPhotoCaptured(it, ok) }
        capturePath = null
    }

    val callbacks = remember(vm) {
        BlockCallbacks(
            onText = vm::onBlockTextChange,
            onSlash = vm::applySlashCommand,
            onEnter = vm::insertBlockAfter,
            onTodo = vm::onTodoToggle,
            onChecklist = vm::onChecklistChange,
            onTimerStart = vm::startTimer,
            onTimerStop = vm::stopTimer,
            onTimerMinutes = vm::setTimerMinutes,
            onCapturePhoto = {
                val target = vm.newCaptureTarget()
                capturePath = target.file.absolutePath
                try {
                    camera.launch(target.contentUri)
                } catch (_: ActivityNotFoundException) {
                    capturePath = null
                    vm.reportCameraUnavailable()
                }
            },
            loadThumbnail = { uri -> vm.loadThumbnail(uri, 720) },
            onFocusConsumed = { focusTarget = null },
        )
    }

    if (state.loading) return
    val task = state.task
    if (task == null) {
        LaunchedEffect(Unit) { latestOnBack() }
        return
    }

    Column(Modifier.fillMaxSize()) {
        EditorHeader(
            canDeleteTask = state.canDeleteTask,
            canQuitTask = state.canQuitTask,
            taskTitle = task.task.title,
            onBack = onBack,
            onDelete = vm::deleteTask,
            onQuit = vm::quitTask,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = T.Space.lg, vertical = T.Space.sm),
            verticalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            TitleField(task.task.id, task.task.title, state.titleEditable, vm::onTitleChange)

            if (!state.editable) {
                Text(
                    "DAY CLOSED · READ ONLY",
                    style = VowTextStyles.telemetry,
                    color = T.TextSecondary,
                )
            }

            ReorderableBlocks(
                blocks = task.blocks,
                enabled = state.editable,
                onMove = vm::moveBlock,
            ) { block, index, handle, dragging ->
                BlockRow(
                    block = block,
                    index = index,
                    count = task.blocks.size,
                    gate = task.gate,
                    editable = state.editable,
                    dragging = dragging,
                    handleModifier = handle,
                    focusTarget = focusTarget,
                    nowProvider = { elapsed.value },
                    callbacks = callbacks,
                    onMove = vm::moveBlock,
                    onDelete = vm::deleteBlock,
                )
            }

            if (state.editable) {
                Text(
                    "+  Type '/' for commands",
                    style = VowTextStyles.note,
                    color = T.TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { vm.appendBlock(BlockType.TEXT) }
                        .padding(vertical = T.Space.md),
                )
            }
            Spacer(Modifier.height(T.Space.xxl))
        }
        ProofGateBar(gate = task.gate, verifyState = state.verifyState, onVerify = vm::verify)
    }
}

@Composable
private fun EditorHeader(
    canDeleteTask: Boolean,
    canQuitTask: Boolean,
    taskTitle: String,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onQuit: () -> Unit,
) {
    var confirmQuit by rememberSaveable { mutableStateOf(false) }
    if (confirmQuit) {
        QuitTaskDialog(taskTitle, onConfirm = { confirmQuit = false; onQuit() }, onDismiss = { confirmQuit = false })
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = T.Space.sm, vertical = T.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "← TODAY",
            style = VowTextStyles.telemetry,
            color = T.TextSecondary,
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onBack)
                .padding(T.Space.md),
        )
        Spacer(Modifier.weight(1f))
        if (canDeleteTask) {
            Text(
                "DELETE TASK",
                style = VowTextStyles.telemetry,
                color = T.Amber,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onDelete)
                    .padding(T.Space.md),
            )
        }
        if (canQuitTask) {
            Text(
                "QUIT TASK",
                style = VowTextStyles.telemetry,
                color = T.Amber,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = { confirmQuit = true })
                    .padding(T.Space.md),
            )
        }
    }
}

/** Asks before quitting: a quit task is gone, and earns no XP. */
@Composable
fun QuitTaskDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quit this task?") },
        text = {
            Text(
                "\"$title\" will be removed from today and earns no XP. " +
                    "If no unfinished task is left, today ends and your blocked apps are released.",
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onConfirm) { Text("Quit task", color = T.Vermilion) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Keep it") }
        },
    )
}

@Composable
private fun TitleField(taskId: Long, title: String, editable: Boolean, onChange: (String) -> Unit) {
    var value by remember(taskId) { mutableStateOf(title) }
    BasicTextField(
        value = value,
        onValueChange = {
            val single = it.replace('\n', ' ')
            value = single
            onChange(single)
        },
        enabled = editable,
        textStyle = MaterialTheme.typography.headlineMedium.copy(color = T.TextPrimary),
        cursorBrush = SolidColor(T.Vermilion),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Column with long-press drag-to-reorder. Neighbours slide aside on a damped spring while
 * dragging; the new order commits to Room on release.
 */
@Composable
private fun ReorderableBlocks(
    blocks: List<TaskBlockEntity>,
    enabled: Boolean,
    onMove: (blockId: Long, toIndex: Int) -> Unit,
    itemContent: @Composable (block: TaskBlockEntity, index: Int, handle: Modifier, dragging: Boolean) -> Unit,
) {
    val spacingPx = with(LocalDensity.current) { T.Space.sm.toPx() }
    val haptics = LocalHapticFeedback.current
    val latestOnMove by rememberUpdatedState(onMove)

    var order by remember(blocks) { mutableStateOf(blocks) }
    val heights = remember { mutableStateMapOf<Long, Int>() }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }

    fun targetIndex(from: Int): Int {
        var target = from
        var acc = 0f
        if (dragDy > 0) {
            for (i in from + 1 until order.size) {
                val h = (heights[order[i].id] ?: 0) + spacingPx
                if (dragDy > acc + h / 2f) {
                    target = i
                    acc += h
                } else {
                    break
                }
            }
        } else if (dragDy < 0) {
            for (i in from - 1 downTo 0) {
                val h = (heights[order[i].id] ?: 0) + spacingPx
                if (-dragDy > acc + h / 2f) {
                    target = i
                    acc += h
                } else {
                    break
                }
            }
        }
        return target
    }

    fun commit() {
        val id = draggingId
        if (id != null) {
            val from = order.indexOfFirst { it.id == id }
            val to = if (from >= 0) targetIndex(from) else from
            if (from >= 0 && to != from) {
                order = order.toMutableList().apply { add(to, removeAt(from)) }
                latestOnMove(id, to)
            }
        }
        draggingId = null
        dragDy = 0f
    }

    val fromIndex = order.indexOfFirst { it.id == draggingId }
    val target = if (fromIndex >= 0) targetIndex(fromIndex) else -1
    val draggedExtent = (draggingId?.let { heights[it] } ?: 0) + spacingPx

    Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        order.forEachIndexed { index, block ->
            key(block.id) {
                val isDragging = block.id == draggingId
                val shift = when {
                    fromIndex < 0 || isDragging -> 0f
                    target > fromIndex && index in (fromIndex + 1)..target -> -draggedExtent
                    target < fromIndex && index in target until fromIndex -> draggedExtent
                    else -> 0f
                }
                val shiftAnim = remember { Animatable(0f) }
                val idle = draggingId == null
                LaunchedEffect(shift, idle) {
                    if (idle) {
                        shiftAnim.snapTo(0f)
                    } else {
                        shiftAnim.animateTo(shift, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                    }
                }

                val handle = if (!enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(block.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingId = block.id
                                dragDy = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragDy += amount.y
                            },
                            onDragEnd = { commit() },
                            onDragCancel = {
                                draggingId = null
                                dragDy = 0f
                            },
                        )
                    }
                }

                Box(
                    Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = when {
                                block.id == draggingId -> dragDy
                                draggingId == null -> 0f
                                else -> shiftAnim.value
                            }
                        }
                        .onSizeChanged { heights[block.id] = it.height },
                ) {
                    itemContent(block, index, handle, isDragging)
                }
            }
        }
    }
}

@Composable
private fun BlockRow(
    block: TaskBlockEntity,
    index: Int,
    count: Int,
    gate: ProofGateEntity?,
    editable: Boolean,
    dragging: Boolean,
    handleModifier: Modifier,
    focusTarget: Long?,
    nowProvider: () -> Long,
    callbacks: BlockCallbacks,
    onMove: (Long, Int) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var actionsOpen by remember(block.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (dragging) T.Elevated else Color.Transparent, RoundedCornerShape(T.ControlRadius)),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (editable) {
                DragHandle(handleModifier, onTap = { actionsOpen = !actionsOpen })
            }
            Box(Modifier.weight(1f)) {
                BlockBody(block, gate, editable, focusTarget, nowProvider, callbacks)
            }
        }
        if (actionsOpen && editable) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, top = T.Space.xs),
                horizontalArrangement = Arrangement.spacedBy(T.Space.sm),
            ) {
                VowButton("Up", onClick = { onMove(block.id, index - 1); actionsOpen = false }, kind = VowButtonKind.Secondary, enabled = index > 0)
                VowButton("Down", onClick = { onMove(block.id, index + 1); actionsOpen = false }, kind = VowButtonKind.Secondary, enabled = index < count - 1)
                VowButton("Delete", onClick = { onDelete(block.id); actionsOpen = false }, kind = VowButtonKind.Warning)
            }
        }
    }
}

/** 2×3 dot grip. Tap opens block actions; long-press and drag reorders. */
@Composable
private fun DragHandle(dragModifier: Modifier, onTap: () -> Unit) {
    Box(
        Modifier
            .size(width = 28.dp, height = 36.dp)
            .semantics {
                contentDescription = "Block actions. Long-press and drag to reorder."
                onClick { onTap(); true }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
            .then(dragModifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 8.dp, height = 14.dp)) {
            val r = 1.5.dp.toPx()
            for (col in 0..1) {
                for (row in 0..2) {
                    drawCircle(
                        color = T.TextMuted,
                        radius = r,
                        center = Offset(r + col * (size.width - 2 * r), r + row * (size.height - 2 * r) / 2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProofGateBar(gate: ProofGateEntity?, verifyState: VerifyState, onVerify: () -> Unit) {
    if (gate == null) return
    Column(
        Modifier
            .fillMaxWidth()
            .background(T.Surface),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(T.Hairline)
                .background(T.HairlineBorder),
        )
        Column(
            Modifier.padding(T.Space.lg),
            verticalArrangement = Arrangement.spacedBy(T.Space.sm),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
                GateMeter("Focus", gate.loggedFocusMinutes, gate.requiredFocusMinutes, "MIN", Modifier.weight(1f))
                GateMeter("Notes", gate.currentWordCount, gate.minWordCount, "W", Modifier.weight(1f), optional = true)
            }
            if (gate.requiresArtifact) {
                Text(
                    if (gate.artifactUri != null) "PHOTO PROOF · CAPTURED" else "PHOTO PROOF · REQUIRED",
                    style = VowTextStyles.telemetry,
                    color = if (gate.artifactUri != null) T.Emerald else T.Vermilion,
                )
            }
            VowButton(
                text = when (verifyState) {
                    VerifyState.Ready -> "Verify task"
                    VerifyState.ProofIncomplete -> "Complete proof to verify"
                    VerifyState.DayNotArmed -> "Arm contract to verify"
                    VerifyState.Verified -> "Verified"
                    VerifyState.Unavailable -> "Day closed"
                },
                onClick = onVerify,
                kind = VowButtonKind.Positive,
                enabled = verifyState == VerifyState.Ready,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
