package com.vow.app.ui.grid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.ui.common.toTelemetry
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.TelemetryStatusPill
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.SpaceGrotesk
import com.vow.app.ui.theme.VowTextStyles
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm")

private fun stamp(millis: Long): String = STAMP.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

@Composable
fun GridScreen(
    onOpenReward: (contractId: Long, dayNumber: Int) -> Unit,
    vm: GridViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.loading) return
    val active = state.active
    if (active == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("NO CONTRACT", style = VowTextStyles.telemetry, color = T.TextSecondary)
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.lg),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
            Stat("Clean", "${state.cleanDays}", T.Emerald, Modifier.weight(1f))
            Stat("Scars", "${state.scars}", if (state.scars > 0) T.Amber else T.TextPrimary, Modifier.weight(1f))
            Stat("XP", InrFormat.groupIndian(state.totalXp.toLong()), T.TextPrimary, Modifier.weight(1f))
        }

        SectionLabel("Telemetry matrix")
        Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            active.days.chunked(COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                    row.forEach { day ->
                        DayCell(
                            day = day,
                            selected = day.dayNumber == state.selectedDay,
                            isCurrent = day.dayNumber == active.plan.dayNumber && active.contract.isFrozen,
                            onSelect = { vm.select(day.dayNumber) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Legend()

        val selected = active.days.first { it.dayNumber == state.selectedDay }
        val override = state.overrides.firstOrNull { it.dayNumber == selected.dayNumber }
        HairlinePanel(
            Modifier.fillMaxWidth(),
            accent = when (selected.status) {
                DayStatus.UNLOCKED -> T.Emerald
                DayStatus.SCARRED -> T.Amber
                DayStatus.ARMED -> T.Vermilion
                DayStatus.LOCKED -> null
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DAY ${selected.dayNumber.twoDigits()}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TelemetryStatusPill(selected.status.toTelemetry())
            }
            selected.completedAt?.let {
                Text("Closed ${stamp(it)}", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
            }
            if (selected.xpAwarded > 0) {
                Text("+${selected.xpAwarded} XP", style = VowTextStyles.telemetry, color = T.Emerald)
            }
            if (override != null) {
                Text("“${override.typedStatement}”", style = VowTextStyles.ledger, color = T.Amber)
                Text("Override at ${stamp(override.timestamp)}", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
            }
            if (state.selectedTasks.isEmpty()) {
                Text("No tasks planned.", style = MaterialTheme.typography.bodyMedium, color = T.TextSecondary)
            } else {
                state.selectedTasks.forEach { t ->
                    val verified = t.gate?.isVerified == true
                    Row {
                        Text(if (verified) "✓" else "·", style = VowTextStyles.telemetry, color = if (verified) T.Emerald else T.TextMuted, modifier = Modifier.size(20.dp))
                        Text(t.task.title, style = MaterialTheme.typography.bodyMedium, color = if (verified) T.TextPrimary else T.TextSecondary)
                    }
                }
            }
            if (selected.status == DayStatus.UNLOCKED) {
                VowButton("Open briefing", onClick = { onOpenReward(selected.contractId, selected.dayNumber) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private const val COLUMNS = 5

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    HairlinePanel(modifier) {
        Text(label.uppercase(), style = VowTextStyles.telemetry, color = T.TextSecondary)
        Text(value, style = VowTextStyles.numeralHero.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize), color = color)
    }
}

@Composable
private fun DayCell(
    day: DailyPlanEntity,
    selected: Boolean,
    isCurrent: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (fill, border, ink) = when (day.status) {
        DayStatus.LOCKED -> Triple(T.Surface, T.HairlineBorder, T.TextSecondary)
        DayStatus.ARMED -> Triple(T.VermilionWash, T.Vermilion, T.Vermilion)
        DayStatus.UNLOCKED -> Triple(T.EmeraldWash, T.Emerald, T.Emerald)
        DayStatus.SCARRED -> Triple(T.AmberWash, T.Amber, T.Amber)
    }
    val shape = RoundedCornerShape(T.ControlRadius)
    Box(
        modifier
            .aspectRatio(1f)
            .background(fill, shape)
            .border(if (selected) 2.dp else T.Hairline, if (selected) T.TextPrimary else border, shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onSelect)
            .semantics { contentDescription = "Day ${day.dayNumber}, ${day.status.toTelemetry().spoken}" },
        contentAlignment = Alignment.Center,
    ) {
        if (day.status == DayStatus.SCARRED) {
            // The scar: a permanent amber slash across the cell.
            Canvas(Modifier.matchParentSize()) {
                drawLine(
                    color = T.Amber.copy(alpha = 0.55f),
                    start = Offset(size.width * 0.18f, size.height * 0.82f),
                    end = Offset(size.width * 0.82f, size.height * 0.18f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Square,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("DAY", style = VowTextStyles.sourceTag, color = ink.copy(alpha = 0.8f))
            Text(
                day.dayNumber.twoDigits(),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGrotesk),
                color = if (day.status == DayStatus.LOCKED) T.TextSecondary else ink,
            )
        }
        if (isCurrent) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(5.dp)
                    .background(ink, RoundedCornerShape(50)),
            )
        }
    }
}

@Composable
private fun Legend() {
    Row(horizontalArrangement = Arrangement.spacedBy(T.Space.md)) {
        listOf(
            "Standby" to T.TextSecondary,
            "Armed" to T.Vermilion,
            "Unlocked" to T.Emerald,
            "Scar" to T.Amber,
        ).forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(color, RoundedCornerShape(2.dp)),
                )
                Text(" ${label.uppercase()}", style = VowTextStyles.sourceTag, color = T.TextSecondary)
            }
        }
    }
}
