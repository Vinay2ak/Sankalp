package com.vow.app.ui.study

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vow.app.ui.components.FocusProgressRing
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import kotlinx.coroutines.launch

@Composable
fun StudyScreen(onBack: () -> Unit, vm: StudyViewModel = viewModel()) {
    val inSession = vm.phase != SessionPhase.Idle
    Column(Modifier.fillMaxSize()) {
        if (!inSession) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = T.Space.lg, vertical = T.Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "‹ BACK",
                    style = VowTextStyles.telemetry,
                    color = T.TextSecondary,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onBack).padding(end = T.Space.md, top = 6.dp, bottom = 6.dp),
                )
                Text("STUDY OS", style = VowTextStyles.telemetry, color = T.TextPrimary, modifier = Modifier.weight(1f))
            }
            TabStrip(vm.tab) { vm.tab = it }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = T.Space.lg, vertical = T.Space.md),
            verticalArrangement = Arrangement.spacedBy(T.Space.lg),
        ) {
            when {
                inSession -> FocusSession(vm)
                vm.tab == StudyTab.Resolve -> ResolveTab(vm)
                vm.tab == StudyTab.Focus -> FocusIdle(vm)
                vm.tab == StudyTab.Move -> MoveTab(vm)
                else -> CohortTab(vm)
            }
            Spacer(Modifier.height(T.Space.xxl))
        }
    }
}

@Composable
private fun TabStrip(selected: StudyTab, onSelect: (StudyTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = T.Space.lg)
            .background(T.GlassFill, RoundedCornerShape(50))
            .border(1.dp, T.GlassEdge, RoundedCornerShape(50))
            .padding(4.dp),
    ) {
        StudyTab.entries.forEach { tab ->
            val on = tab == selected
            Text(
                tab.label.uppercase(),
                style = VowTextStyles.telemetry,
                color = if (on) T.Canvas else T.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(if (on) T.Accent else T.Canvas.copy(alpha = 0f), RoundedCornerShape(50))
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 10.dp),
            )
        }
    }
}

// ── Resolve ─────────────────────────────────────────────────────────────

