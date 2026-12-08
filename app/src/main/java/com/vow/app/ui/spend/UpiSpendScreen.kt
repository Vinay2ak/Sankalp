package com.vow.app.ui.spend

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.db.entity.UpiTransactionEntity
import com.vow.app.ui.common.CollectMessages
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.components.AnimatedCurrencyTicker
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.SectionLabel
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.components.VowTextField
import com.vow.app.ui.components.VowToggleRow
import com.vow.app.ui.components.rupeeSafe
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import com.vow.app.upi.PaymentDraft
import com.vow.app.upi.UpiCategorizer
import com.vow.app.upi.displayName
import com.vow.app.upi.UpiNotificationParser
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TX_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM · HH:mm")

/** Payments shown before "Show more". */
private const val FEED_PREVIEW = 4

/** Neutral instrument shades per source. Brand colours (purple/blue) are deliberately not used. */
private fun UpiSource.shade(): Color = when (this) {
    UpiSource.PHONEPE -> T.TextPrimary
    UpiSource.PAYTM -> T.TextSecondary
    UpiSource.GPAY -> T.ActiveBorder
    UpiSource.OTHER -> T.TextMuted
}


@Composable
fun UpiSpendScreen(
    draft: PaymentDraft? = null,
    onDraftConsumed: () -> Unit = {},
    vm: UpiSpendViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    CollectMessages(vm.messages, LocalVowSnackbar.current)
    var editingTxId by rememberSaveable { mutableLongStateOf(NONE) }
    var showAllTx by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var choosingApps by rememberSaveable { mutableStateOf(false) }
    var draftSource by rememberSaveable { mutableStateOf(UpiSource.PAYTM) }
    var draftTime by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(draft) {
        if (draft != null) {
            draftSource = draft.source
            draftTime = draft.time
            adding = true
            onDraftConsumed()
        }
    }

    if (state.loading) return

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(T.Space.lg),
        verticalArrangement = Arrangement.spacedBy(T.Space.md),
    ) {
        item(key = "add") {
            VowButton("+ Add payment", onClick = {
                draftTime = System.currentTimeMillis()
                adding = true
            }, modifier = Modifier.fillMaxWidth())
        }

        item(key = "burn") { BudgetBurnPanel(state, vm::setBudget) }

        item(key = "today") {
            HairlinePanel(Modifier.fillMaxWidth()) {
                Text("TODAY", style = VowTextStyles.telemetry, color = T.TextSecondary)
                AnimatedCurrencyTicker(state.todayDebitPaise)
            }
        }

        item(key = "source-label") { SectionLabel("Payment apps") }
        item(key = "sources") { SourceSplitPanel(state, onChoose = { choosingApps = true }) }

        if (state.topMerchants.isNotEmpty()) {
            item(key = "merchant-label") { SectionLabel("Top draining merchants") }
            item(key = "merchants") { TopMerchantsPanel(state) }
        }

        if (state.categories.isNotEmpty()) {
            item(key = "cat-label") { SectionLabel("By category") }
            item(key = "categories") { CategoryPanel(state) }
        }

        item(key = "feed-label") { SectionLabel("Recent payments") }
        if (state.recent.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Payments appear here automatically when PhonePe, Paytm or Google Pay sends a notification " +
                        "and SANKALP's UPI notification access is on (Shield → Setup & health). If one is missing, " +
                        "use Add payment. Nothing is read from SMS " +
                        "and nothing leaves this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.TextSecondary,
                )
            }
        }
        // Only the latest 4 by default; "Show more" opens the rest.
        val shownTx = if (showAllTx) state.recent else state.recent.take(FEED_PREVIEW)
        items(shownTx, key = { it.id }) { tx ->
            TransactionRow(tx, onEditCategory = { editingTxId = tx.id })
        }
        if (state.recent.size > FEED_PREVIEW) {
            item(key = "feed-more") {
                val hidden = state.recent.size - FEED_PREVIEW
                Text(
                    if (showAllTx) "Show less" else "Show more · $hidden older",
                    style = MaterialTheme.typography.labelLarge,
                    color = T.Accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(T.AccentWash, RoundedCornerShape(50))
                        .clickable(role = Role.Button) { showAllTx = !showAllTx }
                        .padding(vertical = T.Space.md),
                )
            }
        }
    }

    if (choosingApps) {
        PaymentAppsDialog(
            selected = state.paymentApps,
            onSave = {
                vm.setPaymentApps(it)
                choosingApps = false
            },
            onDismiss = { choosingApps = false },
        )
    }

    if (adding) {
        AddPaymentDialog(
            initialSource = draftSource,
            paidAt = draftTime,
            onSave = { source, paise, paidTo ->
                vm.addPayment(source, paise, paidTo, draftTime)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }

    val editing = state.recent.firstOrNull { it.id == editingTxId }
    if (editing != null) {
        CategoryPickerDialog(
            tx = editing,
            onPick = { category, always ->
                vm.recategorize(editing, category, always)
                editingTxId = NONE
            },
            onDelete = {
                vm.deletePayment(editing)
                editingTxId = NONE
            },
            onDismiss = { editingTxId = NONE },
        )
    }
}

private const val NONE = -1L

@Composable
private fun BudgetBurnPanel(state: SpendUiState, onSetBudget: (Long) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    val budget = state.budgetPaise
    val color = when (state.burnState) {
        BurnState.NoBudget -> T.TextPrimary
        BurnState.OnPace -> T.Emerald
        BurnState.AheadOfPace -> T.Amber
        BurnState.Over -> T.Vermilion
    }

    HairlinePanel(Modifier.fillMaxWidth(), accent = if (state.burnState == BurnState.Over) T.Vermilion else null) {
        Text("SPENT · ${state.month.month.name} ${state.month.year}", style = VowTextStyles.telemetry, color = T.TextSecondary)
        AnimatedCurrencyTicker(state.monthDebitPaise, color = color)

        if (budget != null) {
            BurnBar(burn = state.burnFraction, pace = state.paceFraction, color = color)
            val left = budget - state.monthDebitPaise
            Text(
                rupeeSafe(
                    when (state.burnState) {
                        BurnState.Over -> "${InrFormat.format(-left, false)} OVER ${InrFormat.format(budget, false)} BUDGET"
                        BurnState.AheadOfPace -> "${InrFormat.format(left, false)} LEFT · BURNING AHEAD OF PACE"
                        else -> "${InrFormat.format(left, false)} LEFT · ON PACE"
                    },
                ),
                style = VowTextStyles.telemetry,
                color = color,
            )
        } else {
            Text("NO BUDGET SET", style = VowTextStyles.telemetry, color = T.TextSecondary)
        }

        if (editing) {
            VowTextField(
                value = input,
                onValueChange = { v -> input = v.filter(Char::isDigit).take(9) },
                label = "Monthly budget (₹)",
                placeholder = "15000",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                VowButton("Cancel", onClick = { editing = false }, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
                VowButton(
                    "Save",
                    enabled = input.isNotEmpty(),
                    onClick = {
                        onSetBudget(input.toLong())
                        editing = false
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            VowButton(
                if (budget == null) "Set budget" else "Change budget",
                onClick = {
                    input = budget?.let { (it / 100).toString() }.orEmpty()
                    editing = true
                },
                kind = VowButtonKind.Secondary,
            )
        }
    }
}

/** Burn fill plus a bone tick where an even-pace burn would be today. */
@Composable
private fun BurnBar(burn: Float, pace: Float, color: Color) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val barTop = size.height * 0.3f
        val barHeight = size.height * 0.4f
        drawRect(T.Elevated, Offset(0f, barTop), Size(size.width, barHeight))
        drawRect(color, Offset(0f, barTop), Size(size.width * burn, barHeight))
        val x = size.width * pace.coerceIn(0f, 1f)
        drawRect(T.TextPrimary, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
    }
}

@Composable
private fun SourceSplitPanel(state: SpendUiState, onChoose: () -> Unit) {
    val total = state.bySource.sumOf { it.totalInPaise }.coerceAtLeast(1)
    val spent = state.bySource.associate { it.sourceApp to it.totalInPaise }
    // Every chosen app is listed, at ₹0 if unused, plus any app that has spend anyway.
    val shown = UpiSource.entries.filter { it in state.paymentApps || it in spent }
    HairlinePanel(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onChoose),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            state.bySource.forEach { s ->
                val weight = (s.totalInPaise.toFloat() / total).coerceAtLeast(0.01f)
                Box(
                    Modifier
                        .weight(weight)
                        .height(10.dp)
                        .background(s.sourceApp.shade()),
                )
            }
        }
        shown.forEach { app ->
            val paise = spent[app] ?: 0L
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(app.shade(), RoundedCornerShape(2.dp)),
                )
                Text("[${app.tag}]", style = VowTextStyles.sourceTag, color = T.TextSecondary, modifier = Modifier.width(76.dp))
                Text(app.displayName(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${(paise * 100 / total)}%", style = VowTextStyles.ledger, color = T.TextSecondary)
                Text(rupeeSafe(InrFormat.format(paise, false)), style = VowTextStyles.ledger)
            }
        }
        Text("TAP TO CHOOSE YOUR PAYMENT APPS ▸", style = VowTextStyles.sourceTag, color = T.Vermilion)
    }
}

@Composable
private fun TopMerchantsPanel(state: SpendUiState) {
    val max = state.topMerchants.maxOf { it.totalInPaise }.coerceAtLeast(1)
    HairlinePanel(Modifier.fillMaxWidth()) {
        state.topMerchants.forEachIndexed { i, m ->
            Column(verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((i + 1).toString().padStart(2, '0'), style = VowTextStyles.telemetry, color = T.Vermilion, modifier = Modifier.width(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.merchantName, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text("${m.count} payment${if (m.count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                    }
                    Text(rupeeSafe(InrFormat.format(m.totalInPaise, false)), style = VowTextStyles.ledger)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(T.Elevated),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(m.totalInPaise.toFloat() / max)
                            .height(3.dp)
                            .background(if (i == 0) T.Vermilion else T.ActiveBorder),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPanel(state: SpendUiState) {
    val max = state.categories.maxOf { it.totalInPaise }.coerceAtLeast(1)
    HairlinePanel(Modifier.fillMaxWidth()) {
        state.categories.forEach { c ->
            Column(verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
                Row {
                    Text(c.category, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(rupeeSafe(InrFormat.format(c.totalInPaise, showPaise = false)), style = VowTextStyles.ledger)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(T.Elevated),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(c.totalInPaise.toFloat() / max)
                            .height(3.dp)
                            .background(T.ActiveBorder),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(tx: UpiTransactionEntity, onEditCategory: () -> Unit) {
    val credit = tx.direction == TxDirection.CREDIT
    val via = if (tx.sourceApp == UpiSource.OTHER) "Cash / other" else tx.sourceApp.displayName()
    val time = TX_TIME.format(Instant.ofEpochMilli(tx.timestamp).atZone(ZoneId.systemDefault()))
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = T.Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(T.Space.md),
    ) {
        // Avatar: the payee's first letter, like a contact, instead of a bracketed app tag.
        Box(
            Modifier
                .size(42.dp)
                .background(if (credit) T.EmeraldWash else T.Elevated, CircleShape)
                .border(T.Hairline, T.GlassEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                tx.merchantName.trim().firstOrNull()?.uppercase() ?: "₹",
                style = MaterialTheme.typography.titleMedium,
                color = if (credit) T.Emerald else T.TextPrimary,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tx.merchantName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                Text(
                    tx.category.replaceFirstChar { it.uppercase() } + " ▾",
                    style = MaterialTheme.typography.labelMedium,
                    color = T.TextPrimary,
                    maxLines = 1,
                    modifier = Modifier
                        .background(T.Elevated, RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClickLabel = "Change category", onClick = onEditCategory)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Text(
                    "$time · $via",
                    style = MaterialTheme.typography.bodySmall,
                    color = T.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            rupeeSafe((if (credit) "+" else "−") + InrFormat.format(tx.amountInPaise)),
            style = VowTextStyles.ledger,
            color = if (credit) T.Emerald else T.TextPrimary,
        )
    }
}

private val AMOUNT_INPUT = Regex("""\d{0,7}(\.\d{0,2})?""")

/** Amount, who it was paid to and the app used. The category is automatic. */
@Composable
private fun AddPaymentDialog(
    initialSource: UpiSource,
    paidAt: Long,
    onSave: (source: UpiSource, amountInPaise: Long, paidTo: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var amount by rememberSaveable(paidAt) { mutableStateOf("") }
    var paidTo by rememberSaveable(paidAt) { mutableStateOf("") }
    var source by rememberSaveable(paidAt) { mutableStateOf(initialSource) }
    val paise = UpiNotificationParser.parseAmountToPaise(amount) ?: 0L

    Dialog(onDismissRequest = onDismiss) {
        HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
            Text(
                "ADD PAYMENT · " + TX_TIME.format(Instant.ofEpochMilli(paidAt).atZone(ZoneId.systemDefault())).uppercase(),
                style = VowTextStyles.telemetry,
                color = T.TextSecondary,
            )
            VowTextField(
                value = amount,
                onValueChange = { v -> if (AMOUNT_INPUT.matches(v)) amount = v },
                label = "Amount (₹)",
                placeholder = "120",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            VowTextField(
                value = paidTo,
                onValueChange = { paidTo = it.take(60) },
                label = "Paid to",
                placeholder = "Shop or person",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.xs)) {
                UpiSource.entries.forEach { s ->
                    val selected = s == source
                    Box(
                        Modifier
                            .weight(1f)
                            .border(T.Hairline, if (selected) T.TextPrimary else T.HairlineBorder, RoundedCornerShape(4.dp))
                            .selectable(selected = selected, role = Role.RadioButton) { source = s }
                            .padding(vertical = T.Space.lg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(s.tag, style = VowTextStyles.sourceTag, color = if (selected) T.TextPrimary else T.TextSecondary, maxLines = 1)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                VowButton("Cancel", onClick = onDismiss, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
                VowButton(
                    "Save",
                    enabled = paise > 0 && paidTo.any(Char::isLetter),
                    onClick = { onSave(source, paise, paidTo) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Pick any number of payment apps; SANKALP asks after payments from the ticked ones. */
@Composable
private fun PaymentAppsDialog(
    selected: Set<UpiSource>,
    onSave: (Set<UpiSource>) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf(selected.map { it.name }) }
    Dialog(onDismissRequest = onDismiss) {
        HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
            Text("YOUR PAYMENT APPS", style = VowTextStyles.telemetry, color = T.TextSecondary)
            Text(
                "Tick every app you pay with. After a payment from one of them, SANKALP asks you to add it. " +
                    "Totals always add up all apps.",
                style = MaterialTheme.typography.bodySmall,
                color = T.TextSecondary,
            )
            UpiSource.entries.forEach { app ->
                val on = app.name in picked
                VowToggleRow(
                    label = app.displayName(),
                    description = if (app == UpiSource.OTHER) "BHIM, Navi, bank apps and others" else "",
                    checked = on,
                    onCheckedChange = { picked = if (it) picked + app.name else picked - app.name },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                VowButton("Cancel", onClick = onDismiss, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
                VowButton(
                    "Save",
                    enabled = picked.isNotEmpty(),
                    onClick = { onSave(UpiSource.entries.filter { it.name in picked }.toSet()) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** One tap on a category applies it; the toggle decides whether it sticks for the merchant. */
@Composable
private fun CategoryPickerDialog(
    tx: UpiTransactionEntity,
    onPick: (category: String, applyToMerchant: Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var always by rememberSaveable(tx.id) { mutableStateOf(true) }
    var confirmDelete by rememberSaveable(tx.id) { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        HairlinePanel(Modifier.fillMaxWidth(), elevated = true) {
            Text("CATEGORY", style = VowTextStyles.telemetry, color = T.TextSecondary)
            Text(tx.merchantName, style = MaterialTheme.typography.titleMedium)
            VowToggleRow(
                label = "Always for this merchant",
                description = "Re-tags past payments and future captures from ${tx.merchantName}.",
                checked = always,
                onCheckedChange = { always = it },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                UpiCategorizer.ALL.forEach { category ->
                    val current = category == tx.category
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onPick(category, always) }
                            .padding(vertical = T.Space.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(category, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (current) Text("CURRENT", style = VowTextStyles.sourceTag, color = T.Emerald)
                    }
                }
            }
            VowButton(
                if (confirmDelete) "Tap again to delete" else "Delete payment",
                onClick = { if (confirmDelete) onDelete() else confirmDelete = true },
                kind = VowButtonKind.Warning,
                modifier = Modifier.fillMaxWidth(),
            )
            VowButton("Cancel", onClick = onDismiss, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
        }
    }
}
