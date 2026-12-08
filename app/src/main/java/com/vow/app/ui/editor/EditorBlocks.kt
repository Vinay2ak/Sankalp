package com.vow.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.model.ChecklistItem
import com.vow.app.data.model.ChecklistPayload
import com.vow.app.ui.common.formatClock
import com.vow.app.ui.components.FocusProgressRing
import com.vow.app.ui.components.GateMeter
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.NumberStepper
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.theme.JetBrainsMono
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

/** Slash commands available in any text-like block. */
enum class SlashCommand(val keyword: String, val label: String, val hint: String, val type: BlockType) {
    TEXT("text", "Text", "Plain paragraph", BlockType.TEXT),
    HEADING("heading", "Heading", "Section title", BlockType.HEADING),
    TODO("todo", "To-do", "Single checkable line", BlockType.TODO),
    CHECKLIST("checklist", "Checklist", "Multi-item list", BlockType.CHECKLIST),
    CALLOUT("callout", "Callout", "Highlighted note", BlockType.CALLOUT),
    CODE("code", "Code", "Monospace snippet", BlockType.CODE),
    TIMER("timer", "Focus timer", "Timed deep-work session", BlockType.TIMER),
    PROOF("proof", "Proof gate", "Gate status and photo proof", BlockType.PROOF),
    ;

    companion object {
        fun matching(query: String): List<SlashCommand> = entries.filter { it.keyword.startsWith(query.lowercase()) }
        fun exact(query: String): SlashCommand? = entries.firstOrNull { it.keyword == query.lowercase() }
    }
}

/** Every callback a block can fire. Built once per screen, so block rows stay skippable. */
class BlockCallbacks(
    val onText: (Long, String) -> Unit,
    val onSlash: (Long, BlockType, String) -> Unit,
    val onEnter: (Long, BlockType, String) -> Unit,
    val onTodo: (Long, Boolean) -> Unit,
    val onChecklist: (Long, ChecklistPayload) -> Unit,
    val onTimerStart: (Long) -> Unit,
    val onTimerStop: (Long) -> Unit,
    val onTimerMinutes: (Long, Int) -> Unit,
    val onCapturePhoto: () -> Unit,
    val loadThumbnail: suspend (String) -> ImageBitmap?,
    val onFocusConsumed: () -> Unit,
)

private val SLASH_QUERY = Regex("""^/(\w*)$""")
private val SLASH_AUTO = Regex("""^/(\w+) $""")

@Composable
fun BlockBody(
    block: TaskBlockEntity,
    gate: ProofGateEntity?,
    editable: Boolean,
    focusTarget: Long?,
    nowProvider: () -> Long,
    callbacks: BlockCallbacks,
) {
    when (block.type) {
        BlockType.TEXT -> TextLikeBlock(block, editable, focusTarget, callbacks, VowTextStyles.note, "Type '/' for commands")
        BlockType.HEADING -> TextLikeBlock(block, editable, focusTarget, callbacks, MaterialTheme.typography.headlineSmall, "Heading")
        BlockType.TODO -> TextLikeBlock(
            block, editable, focusTarget, callbacks,
            VowTextStyles.note.copy(
                textDecoration = if (block.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                color = if (block.isChecked) T.TextSecondary else T.TextPrimary,
            ),
            "To-do",
            leading = {
                VowCheckbox(block.isChecked, editable) { callbacks.onTodo(block.id, !block.isChecked) }
            },
        )
        BlockType.CALLOUT -> Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(T.Elevated, RoundedCornerShape(T.ControlRadius)),
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(T.ActiveBorder),
            )
            Box(
                Modifier
                    .weight(1f)
                    .padding(T.Space.md),
            ) {
                TextLikeBlock(block, editable, focusTarget, callbacks, VowTextStyles.note, "Callout")
            }
        }
        BlockType.CODE -> Column(
            Modifier
                .fillMaxWidth()
                .background(T.Canvas, RoundedCornerShape(T.ControlRadius))
                .border(T.Hairline, T.HairlineBorder, RoundedCornerShape(T.ControlRadius))
                .padding(T.Space.md),
        ) {
            Text("CODE", style = VowTextStyles.sourceTag, color = T.TextSecondary)
            TextLikeBlock(
                block, editable, focusTarget, callbacks,
                TextStyle(fontFamily = JetBrainsMono, fontSize = 13.sp, lineHeight = 20.sp, color = T.TextPrimary),
                "// snippet",
            )
        }
        BlockType.CHECKLIST -> ChecklistBlock(block, editable) { callbacks.onChecklist(block.id, it) }
        BlockType.TIMER -> TimerBlock(block, editable, nowProvider, callbacks)
        BlockType.PROOF -> ProofBlock(gate, editable, callbacks)
    }
}

