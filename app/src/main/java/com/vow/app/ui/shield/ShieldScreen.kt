package com.vow.app.ui.shield

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.lock.DistractingApps
import com.vow.app.ui.common.CollectMessages
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.TelemetryStatus
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.components.VowTextField
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ShieldScreen(
    onOpenOverride: () -> Unit,
    vm: ShieldViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val protection by vm.protection.collectAsStateWithLifecycle()
    val lastCaptureAt by vm.lastCaptureAt.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    CollectMessages(vm.messages, LocalVowSnackbar.current)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshProtection() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var protocolOpen by rememberSaveable { mutableStateOf(false) }

    if (state.loading) return

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.lg),
    ) {
        SectionLabel("Setup & health")
        ProtectionPanel(
            status = protection,
            lastCaptureAt = lastCaptureAt,
            health = health,
            onStartHealthTest = vm::startHealthTest,
            onEndHealthTest = vm::endHealthTest,
            onChanged = vm::refreshProtection,
        )

        SectionLabel("Contract")

        if (state.frozen && !state.editingNew) {
            FrozenContract(state)
        } else {
            ContractEditor(
                state = state,
                apps = apps,
                onToggleApp = vm::toggleApp,
                onEdit = vm::edit,
                onSave = vm::save,
                onDelete = { confirmDelete = true },
            )
        }

        if (state.frozen && !state.editingNew) {
            Spacer(Modifier.height(T.Space.xxl))
            SectionLabel("Breach protocol", color = T.TextSecondary)
            Text(
                if (protocolOpen) "EMERGENCY OVERRIDE ▾" else "EMERGENCY OVERRIDE ▸",
                style = VowTextStyles.telemetry,
                color = T.TextSecondary,
                modifier = Modifier
                    .clickable(role = Role.Button) { protocolOpen = !protocolOpen }
                    .padding(vertical = T.Space.sm),
            )
            if (protocolOpen) {
                HairlinePanel(Modifier.fillMaxWidth()) {
                    Text(
                        "For real emergencies only. A 120-second cooldown and a typed statement release " +
                            "today's contract day, and leave a permanent amber scar on the grid with 0 XP for the day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = T.TextSecondary,
                    )
                    VowButton(
                        if (state.overrideAvailable) "Open emergency override" else "No armed day to override",
                        onClick = onOpenOverride,
                        kind = VowButtonKind.Warning,
                        enabled = state.overrideAvailable,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = T.Elevated,
            titleContentColor = T.TextPrimary,
            textContentColor = T.TextSecondary,
            title = { Text("Delete this contract?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("It has not been armed yet. Its Day 1 plan is deleted with it.") },
            confirmButton = {
                VowButton("Delete", onClick = { confirmDelete = false; vm.deleteContract() }, kind = VowButtonKind.Warning)
            },
            dismissButton = {
                VowButton("Keep", onClick = { confirmDelete = false }, kind = VowButtonKind.Secondary)
            },
        )
    }
}

@Composable
private fun FrozenContract(state: ShieldUiState) {
    val contract = state.contract ?: return
    val frozenAt = contract.frozenAt?.let {
        DateTimeFormatter.ofPattern("d MMM yyyy").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    }
    HairlinePanel(Modifier.fillMaxWidth(), accent = T.ActiveBorder) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PLAN FROZEN", style = VowTextStyles.telemetry, color = TelemetryStatus.LOCK_ARMED.signal, modifier = Modifier.weight(1f))
            frozenAt?.let { Text("SINCE ${it.uppercase()}", style = VowTextStyles.telemetry, color = T.TextSecondary) }
        }
        Text(contract.goal, style = MaterialTheme.typography.titleLarge)
        Text(
            "The goal can't change, and the contract can't be deleted, until all 30 days are closed.",
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
        val blocked = state.form.packageList
        Text(
            if (blocked.isEmpty()) "BLOCKED APPS · NONE" else "BLOCKED APPS · ${blocked.size}",
            style = VowTextStyles.telemetry,
            color = if (blocked.isEmpty()) T.Amber else T.TextSecondary,
        )
        Text(
            if (blocked.isEmpty()) "This contract was armed with no apps to block." else blocked.joinToString("\n"),
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
    }
}

/**
 * Picks the apps to block on armed days, from distracting apps only (social, short video,
 * streaming, games, dating), grouped by kind, installed ones first. Calls, messaging, UPI and
 * other essential apps are never offered.
 */
/** Shown before any search: the four biggest time sinks. */
private val MAIN_APPS = listOf(
    "com.instagram.android",
    "com.google.android.youtube",
    "com.snapchat.android",
    "com.facebook.katana",
)

@Composable
private fun AppPicker(
    apps: List<AppChoice>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    frozen: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(
            if (selected.isEmpty()) "APPS TO BLOCK · NONE PICKED" else "APPS TO BLOCK · ${selected.size} PICKED",
            style = VowTextStyles.telemetry,
            color = if (selected.isEmpty()) T.Amber else T.Emerald,
        )
        Text(
            if (frozen) {
                "Add apps any time. To release an app, finish or quit today's tasks first: apps can be unticked once no task is left."
            } else if (selected.isEmpty()) {
                "Pick at least one app, or nothing will be blocked on armed days."
            } else {
                "These open only after today's tasks are done. Calls, emergency and UPI apps are never blocked."
            },
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
        VowTextField(
            value = query,
            onValueChange = { query = it },
            label = "Search apps",
            placeholder = "Instagram, YouTube…",
        )
        val q = query.trim().lowercase()
        // Without a search, show only the 4 main time sinks plus anything already picked;
        // every other distracting app appears the moment the user searches for it.
        val shown = if (q.isEmpty()) {
            apps.filter { it.packageName in MAIN_APPS || it.packageName in selected }
                .sortedBy { MAIN_APPS.indexOf(it.packageName).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        } else {
            apps.filter { q in it.label.lowercase() || q in it.packageName }
        }
        if (apps.isEmpty()) {
            Text("Loading apps…", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
        } else if (shown.isEmpty()) {
            Text("No distracting app matches \"$query\".", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
        }
        if (q.isEmpty() && apps.isNotEmpty()) {
            Text(
                "Search above to block any other app: Netflix, BGMI, Reddit…",
                style = MaterialTheme.typography.bodySmall,
                color = T.TextMuted,
            )
        }
        var lastKind: DistractingApps.Kind? = null
        shown.forEach { app ->
            if (q.isNotEmpty() && app.kind != lastKind) {
                lastKind = app.kind
                Text(
                    app.kind.title.uppercase(),
                    style = VowTextStyles.sourceTag,
                    color = T.TextSecondary,
                    modifier = Modifier.padding(top = T.Space.md),
                )
            }
            val on = app.packageName in selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Checkbox) { onToggle(app.packageName) }
                    .padding(vertical = T.Space.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(T.Space.md),
            ) {
                Text(
                    if (on) "[■]" else "[ ]",
                    style = VowTextStyles.telemetry,
                    color = if (on) T.Vermilion else T.TextSecondary,
                )
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (app.installed) "On this phone" else "Not on this phone · blocked if you install it",
                        style = VowTextStyles.sourceTag,
                        color = if (app.installed) T.TextSecondary else T.TextMuted,
                    )
                }
                if (on) Text("BLOCK", style = VowTextStyles.sourceTag, color = T.Vermilion)
            }
        }
    }
}


@Composable
private fun ContractEditor(
    state: ShieldUiState,
    apps: List<AppChoice>,
    onToggleApp: (String) -> Unit,
    onEdit: ((ContractForm) -> ContractForm) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val form = state.form
    HairlinePanel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        Text(
            when {
                state.contract == null -> "NEW 30-DAY CONTRACT"
                state.contractComplete -> "CONTRACT COMPLETE · START THE NEXT ONE"
                else -> "DRAFT · NOT ARMED"
            },
            style = VowTextStyles.telemetry,
            color = T.TextSecondary,
        )
        VowTextField(
            value = form.goal,
            onValueChange = { v -> onEdit { it.copy(goal = v) } },
            label = "Goal",
            placeholder = "Ship my side project to 100 users",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        AppPicker(
            apps = apps,
            selected = form.packageList.toSet(),
            onToggle = onToggleApp,
        )
        VowButton(
            if (state.editingNew) "Create contract" else "Save draft",
            onClick = onSave,
            enabled = form.isValid,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.contract != null && !state.frozen) {
            VowButton("Delete draft contract", onClick = onDelete, kind = VowButtonKind.Warning, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The same "Apps to block" picker as Shield, shown on Today under Add task. */
@Composable
fun TodayBlockApps(vm: ShieldViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    HairlinePanel(Modifier.fillMaxWidth()) {
        AppPicker(
            apps = apps,
            selected = state.form.packageList.toSet(),
            onToggle = vm::toggleApp,
            frozen = state.frozen,
        )
    }
}
