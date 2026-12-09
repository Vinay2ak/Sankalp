package com.vow.app.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.ui.common.CollectMessages
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.common.toTelemetry
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.components.GateMeter
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.NumberStepper
import com.vow.app.ui.components.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vow.app.ui.components.VowButton
import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.model.formatClockTime
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.border
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.components.VowTextField
import com.vow.app.ui.components.VowToggleRow
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

@Composable
fun TodayScreen(
    onOpenTask: (Long) -> Unit,
    onOpenShield: () -> Unit,
    onOpenReward: (contractId: Long, dayNumber: Int) -> Unit,
    vm: TodayViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    CollectMessages(vm.messages, LocalVowSnackbar.current)
    var confirmArm by rememberSaveable { mutableStateOf(false) }

    if (state.loading) return

    val active = state.active
    if (active == null) {
        NoContract(onOpenShield)
        return
    }
    val plan = active.plan

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.md),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
                // The lock state already shows in the top bar's pill; no second pill here.
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Day ${plan.dayNumber}", style = MaterialTheme.typography.displayMedium)
                    Text("  of 30", style = MaterialTheme.typography.titleMedium, color = T.TextSecondary)
                }
                Text(active.contract.goal, style = MaterialTheme.typography.bodyLarge, color = T.TextSecondary)
            }
        }

        if (active.isPlanning) {
            item(key = "arm") {
                HairlinePanel(Modifier.fillMaxWidth(), accent = T.Vermilion) {
                    Text("PLAN-FREEZE CONTRACT", style = VowTextStyles.telemetry, color = T.Vermilion)
                    Text(
                        "Plan Day 1 below, then arm. Arming freezes your goal for " +
                            "30 days, and Day 1 starts immediately.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.TextSecondary,
                    )
                    VowButton(
                        text = if (state.tasks.isEmpty()) "Add a task to arm" else "Arm contract",
                        onClick = { confirmArm = true },
                        enabled = state.canArm,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (active.isOverdue) {
            item(key = "overdue") {
                HairlinePanel(Modifier.fillMaxWidth(), accent = T.Vermilion) {
                    Text("OVERDUE", style = VowTextStyles.telemetry, color = T.Vermilion)
                    Text(
                        "Day ${plan.dayNumber} is still on active duty. The lock stays armed until its proof gates " +
                            "pass. Day ${active.calendarDay} starts after that.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.TextSecondary,
                    )
                }
            }
        }

        when (plan.status) {
            DayStatus.UNLOCKED -> item(key = "unlocked") {
                HairlinePanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpenReward(plan.contractId, plan.dayNumber) },
                    elevated = true,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.md)) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .background(T.EmeraldWash, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✓", color = T.Emerald, style = MaterialTheme.typography.titleMedium)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Day ${plan.dayNumber} done. Apps are open.", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Enjoy your free time. See tomorrow's plan",
                                style = MaterialTheme.typography.bodyMedium,
                                color = T.TextSecondary,
                            )
                        }
                        Text("›", style = MaterialTheme.typography.headlineSmall, color = T.TextSecondary)
                    }
                }
            }
            DayStatus.SCARRED -> item(key = "scarred") {
                HairlinePanel(Modifier.fillMaxWidth(), accent = T.Amber) {
                    Text("DAY ${plan.dayNumber.twoDigits()} SCARRED", style = VowTextStyles.telemetry, color = T.Amber)
                    Text(
                        "Emergency override used. Today is closed. " +
                            "The amber scar stays on your grid.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.TextSecondary,
                    )
                }
            }
            else -> Unit
        }

        item(key = "tasks-label") {
            SectionLabel("Today's tasks · ${state.verifiedCount} of ${state.tasks.size} done")
        }

        if (state.tasks.isEmpty()) {
            item(key = "empty") {
                Text(
                    "No tasks yet. Each task is verified once its scheduled time is done. Notes are optional.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.TextSecondary,
                )
            }
        }

        items(state.tasks, key = { it.task.id }) { task ->
            TaskRow(
                task = task,
                canDelete = plan.status == DayStatus.LOCKED,
                canQuit = plan.status == DayStatus.ARMED && task.gate?.isVerified != true,
                onOpen = { onOpenTask(task.task.id) },
                onDelete = { vm.deleteTask(task.task.id) },
                onQuit = { vm.quitTask(task.task.id) },
            )
        }

        if (!state.dayClosed) {
            item(key = "add") { AddTaskPanel(taskCount = state.tasks.size, onAdd = vm::addTask) }
            item(key = "block-apps") { com.vow.app.ui.shield.TodayBlockApps() }
        }
    }

    if (confirmArm) {
        AlertDialog(
            onDismissRequest = { confirmArm = false },
            containerColor = T.Elevated,
            titleContentColor = T.TextPrimary,
            textContentColor = T.TextSecondary,
            title = { Text("Arm the 30-day contract?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "This cannot be undone. Your goal freezes for 30 days, " +
                        "the contract can no longer be deleted, and Day 1's lock arms now.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                VowButton("Arm now", onClick = { confirmArm = false; vm.armContract() })
            },
            dismissButton = {
                VowButton("Not yet", onClick = { confirmArm = false }, kind = VowButtonKind.Secondary)
            },
        )
    }
}