@Composable
private fun TextLikeBlock(
    block: TaskBlockEntity,
    editable: Boolean,
    focusTarget: Long?,
    callbacks: BlockCallbacks,
    textStyle: TextStyle,
    placeholder: String,
    leading: (@Composable () -> Unit)? = null,
) {
    var value by remember(block.id, block.type) {
        mutableStateOf(TextFieldValue(block.content, TextRange(block.content.length)))
    }
    var slashQuery by remember(block.id, block.type) { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val allowsNewlines = block.type == BlockType.CODE || block.type == BlockType.CALLOUT

    LaunchedEffect(focusTarget) {
        if (focusTarget == block.id) {
            focusRequester.requestFocus()
            callbacks.onFocusConsumed()
        }
    }

    fun pick(command: SlashCommand) {
        slashQuery = null
        value = TextFieldValue("")
        callbacks.onSlash(block.id, command.type, "")
    }

    fun handle(next: TextFieldValue) {
        val text = next.text

        SLASH_AUTO.matchEntire(text)?.let { match ->
            SlashCommand.exact(match.groupValues[1])?.let { pick(it); return }
        }

        if (!allowsNewlines && text.contains('\n')) {
            val cut = text.indexOf('\n')
            val before = text.substring(0, cut)
            val after = text.substring(cut + 1).replace('\n', ' ')
            value = TextFieldValue(before, TextRange(before.length))
            slashQuery = null
            callbacks.onText(block.id, before)
            val nextType = if (block.type == BlockType.TODO) BlockType.TODO else BlockType.TEXT
            callbacks.onEnter(block.id, nextType, after)
            return
        }

        slashQuery = SLASH_QUERY.matchEntire(text)?.groupValues?.get(1)
        val changed = text != value.text
        value = next
        if (changed) callbacks.onText(block.id, text)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            leading?.invoke()
            BasicTextField(
                value = value,
                onValueChange = ::handle,
                enabled = editable,
                textStyle = textStyle.copy(color = if (textStyle.color == Color.Unspecified) T.TextPrimary else textStyle.color),
                cursorBrush = SolidColor(T.Vermilion),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = T.Space.xs)
                    .focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box {
                        if (value.text.isEmpty()) Text(placeholder, style = textStyle, color = T.TextMuted)
                        inner()
                    }
                },
            )
        }
        val query = slashQuery
        if (query != null && editable) {
            val matches = SlashCommand.matching(query)
            if (matches.isNotEmpty()) SlashMenu(matches, ::pick)
        }
    }
}

@Composable
private fun SlashMenu(commands: List<SlashCommand>, onPick: (SlashCommand) -> Unit) {
    HairlinePanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = T.Space.xs),
        elevated = true,
        contentPadding = PaddingValues(vertical = T.Space.xs),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        commands.forEach { command ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(command) }
                    .padding(horizontal = T.Space.md, vertical = T.Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("/${command.keyword}", style = VowTextStyles.telemetry, color = T.Vermilion, modifier = Modifier.width(96.dp))
                Column {
                    Text(command.label, style = MaterialTheme.typography.titleSmall)
                    Text(command.hint, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun VowCheckbox(checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(4.dp)
        Box(
            Modifier
                .size(18.dp)
                .background(if (checked) T.EmeraldWash else Color.Transparent, shape)
                .border(T.Hairline, if (checked) T.Emerald else T.ActiveBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(10.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = 2.dp.toPx()
                    drawLine(T.Emerald, Offset(0f, h * 0.55f), Offset(w * 0.38f, h * 0.9f), stroke, StrokeCap.Square)
                    drawLine(T.Emerald, Offset(w * 0.38f, h * 0.9f), Offset(w, h * 0.1f), stroke, StrokeCap.Square)
                }
            }
        }
    }
}

@Composable
private fun ChecklistBlock(block: TaskBlockEntity, editable: Boolean, onChange: (ChecklistPayload) -> Unit) {
    var items by remember(block.id) { mutableStateOf(BlockPayloads.checklist(block.payloadJson).items) }

    fun push(next: List<ChecklistItem>) {
        items = next
        onChange(ChecklistPayload(next))
    }

    Column(Modifier.fillMaxWidth()) {
        Text("CHECKLIST", style = VowTextStyles.sourceTag, color = T.TextSecondary)
        items.forEachIndexed { index, item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                VowCheckbox(item.checked, editable) {
                    push(items.toMutableList().also { it[index] = item.copy(checked = !item.checked) })
                }
                BasicTextField(
                    value = item.text,
                    onValueChange = { text ->
                        if (text.contains('\n')) {
                            push(
                                items.toMutableList().also {
                                    it[index] = item.copy(text = text.substringBefore('\n'))
                                    it.add(index + 1, ChecklistItem())
                                },
                            )
                        } else {
                            push(items.toMutableList().also { it[index] = item.copy(text = text) })
                        }
                    },
                    enabled = editable,
                    textStyle = VowTextStyles.note.copy(
                        color = if (item.checked) T.TextSecondary else T.TextPrimary,
                        textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    cursorBrush = SolidColor(T.Vermilion),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (item.text.isEmpty()) Text("List item", style = VowTextStyles.note, color = T.TextMuted)
                            inner()
                        }
                    },
                )
                if (editable && items.size > 1) {
                    Text(
                        "×",
                        style = MaterialTheme.typography.titleMedium,
                        color = T.TextSecondary,
                        modifier = Modifier
                            .clickable(role = Role.Button) { push(items.toMutableList().also { it.removeAt(index) }) }
                            .padding(horizontal = T.Space.sm),
                    )
                }
            }
        }
        if (editable) {
            Text(
                "+ ITEM",
                style = VowTextStyles.telemetry,
                color = T.TextSecondary,
                modifier = Modifier
                    .clickable(role = Role.Button) { push(items + ChecklistItem()) }
                    .padding(vertical = T.Space.sm),
            )
        }
    }
}