@Composable
private fun ResolveTab(vm: StudyViewModel) {
    XpHeader(vm)
    HairlinePanel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        Text("TARGET SCHEDULER", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text("SUBJECT", style = VowTextStyles.telemetry, color = T.TextMuted)
        ChipFlow(Subjects, vm.subject) { vm.subject = it }
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            TimeBox("Start", vm.startMin, { vm.startMin = it }, Modifier.weight(1f))
            TimeBox("End", vm.endMin, { vm.endMin = it }, Modifier.weight(1f))
        }
        Text("FOCUS RHYTHM", style = VowTextStyles.telemetry, color = T.TextMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            Rhythm.entries.forEach { r ->
                Chip(r.label, r == vm.rhythm, Modifier.weight(1f)) { vm.rhythm = r }
            }
        }
    }
    SliceTimeline(vm)
    LockStatus(vm)
    VowButton(
        "Start ${vm.subject}",
        onClick = vm::startSession,
        enabled = Slicer.cycles(vm.slices) > 0,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun XpHeader(vm: StudyViewModel) {
    var menu by remember { mutableStateOf(false) }
    val tier = vm.tier
    HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${vm.xp} XP", style = VowTextStyles.numeralHero)
                Text("RANK · LV ${tier.levelNumber} ${tier.label.uppercase()}", style = VowTextStyles.telemetry, color = T.Emerald)
            }
            Box {
                Text(
                    "SETTINGS",
                    style = VowTextStyles.telemetry,
                    color = T.TextSecondary,
                    modifier = Modifier
                        .border(1.dp, T.HairlineBorder, RoundedCornerShape(50))
                        .clickable(role = Role.Button) { menu = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    Text("Simulate XP", style = VowTextStyles.telemetry, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    listOf(180, 350, 850).forEach { v ->
                        DropdownMenuItem(
                            text = { Text("$v XP · ${Tier.of(v).label}") },
                            onClick = {
                                vm.xp = v
                                vm.easeIntensity = false
                                menu = false
                            },
                        )
                    }
                }
            }
        }
        val next = tier.nextXp
        val progress = if (next == null) 1f else (vm.xp - tier.minXp).toFloat() / (next - tier.minXp)
        Bar(progress.coerceIn(0f, 1f))
        Text(
            if (next == null) "Top tier reached" else "${next - vm.xp} XP to ${Tier.entries[tier.ordinal + 1].label}",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
        Text("7-DAY CONSISTENCY", style = VowTextStyles.telemetry, color = T.TextMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            vm.week.forEachIndexed { i, minutes ->
                val level = (minutes / 60f).coerceAtMost(4f) / 4f
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .background(if (minutes == 0) T.Elevated else T.Emerald.copy(alpha = 0.25f + 0.75f * level), RoundedCornerShape(6.dp))
                            .border(if (i == vm.week.lastIndex) 1.dp else 0.dp, T.TextSecondary, RoundedCornerShape(6.dp)),
                    )
                    Text(WeekLabels[i], style = VowTextStyles.sourceTag, color = T.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun SliceTimeline(vm: StudyViewModel) {
    val slices = vm.slices
    val cycles = Slicer.cycles(slices)
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("SESSION TIMELINE", style = VowTextStyles.telemetry, color = T.TextSecondary)
        if (cycles == 0) {
            Text("Window too short for one ${vm.rhythm.focusMin}m block.", color = T.Amber, style = MaterialTheme.typography.bodyMedium)
            return@HairlinePanel
        }
        Text(
            "$cycles cycles × ${vm.rhythm.focusMin}m Study + ${vm.rhythm.breakMin}m Break",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "${hm(Slicer.focusMinutes(slices))} deep study · projected +${Slicer.projectedXp(slices)} XP",
            style = VowTextStyles.telemetry,
            color = T.Emerald,
        )
        Row(Modifier.fillMaxWidth().height(14.dp)) {
            slices.forEach { s ->
                Box(
                    Modifier
                        .weight(s.minutes.toFloat())
                        .fillMaxHeight()
                        .padding(horizontal = 1.dp)
                        .background(if (s.isBreak) T.Amber else T.Accent, RoundedCornerShape(3.dp)),
                )
            }
        }
        slices.forEach { s ->
            Row {
                Text(
                    "${shortClock(s.startMin)}–${shortClock(s.endMin)}",
                    style = VowTextStyles.ledger,
                    color = T.TextSecondary,
                    modifier = Modifier.width(112.dp),
                )
                Text(
                    if (s.isBreak) "Smart break · ${s.minutes}m" else "Cycle ${s.index + 1} · ${vm.subject}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (s.isBreak) T.Amber else T.TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun LockStatus(vm: StudyViewModel) {
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("CROSS-DEVICE HARD LOCK", style = VowTextStyles.telemetry, color = T.TextSecondary)
        LockRow("Phone Strict Lock", if (vm.phoneLock) "ARMED" else "OFF", vm.phoneLock) { vm.phoneLock = !vm.phoneLock }
        LockRow(
            "Laptop Browser Extension Sync",
            if (vm.laptopSync) "WEBSOCKET · LIVE · 42ms" else "DISCONNECTED",
            vm.laptopSync,
        ) { vm.laptopSync = !vm.laptopSync }
        Text(
            "Prototype: the laptop link is simulated. With both on, a phone lock also blocks the same sites on the laptop.",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextMuted,
        )
    }
}

@Composable
private fun LockRow(label: String, status: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Switch, onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(if (on) T.Emerald else T.TextMuted, CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(status, style = VowTextStyles.sourceTag, color = if (on) T.Emerald else T.TextMuted)
        }
        Text(if (on) "[ ON ]" else "[ OFF ]", style = VowTextStyles.telemetry, color = if (on) T.Emerald else T.TextSecondary)
    }
}

// ── Focus ───────────────────────────────────────────────────────────────

@Composable
private fun FocusIdle(vm: StudyViewModel) {
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("NO ACTIVE SESSION", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text(
            "${vm.subject} · ${clock(vm.startMin)} – ${clock(vm.endMin)} · ${Slicer.cycles(vm.slices)} cycles",
            style = MaterialTheme.typography.titleMedium,
        )
        VowButton("Start deep focus", onClick = vm::startSession, enabled = Slicer.cycles(vm.slices) > 0, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun FocusSession(vm: StudyViewModel) {
    when (vm.phase) {
        SessionPhase.Focus -> FocusRunning(vm)
        SessionPhase.Break -> BreakFlow(vm)
        SessionPhase.Proof -> ProofOfWork(vm)
        SessionPhase.Done -> ShareCard(vm)
        SessionPhase.Idle -> Unit
    }
}

@Composable
private fun FocusRunning(vm: StudyViewModel) {
    val slice = vm.currentFocusSlice
    val total = vm.rhythm.focusMin * 60
    Text(
        "CYCLE ${vm.cycle + 1} OF ${vm.totalCycles}" + (slice?.let { " · ${shortClock(it.startMin)}–${shortClock(it.endMin)}" } ?: ""),
        style = VowTextStyles.telemetry,
        color = T.TextSecondary,
    )
    Text(vm.subject, style = MaterialTheme.typography.headlineSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        StatusPill("PHONE LOCK", vm.phoneLock)
        StatusPill("LAPTOP SYNC", vm.laptopSync)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        FocusProgressRing(
            progress = 1f - vm.remainingSec.toFloat() / total,
            diameter = 240.dp,
            strokeWidth = 8.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%02d:%02d".format(vm.remainingSec / 60, vm.remainingSec % 60), style = VowTextStyles.timer)
                Text("DEEP FOCUS", style = VowTextStyles.sourceTag, color = T.Vermilion)
            }
        }
    }
    VowButton("Fast-forward ${vm.rhythm.focusMin}m → Break", onClick = vm::fastForward, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
    HoldToQuit(onQuit = vm::quitSession)
}

@Composable
private fun StatusPill(label: String, on: Boolean) {
    Row(
        Modifier
            .background(if (on) T.EmeraldWash else T.Elevated, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(if (on) T.Emerald else T.TextMuted, CircleShape))
        Text("  $label", style = VowTextStyles.sourceTag, color = if (on) T.Emerald else T.TextMuted)
    }
}

/** Press and hold for 2.5 s to quit; letting go early resets the fill. */
@Composable
private fun HoldToQuit(onQuit: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .border(1.dp, T.Vermilion.copy(alpha = 0.6f), RoundedCornerShape(T.ControlRadius))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    // Frame-clock fill: exactly 2.5 s of continuous holding.
                    val job = scope.launch {
                        val start = withFrameNanos { it }
                        while (progress < 1f) {
                            val now = withFrameNanos { it }
                            progress = ((now - start) / 2_500_000_000f).coerceAtMost(1f)
                        }
                        onQuit()
                    }
                    tryAwaitRelease()
                    if (progress < 1f) {
                        job.cancel()
                        progress = 0f
                    }
                })
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .background(T.VermilionWash, RoundedCornerShape(T.ControlRadius)),
        )
        Text(
            "HOLD 2.5S TO QUIT",
            style = VowTextStyles.telemetry,
            color = T.Vermilion,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val ResetSteps = listOf("Drink 250ml water", "20-20-20 eye rest", "60s desk stretch")

@Composable
private fun BreakFlow(vm: StudyViewModel) {
    Text("SMART BREAK · AFTER CYCLE ${vm.cycle + 1} OF ${vm.totalCycles}", style = VowTextStyles.telemetry, color = T.Amber)
    Text("%02d:%02d".format(vm.remainingSec / 60, vm.remainingSec % 60), style = VowTextStyles.timer)
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("PHASE 1 · BIOLOGICAL RESET", style = VowTextStyles.telemetry, color = T.TextSecondary)
        ResetSteps.forEachIndexed { i, label ->
            val done = i in vm.breakChecks
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { vm.toggleBreakCheck(i) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (done) "[■]" else "[ ]", style = VowTextStyles.telemetry, color = if (done) T.Emerald else T.TextSecondary)
                Text("  $label", style = MaterialTheme.typography.bodyLarge, color = if (done) T.TextSecondary else T.TextPrimary)
            }
        }
    }
    HairlinePanel(Modifier.fillMaxWidth()) {
        FocusSparkArena(
            tier = vm.gameTier,
            baseTier = vm.tier,
            ease = vm.easeIntensity,
            onEaseChange = { vm.easeIntensity = it },
            played = vm.gamePlayedThisBreak,
            result = vm.lastGameResult,
            onFinished = vm::onGameFinished,
        )
    }
    VowButton("Start cycle ${vm.cycle + 2} now", onClick = vm::nextCycle, modifier = Modifier.fillMaxWidth())
}

// ── Proof of work ───────────────────────────────────────────────────────

@Composable
private fun ProofOfWork(vm: StudyViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.onProofCaptured("Photo from gallery")
    }
    Text("PROOF OF WORK · 30 SECONDS", style = VowTextStyles.telemetry, color = T.Emerald)
    Text("${hm(vm.focusedMinutes)} focused. Show your notes to unlock full XP and your apps.", style = MaterialTheme.typography.titleMedium)
    HairlinePanel(Modifier.fillMaxWidth()) {
        when (vm.proofStep) {
            ProofStep.Capture -> {
                Text("Photo of your handwritten notes or rough sheet.", style = MaterialTheme.typography.bodyMedium)
                VowButton("Upload notes photo", onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth())
                VowButton("Mock capture (demo)", onClick = { vm.onProofCaptured("Mock camera capture") }, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
            }
            ProofStep.Extracting -> {
                Text("READING YOUR NOTES…", style = VowTextStyles.telemetry, color = T.Amber)
                Text("${vm.proofImage} · extracting headings and formulas", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
            }
            ProofStep.Quiz, ProofStep.Failed -> {
                Text("DETECTED: ${vm.proofTopic.topic.uppercase()}", style = VowTextStyles.telemetry, color = T.Emerald)
                vm.proofTopic.questions.forEachIndexed { qi, q ->
                    Text("${qi + 1}. ${q.prompt}", style = MaterialTheme.typography.bodyLarge)
                    q.options.forEachIndexed { oi, opt ->
                        val picked = vm.answers[qi] == oi
                        Text(
                            opt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (picked) T.Canvas else T.TextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (picked) T.Accent else T.Elevated, RoundedCornerShape(10.dp))
                                .clickable(role = Role.RadioButton) { vm.answer(qi, oi) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
                if (vm.proofStep == ProofStep.Failed) {
                    Text("Need 2 of 3 right. Revise once and try again.", color = T.Vermilion, style = MaterialTheme.typography.bodyMedium)
                    VowButton("Retake proof", onClick = vm::retryProof, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
                } else {
                    VowButton(
                        "Verify answers",
                        onClick = vm::submitQuiz,
                        enabled = vm.answers.size == vm.proofTopic.questions.size,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            ProofStep.Passed -> Unit
        }
    }
}

@Composable
private fun ShareCard(vm: StudyViewModel) {
    val context = LocalContext.current
    val line = "${hm(vm.focusedMinutes)} Deep Study · ${vm.totalCycles}/${vm.totalCycles} Cycles · ${vm.sportMinutesToday}m Badminton · 0 Doomscroll"
    Text("VERIFIED · +${vm.awardedXp} XP · APPS UNLOCKED", style = VowTextStyles.telemetry, color = T.Emerald)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Box(
        Modifier
            .fillMaxWidth(0.78f)
            .aspectRatio(9f / 16f)
            .background(Brush.verticalGradient(listOf(T.AccentWash, T.Canvas, T.EmeraldWash)), RoundedCornerShape(24.dp))
            .border(1.dp, T.GlassEdgeTop, RoundedCornerShape(24.dp))
            .padding(T.Space.xl),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("SANKALP", style = VowTextStyles.telemetry, color = T.TextSecondary)
                Text("PROOF OF WORK", style = VowTextStyles.sourceTag, color = T.Emerald)
            }
            Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                Text(hm(vm.focusedMinutes), style = VowTextStyles.numeralHero)
                Text("Deep Study · ${vm.subject}", style = MaterialTheme.typography.titleMedium)
                Text("${vm.totalCycles}/${vm.totalCycles} Cycles", style = VowTextStyles.ledger, color = T.TextSecondary)
                Text("${vm.sportMinutesToday}m Badminton", style = VowTextStyles.ledger, color = T.TextSecondary)
                Text("0 Doomscroll", style = VowTextStyles.ledger, color = T.Emerald)
            }
            Text(vm.proofTopic.topic, style = VowTextStyles.sourceTag, color = T.TextMuted)
        }
    }
    }
    VowButton(
        "Share proof card",
        onClick = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "SANKALP · $line")
            context.startActivity(Intent.createChooser(send, "Share proof"))
        },
        modifier = Modifier.fillMaxWidth(),
    )
    VowButton("Done", onClick = vm::finishDay, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
}

// ── Move ────────────────────────────────────────────────────────────────

private val DeskResets = listOf("Neck release" to 3, "Posture reset" to 4, "250-step walk" to 5)

@Composable
private fun MoveTab(vm: StudyViewModel) {
    if (vm.peakWindowOpen) {
        HairlinePanel(Modifier.fillMaxWidth(), accent = T.Emerald) {
            Text("POST-WORKOUT PEAK BRAIN WINDOW · NEXT 60 MIN", style = VowTextStyles.telemetry, color = T.Emerald)
            Text("Blood flow is up. Hit your hardest subject now.", style = MaterialTheme.typography.titleMedium)
            VowButton("Launch $HardestSubject", onClick = vm::launchPeakSession, kind = VowButtonKind.Positive, modifier = Modifier.fillMaxWidth())
        }
    }
    HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
        Text("MOVEMENT BANK · AUTO-SYNCED", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Row {
            Metric("%,d".format(vm.steps), "steps", Modifier.weight(1f))
            Metric("${vm.sportMinutesToday}m", "sport", Modifier.weight(1f))
        }
        Row {
            Metric("${vm.leisureMinutes}m", "guilt-free leisure", Modifier.weight(1f))
            Metric("${vm.freezeShields}", "streak freeze shields", Modifier.weight(1f))
        }
        Text(
            "From Health Connect (simulated here). 250 steps = 1 leisure minute, 3 sport minutes = 1. Every 30 sport minutes earns a streak shield.",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextMuted,
        )
    }
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("DESK ANTI-BURNOUT RESETS", style = VowTextStyles.telemetry, color = T.TextSecondary)
        DeskResets.forEachIndexed { i, (name, minutes) ->
            val running = vm.deskTimer == i
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (running) "%02d:%02d left".format(vm.deskRemaining / 60, vm.deskRemaining % 60) else "$minutes min guided",
                        style = VowTextStyles.sourceTag,
                        color = if (running) T.Emerald else T.TextMuted,
                    )
                }
                VowButton(
                    if (running) "Stop" else "Start",
                    onClick = { if (running) vm.stopDeskReset() else vm.startDeskReset(i, minutes) },
                    kind = VowButtonKind.Secondary,
                )
            }
        }
    }
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("TURF / GYM · PHONE-IN-BAG LOCK", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            Chip("Solo", !vm.bagLockSquad, Modifier.weight(1f)) { if (!vm.bagLockRunning) vm.bagLockSquad = false }
            Chip("Squad · 2x XP", vm.bagLockSquad, Modifier.weight(1f)) { if (!vm.bagLockRunning) vm.bagLockSquad = true }
        }
        if (vm.bagLockSquad) {
            Text("Squad: Aarav, Kabir and you. Locks together; everyone earns 2x Discipline XP.", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
        }
        if (vm.bagLockRunning) {
            Text(
                "LOCKED · %02d:%02d".format(vm.bagLockElapsed / 60, vm.bagLockElapsed % 60),
                style = VowTextStyles.timer,
            )
            VowButton("Finish workout", onClick = vm::finishBagLock, kind = VowButtonKind.Positive, modifier = Modifier.fillMaxWidth())
        } else {
            VowButton("Lock phone · start session", onClick = vm::startBagLock, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label.uppercase(), style = VowTextStyles.sourceTag, color = T.TextMuted)
    }
}

// ── Cohort ──────────────────────────────────────────────────────────────

@Composable
private fun CohortTab(vm: StudyViewModel) {
    val you = vm.week.last()
    val list = sampleCohort(you, youLive = false, youVerified = vm.proofStep == ProofStep.Passed)
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("MICRO-COHORT · ${vm.subject.uppercase()}", style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text("25 students · ${list.count { it.live }} in a locked session now", style = MaterialTheme.typography.titleMedium)
    }
    HairlinePanel(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = T.Space.sm)) {
        list.forEachIndexed { i, p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (p.isYou) T.AccentWash else T.Canvas.copy(alpha = 0f))
                    .padding(horizontal = T.Space.lg, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("%02d".format(i + 1), style = VowTextStyles.ledger, color = T.TextMuted, modifier = Modifier.width(32.dp))
                Box(Modifier.size(8.dp).background(if (p.live) T.Emerald else T.Elevated, CircleShape))
                Text("  ${p.name}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (p.proofVerified) {
                    Text(
                        "PROOF",
                        style = VowTextStyles.sourceTag,
                        color = T.Emerald,
                        modifier = Modifier
                            .border(1.dp, T.Emerald.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(hm(p.minutesToday), style = VowTextStyles.ledger, color = T.TextSecondary, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
    Text(
        "Green dot = studying in a locked session right now. PROOF = hours verified by a notes photo and recall quiz.",
        style = MaterialTheme.typography.bodySmall,
        color = T.TextMuted,
    )
}

// ── Small shared pieces ─────────────────────────────────────────────────

@Composable
private fun Bar(progress: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(T.Elevated, RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(progress).height(6.dp).background(T.Emerald, RoundedCornerShape(50)))
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) T.Canvas else T.TextPrimary,
        textAlign = TextAlign.Center,
        modifier = modifier
            .background(if (selected) T.Accent else T.Elevated, RoundedCornerShape(50))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun ChipFlow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { Chip(it, it == selected, Modifier.weight(1f)) { onSelect(it) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TimeBox(label: String, minOfDay: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(label.uppercase(), style = VowTextStyles.telemetry, color = T.TextMuted)
        Text(
            clock(minOfDay),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .fillMaxWidth()
                .background(T.Elevated, RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) {
                    android.app.TimePickerDialog(context, { _, h, m -> onChange(h * 60 + m) }, minOfDay / 60, minOfDay % 60, false).show()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}