@Composable
private fun NoContract(onOpenShield: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HairlinePanel(Modifier.width(320.dp)) {
            Text("NO CONTRACT", style = VowTextStyles.telemetry, color = T.TextSecondary)
            Text("Write your 30-day vow.", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Set a goal. Then plan Day 1.",
                style = MaterialTheme.typography.bodyMedium,
                color = T.TextSecondary,
            )
            VowButton("Set up contract", onClick = onOpenShield, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskWithDetails,
    canDelete: Boolean,
    canQuit: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onQuit: () -> Unit,
) {
    var confirmQuit by rememberSaveable { mutableStateOf(false) }
    if (confirmQuit) {
        com.vow.app.ui.editor.QuitTaskDialog(
            title = task.task.title,
            onConfirm = { confirmQuit = false; onQuit() },
            onDismiss = { confirmQuit = false },
        )
    }
    val gate = task.gate
    val verified = gate?.isVerified == true
    HairlinePanel(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            Text(task.task.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val (chip, chipColor, chipFill) = when {
                verified -> Triple("Done", T.Emerald, T.EmeraldWash)
                gate?.meetsRequirements() == true -> Triple("Ready to verify", T.Accent, T.AccentWash)
                else -> Triple("In progress", T.TextSecondary, T.Elevated)
            }
            Text(
                chip,
                style = MaterialTheme.typography.labelMedium,
                color = chipColor,
                modifier = Modifier
                    .background(chipFill, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        val notePayload = task.blocks.firstOrNull { it.type == BlockType.CHECKLIST }
            ?.let { BlockPayloads.checklist(it.payloadJson) }
        val notePoints = notePayload?.items.orEmpty()
        val noteColor = NoteColors[(notePayload?.color ?: 0).mod(NoteColors.size)]
        if (notePoints.size > 1) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(noteColor.wash, T.Elevated)),
                        RoundedCornerShape(10.dp),
                    )
                    .border(1.dp, noteColor.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                notePoints.forEach { item ->
                    Text(
                        (if (item.checked) "✓ " else "• ") + item.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StickyInk.copy(alpha = if (item.checked) 0.5f else 1f),
                    )
                }
            }
        }
        val window = task.blocks.firstOrNull { it.type == BlockType.TIMER }
            ?.let { BlockPayloads.timer(it.payloadJson) }?.takeIf { it.hasWindow }
        if (window != null) {
            Text(
                com.vow.app.data.model.formatWindow(window.windowStartMin!!, window.windowEndMin!!),
                style = VowTextStyles.telemetry,
                color = T.Accent,
            )
        }
        if (gate != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
                GateMeter("Focus", gate.loggedFocusMinutes, gate.requiredFocusMinutes, "MIN", Modifier.weight(1f))
                GateMeter("Notes", gate.currentWordCount, gate.minWordCount, "W", Modifier.weight(1f), optional = true)
            }
            if (gate.requiresArtifact) {
                Text(
                    if (gate.artifactUri != null) "PHOTO PROOF · CAPTURED" else "PHOTO PROOF · REQUIRED",
                    style = VowTextStyles.telemetry,
                    color = if (gate.artifactUri != null) T.Emerald else T.TextSecondary,
                )
            }
        }
        if (canDelete) {
            Text(
                "REMOVE",
                style = VowTextStyles.telemetry,
                color = T.TextSecondary,
                modifier = Modifier.clickable(role = Role.Button, onClick = onDelete),
            )
        }
        if (canQuit) {
            Text(
                "QUIT TASK",
                style = VowTextStyles.telemetry,
                color = T.Amber,
                modifier = Modifier.clickable(role = Role.Button, onClick = { confirmQuit = true }),
            )
        }
    }
}

@Composable
private fun AddTaskPanel(taskCount: Int, onAdd: (List<String>, Int, Int, Int, Boolean, Int) -> Unit) {
    var color by rememberSaveable(taskCount) { mutableIntStateOf(taskCount % NoteColors.size) }
    var open by rememberSaveable { mutableStateOf(false) }
    var points by rememberSaveable { mutableStateOf(listOf("")) }
    var startMin by rememberSaveable { mutableIntStateOf(8 * 60) }
    var endMin by rememberSaveable { mutableIntStateOf(12 * 60) }
    var words by rememberSaveable { mutableIntStateOf(80) }
    var photo by rememberSaveable { mutableStateOf(false) }

    if (!open) {
        VowButton("+ Add task", onClick = { open = true }, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
        return
    }

    HairlinePanel(Modifier.fillMaxWidth(), active = true, verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        Text("NEW TASK", style = VowTextStyles.telemetry, color = T.TextSecondary)
        StickyNote(points, { points = it }, color, { color = it })
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            TimeField("Start time", startMin, { startMin = it }, Modifier.weight(1f))
            TimeField("End time", endMin, { endMin = it }, Modifier.weight(1f))
        }
        val windowOk = com.vow.app.data.model.TaskWindow.isValid(startMin, endMin)
        Text(
            if (windowOk) {
                val minutes = com.vow.app.data.model.TaskWindow.durationMinutes(startMin, endMin)
                "Focus runs ${com.vow.app.data.model.formatWindow(startMin, com.vow.app.data.model.TaskWindow.endFor(startMin, endMin))} " +
                    "(${minutes / 60}h ${minutes % 60}m). It starts on its own at the start time."
            } else {
                "Start and end time can't be the same."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (windowOk) T.TextSecondary else T.Vermilion,
        )
        NumberStepper("Note words goal (optional)", words, { words = it }, 10..1000, 10, format = { "$it W" })
        VowToggleRow(
            label = "Photo proof",
            description = "Require a fresh camera photo of the result.",
            checked = photo,
            onCheckedChange = { photo = it },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            VowButton("Cancel", onClick = { open = false }, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
            VowButton(
                "Add task",
                enabled = points.any { it.isNotBlank() } && windowOk,
                onClick = {
                    onAdd(points, startMin, endMin, words, photo, color)
                    points = listOf("")
                    photo = false
                    open = false
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TimeField(label: String, minOfDay: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(label.uppercase(), style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text(
            formatClockTime(minOfDay),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .fillMaxWidth()
                .background(T.Elevated, RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) {
                    android.app.TimePickerDialog(
                        context,
                        { _, h, m -> onChange(h * 60 + m) },
                        minOfDay / 60,
                        minOfDay % 60,
                        false,
                    ).show()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

private class NoteColor(val name: String, val wash: androidx.compose.ui.graphics.Color, val accent: androidx.compose.ui.graphics.Color)

/** Seven glassy note tints: a deep wash on top, a soft jewel-tone edge. */
private val NoteColors = listOf(
    NoteColor("Mint", androidx.compose.ui.graphics.Color(0xFF173A35), androidx.compose.ui.graphics.Color(0xFF6FD6BC)),
    NoteColor("Sapphire", androidx.compose.ui.graphics.Color(0xFF1C2F4D), androidx.compose.ui.graphics.Color(0xFF7FB2FF)),
    NoteColor("Amethyst", androidx.compose.ui.graphics.Color(0xFF2C2348), androidx.compose.ui.graphics.Color(0xFFB9A0FF)),
    NoteColor("Rose", androidx.compose.ui.graphics.Color(0xFF3A2235), androidx.compose.ui.graphics.Color(0xFFF59AC0)),
    NoteColor("Gold", androidx.compose.ui.graphics.Color(0xFF3A301C), androidx.compose.ui.graphics.Color(0xFFF2CB74)),
    NoteColor("Coral", androidx.compose.ui.graphics.Color(0xFF3B2624), androidx.compose.ui.graphics.Color(0xFFFF9F86)),
    NoteColor("Ice", androidx.compose.ui.graphics.Color(0xFF173642), androidx.compose.ui.graphics.Color(0xFF86E1FF)),
)
private val StickyInk = androidx.compose.ui.graphics.Color(0xFFEEF2F8)

/** A paper sticky note: one goal per line, like a student's day plan. */
@Composable
private fun StickyNote(points: List<String>, onChange: (List<String>) -> Unit, colorIndex: Int, onColor: (Int) -> Unit) {
    val nc = NoteColors[colorIndex.mod(NoteColors.size)]
    Column(
        Modifier
            .fillMaxWidth()
            .rotate(-1.2f)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(nc.wash, T.Elevated)),
                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomEnd = 22.dp, bottomStart = 6.dp),
            )
            .border(
                1.dp,
                nc.accent.copy(alpha = 0.5f),
                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomEnd = 22.dp, bottomStart = 6.dp),
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("TODAY'S GOAL · POINT WISE", style = VowTextStyles.telemetry, color = nc.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NoteColors.forEachIndexed { i, c ->
                val selected = i == colorIndex.mod(NoteColors.size)
                Box(
                    Modifier
                        .size(if (selected) 26.dp else 22.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.accent, c.wash)),
                            CircleShape,
                        )
                        .border(if (selected) 2.dp else 1.dp, if (selected) StickyInk else c.accent.copy(alpha = 0.5f), CircleShape)
                        .clickable(role = Role.RadioButton) { onColor(i) },
                )
            }
            Text(nc.name.uppercase(), style = VowTextStyles.telemetry, color = nc.accent.copy(alpha = 0.8f))
        }
        points.forEachIndexed { i, point ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}.", style = MaterialTheme.typography.titleMedium, color = StickyInk, modifier = Modifier.width(28.dp))
                Box(Modifier.weight(1f)) {
                    if (point.isEmpty()) {
                        Text(
                            if (i == 0) "e.g. Finish chapter 3 of DSA" else "Next point…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = StickyInk.copy(alpha = 0.4f),
                        )
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = point,
                        onValueChange = { v ->
                            if (v.contains('\n')) {
                                val parts = v.split('\n')
                                onChange(points.take(i) + parts + points.drop(i + 1))
                            } else {
                                onChange(points.toMutableList().also { it[i] = v })
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = StickyInk),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(StickyInk),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (points.size > 1) {
                    Text(
                        "✕",
                        color = StickyInk.copy(alpha = 0.5f),
                        modifier = Modifier
                            .clickable(role = Role.Button) { onChange(points.filterIndexed { j, _ -> j != i }) }
                            .padding(8.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(StickyInk.copy(alpha = 0.12f)))
        }
        Text(
            "+ Add point",
            style = MaterialTheme.typography.labelLarge,
            color = nc.accent,
            modifier = Modifier
                .clickable(role = Role.Button) { onChange(points + "") }
                .padding(vertical = 6.dp),
        )
    }
}