@Composable
private fun TimerBlock(
    block: TaskBlockEntity,
    editable: Boolean,
    nowProvider: () -> Long,
    callbacks: BlockCallbacks,
) {
    val payload = remember(block.payloadJson) { BlockPayloads.timer(block.payloadJson) }
    val plannedMs = payload.plannedMinutes * 60_000L
    val start = payload.startedAtElapsedMillis
    val elapsedMs = if (start != null) (nowProvider() - start).coerceIn(0L, plannedMs) else 0L
    val remainingMs = plannedMs - elapsedMs

    HairlinePanel(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
        accent = if (payload.isRunning) T.Vermilion else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
            FocusProgressRing(
                progress = if (plannedMs == 0L) 0f else elapsedMs.toFloat() / plannedMs,
                diameter = 124.dp,
                strokeWidth = 6.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatClock(remainingMs / 1000), style = VowTextStyles.timer.copy(fontSize = 22.sp, lineHeight = 26.sp))
                    Text(
                        if (payload.isRunning) "FOCUS" else "READY",
                        style = VowTextStyles.sourceTag,
                        color = if (payload.isRunning) T.Vermilion else T.TextSecondary,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                Text("FOCUS TIMER", style = VowTextStyles.telemetry, color = T.TextSecondary)
                Text(
                    "Credited ${payload.creditedMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = T.TextSecondary,
                )
                if (payload.hasWindow) {
                    Text(
                        "${com.vow.app.data.model.formatClockTime(payload.windowStartMin!!)} – ${com.vow.app.data.model.formatClockTime(payload.windowEndMin!!)}",
                        style = VowTextStyles.telemetry,
                        color = T.Accent,
                    )
                }
                if (editable && payload.hasWindow) {
                    if (payload.isRunning) {
                        VowButton("Stop", onClick = { callbacks.onTimerStop(block.id) }, kind = VowButtonKind.Secondary)
                    } else {
                        VowButton("Start focus", onClick = { callbacks.onTimerStart(block.id) })
                    }
                } else if (editable) {
                    if (payload.isRunning) {
                        VowButton("Stop", onClick = { callbacks.onTimerStop(block.id) }, kind = VowButtonKind.Secondary)
                    } else {
                        NumberStepper(
                            label = "Length",
                            value = payload.plannedMinutes,
                            onValueChange = { callbacks.onTimerMinutes(block.id, it) },
                            range = 5..180,
                            step = 5,
                            format = { "$it MIN" },
                        )
                        VowButton("Start focus", onClick = { callbacks.onTimerStart(block.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ProofBlock(gate: ProofGateEntity?, editable: Boolean, callbacks: BlockCallbacks) {
    if (gate == null) return
    val artifact = gate.artifactUri
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, artifact) {
        value = artifact?.let { callbacks.loadThumbnail(it) }
    }

    HairlinePanel(Modifier.fillMaxWidth(), elevated = true, accent = if (gate.isVerified) T.Emerald else null) {
        Text("PROOF-OF-WORK GATE", style = VowTextStyles.telemetry, color = T.TextSecondary)
        GateMeter("Focus", gate.loggedFocusMinutes, gate.requiredFocusMinutes, "MIN")
        GateMeter("Notes", gate.currentWordCount, gate.minWordCount, "W", optional = true)

        val bitmap = thumbnail
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Proof photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(T.ControlRadius)),
            )
        }
        Text(
            when {
                artifact != null -> "PHOTO PROOF · CAPTURED"
                gate.requiresArtifact -> "PHOTO PROOF · REQUIRED"
                else -> "PHOTO PROOF · OPTIONAL"
            },
            style = VowTextStyles.telemetry,
            color = when {
                artifact != null -> T.Emerald
                gate.requiresArtifact -> T.Vermilion
                else -> T.TextSecondary
            },
        )
        if (editable && !gate.isVerified) {
            VowButton(
                if (artifact == null) "Capture photo" else "Retake photo",
                onClick = callbacks.onCapturePhoto,
                kind = if (gate.requiresArtifact && artifact == null) VowButtonKind.Primary else VowButtonKind.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
