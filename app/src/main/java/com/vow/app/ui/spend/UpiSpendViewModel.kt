package com.vow.app.ui.spend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.dao.CategoryTotal
import com.vow.app.data.db.dao.MerchantTotal
import com.vow.app.data.db.dao.SourceTotal
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.db.entity.UpiTransactionEntity
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.upi.PaymentApps
import com.vow.app.ui.common.userMessage
import com.vow.app.widget.WidgetRefresher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class SpendUiState(
    val loading: Boolean = true,
    val month: YearMonth = YearMonth.now(),
    val dayOfMonth: Int = 1,
    val monthDebitPaise: Long = 0,
    val budgetPaise: Long? = null,
    val todayDebitPaise: Long = 0,
    val categories: List<CategoryTotal> = emptyList(),
    val bySource: List<SourceTotal> = emptyList(),
    val topMerchants: List<MerchantTotal> = emptyList(),
    val recent: List<UpiTransactionEntity> = emptyList(),
    val paymentApps: Set<UpiSource> = UpiSource.entries.toSet(),
) {
    val overBudget: Boolean get() = budgetPaise != null && monthDebitPaise > budgetPaise

    /** Share of the budget burned, 0..1. */
    val burnFraction: Float
        get() = if (budgetPaise == null || budgetPaise <= 0) 0f else (monthDebitPaise.toFloat() / budgetPaise).coerceIn(0f, 1f)

    /** Share of the month elapsed: where an even-pace burn would be today. */
    val paceFraction: Float get() = dayOfMonth.toFloat() / month.lengthOfMonth()

    val burnState: BurnState
        get() = when {
            budgetPaise == null -> BurnState.NoBudget
            overBudget -> BurnState.Over
            burnFraction > paceFraction -> BurnState.AheadOfPace
            else -> BurnState.OnPace
        }
}

enum class BurnState { NoBudget, OnPace, AheadOfPace, Over }

@HiltViewModel
class UpiSpendViewModel @Inject constructor(
    private val upi: UpiExpenseRepository,
    private val widgets: WidgetRefresher,
    private val apps: PaymentApps,
    clock: Clock,
) : ViewModel() {

    private val today = LocalDate.now(clock)
    private val month = YearMonth.from(today)
    private val dayStart = today.atStartOfDay(clock.zone).toInstant().toEpochMilli()
    private val dayEnd = today.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val totals = combine(
        upi.observeMonthDebitTotal(month),
        upi.observeBudget(month),
        upi.observeDayDebitTotal(dayStart, dayEnd),
    ) { monthTotal, budget, todayTotal -> Triple(monthTotal, budget?.limitInPaise, todayTotal) }

    private val breakdowns = combine(
        upi.observeMonthByCategory(month),
        upi.observeMonthBySource(month),
        upi.observeTopMerchants(month, TOP_MERCHANTS),
    ) { categories, sources, merchants -> Triple(categories, sources, merchants) }

    val state: StateFlow<SpendUiState> = combine(
        totals,
        breakdowns,
        upi.observeRecent(RECENT_LIMIT),
        apps.selected,
    ) { (monthTotal, budget, todayTotal), (categories, sources, merchants), recent, selectedApps ->
        SpendUiState(
            loading = false,
            month = month,
            dayOfMonth = today.dayOfMonth,
            monthDebitPaise = monthTotal,
            budgetPaise = budget,
            todayDebitPaise = todayTotal,
            categories = categories,
            bySource = sources,
            topMerchants = merchants,
            recent = recent,
            paymentApps = selectedApps,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpendUiState(month = month, dayOfMonth = today.dayOfMonth))

    /** [rupees] as typed by the user; stored in paise. */
    fun setBudget(rupees: Long) = guarded {
        upi.setBudget(month, rupees * 100)
        widgets.refreshAll()
        _messages.send("Budget set for ${month.month.name.lowercase().replaceFirstChar(Char::uppercase)}.")
    }

    fun recategorize(tx: UpiTransactionEntity, category: String, applyToMerchant: Boolean) = guarded {
        upi.recategorize(tx.id, category, applyToMerchant)
        _messages.send(
            if (applyToMerchant) "All ${tx.merchantName} payments are now $category." else "Marked as $category.",
        )
    }

    fun addPayment(source: UpiSource, amountInPaise: Long, paidTo: String, paidAt: Long) = guarded {
        when (upi.addManual(source, amountInPaise, paidTo, paidAt)) {
            is UpiExpenseRepository.RecordResult.Inserted -> {
                widgets.refreshSpend()
                _messages.send("Payment saved.")
            }
            UpiExpenseRepository.RecordResult.Duplicate -> _messages.send("This payment is already saved.")
        }
    }

    fun setPaymentApps(selected: Set<UpiSource>) = guarded {
        apps.set(selected)
        _messages.send("SANKALP will ask after payments from ${selected.size} app${if (selected.size == 1) "" else "s"}.")
    }

    fun deletePayment(tx: UpiTransactionEntity) = guarded {
        upi.delete(tx.id)
        widgets.refreshSpend()
        _messages.send("Payment deleted.")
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

    private companion object {
        const val RECENT_LIMIT = 60
        const val TOP_MERCHANTS = 5
    }
}
