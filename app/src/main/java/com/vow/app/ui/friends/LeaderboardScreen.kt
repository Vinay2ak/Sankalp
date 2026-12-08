package com.vow.app.ui.friends

import android.content.Intent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.friends.BoardEntry
import com.vow.app.friends.CircleState
import com.vow.app.friends.FriendStats
import com.vow.app.ui.common.CollectMessages
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.components.VowTextField
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

@Composable
fun LeaderboardScreen(
    onBack: () -> Unit,
    vm: LeaderboardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    CollectMessages(vm.messages, LocalVowSnackbar.current)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.md),
    ) {
        item(key = "back") {
            Text(
                "‹  Back",
                style = MaterialTheme.typography.labelLarge,
                color = T.TextSecondary,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = T.Space.sm),
            )
        }
        item(key = "level") { LevelCard(state.totalXp, state.level) }

        when (val circle = state.circle) {
            CircleState.NotConfigured -> item(key = "setup") {
                HairlinePanel(Modifier.fillMaxWidth()) {
                    Text("Friends Circle is almost ready", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "This build isn't connected to the Friends Circle server yet. Once it is, you'll be able " +
                            "to race your friends here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.TextSecondary,
                    )
                }
            }
            CircleState.NotJoined -> item(key = "join") { JoinCard(state.busy, vm::join) }
            is CircleState.Joined -> {
                item(key = "code") { CodeCard(circle.code) }
                item(key = "add") { AddFriendCard(state.busy, vm::addFriend) }
                item(key = "board-label") { SectionLabel("This week · resets Monday") }
                itemsIndexed(state.board, key = { _, e -> e.uid }) { i, e -> BoardRow(i + 1, e) }
                if (state.board.size <= 1) {
                    item(key = "lonely") {
                        Text(
                            "Just you so far. Share your code and the race starts the moment a friend joins.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = T.TextSecondary,
                        )
                    }
                }
                item(key = "privacy") {
                    Text(
                        "Shared with your friends: your name, XP, streak and contract day. Never your tasks, " +
                            "notes, payments or apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = T.TextMuted,
                    )
                }
                item(key = "leave") {
                    Text(
                        "Leave Friends Circle",
                        style = MaterialTheme.typography.labelLarge,
                        color = T.TextSecondary,
                        modifier = Modifier
                            .clickable(role = Role.Button, onClick = vm::leave)
                            .padding(vertical = T.Space.md),
                    )
                }
            }
        }
    }
}

/** Big level badge: a lit ring, the level name and the XP still needed for the next one. */
@Composable
private fun LevelCard(totalXp: Int, level: FriendStats.LevelProgress) {
    val fill by animateFloatAsState(
        targetValue = level.fraction,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "levelFill",
    )
    HairlinePanel(Modifier.fillMaxWidth(), elevated = true, verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
            Box(
                Modifier
                    .size(64.dp)
                    .background(Brush.linearGradient(listOf(T.Accent, T.Emerald)), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", style = MaterialTheme.typography.headlineSmall, color = T.Canvas)
            }
            Column(Modifier.weight(1f)) {
                Text(level.level.name, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${InrFormat.groupIndian(totalXp.toLong())} XP total",
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.TextSecondary,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(T.Elevated),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fill)
                    .height(8.dp)
                    .background(Brush.horizontalGradient(listOf(T.Accent, T.Emerald)), RoundedCornerShape(50)),
            )
        }
        Text(
            level.next?.let { "${it.minXp - totalXp} XP to ${it.name}" } ?: "Top level reached",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
    }
}

@Composable
private fun JoinCard(busy: Boolean, onJoin: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    HairlinePanel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        Text("Race your friends", style = MaterialTheme.typography.titleLarge)
        Text(
            "Join the Friends Circle to see a weekly XP leaderboard with your friends. It updates by itself.",
            style = MaterialTheme.typography.bodyMedium,
            color = T.TextSecondary,
        )
        VowTextField(value = name, onValueChange = { name = it }, label = "Your name on the board", placeholder = "Vinay")
        Text(
            "Only your name, XP, streak and contract day are shared. Tasks, notes, payments and apps stay on this phone. " +
                "You can leave any time; your profile is deleted.",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextMuted,
        )
        VowButton(
            if (busy) "Joining…" else "Join Friends Circle",
            onClick = { onJoin(name) },
            enabled = !busy && FriendStats.cleanNickname(name) != null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CodeCard(code: String) {
    val context = LocalContext.current
    val shown = FriendStats.display(code)
    HairlinePanel(Modifier.fillMaxWidth()) {
        Text("Your friend code", style = MaterialTheme.typography.bodyMedium, color = T.TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                shown,
                style = VowTextStyles.telemetry.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize, fontWeight = FontWeight.Bold),
                color = T.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            VowButton(
                "Share",
                onClick = {
                    val text = "Join me on SANKALP! Add my code $shown in the Friends Circle and let's see who keeps their sankalp."
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                            "Share your code",
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun AddFriendCard(busy: Boolean, onAdd: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    HairlinePanel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
            VowTextField(
                value = code,
                onValueChange = { code = it.take(12) },
                label = "Add a friend",
                placeholder = "SNK-7Q2M4K",
                modifier = Modifier.weight(1f),
            )
            VowButton(
                "Add",
                onClick = { onAdd(code); code = "" },
                enabled = !busy && FriendStats.normalizeCode(code).length == 6,
                kind = VowButtonKind.Secondary,
            )
        }
    }
}

@Composable
private fun BoardRow(rank: Int, e: BoardEntry) {
    val shape = RoundedCornerShape(T.PanelRadius)
    val medal = when (rank) {
        1 -> T.Amber
        2 -> T.TextSecondary
        3 -> T.Vermilion
        else -> null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (e.isMe) T.AccentWash else T.GlassFill, shape)
            .border(T.Hairline, if (e.isMe) T.Accent else T.GlassEdge, shape)
            .padding(horizontal = T.Space.lg, vertical = T.Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(T.Space.md),
    ) {
        Text(
            "$rank",
            style = VowTextStyles.telemetry.copy(fontWeight = FontWeight.Bold),
            color = medal ?: T.TextMuted,
            modifier = Modifier.width(22.dp),
        )
        Box(
            Modifier
                .size(40.dp)
                .background(T.Elevated, CircleShape)
                .border(T.Hairline, medal ?: T.GlassEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(e.nickname.firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (e.isMe) "${e.nickname} (you)" else e.nickname,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append("Day ${e.day}")
                    if (e.streak > 0) append(" · ${e.streak}-day streak")
                    if (e.doneToday) append(" · done today ✓")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (e.doneToday) T.Emerald else T.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                InrFormat.groupIndian(e.weekXp.toLong()),
                style = VowTextStyles.ledger.copy(fontWeight = FontWeight.Bold),
                color = T.TextPrimary,
            )
            Text("XP this week", style = MaterialTheme.typography.labelSmall, color = T.TextMuted)
        }
    }
}
