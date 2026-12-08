package com.vow.app.widget

import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.di.ApplicationScope
import com.vow.app.lock.LockStateCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live widget sync. Watches exactly what the widgets show and re-renders on change:
 * - Tasks widget: day number, lock status flips (ARMED → UNLOCKED/SCARRED), task
 *   verification and logged focus. Note word counts are excluded on purpose, so typing
 *   does not churn the widget.
 * - Spend widget: every new UPI capture, recategorization and budget change.
 *
 * The first loaded value also triggers a render: after a process restart the widget may be
 * hours stale, so that first refresh is required, not redundant.
 */
@Singleton
class VowWidgetSync @Inject constructor(
    private val cache: LockStateCache,
    private val upi: UpiExpenseRepository,
    private val refresher: WidgetRefresher,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private data class TasksKey(
        val frozen: Boolean,
        val day: Int,
        val status: String?,
        val remaining: List<Pair<String, Int>>,
    )

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            cache.snapshot
                .filter { it.loaded }
                .map { s -> TasksKey(s.contractFrozen, s.dayNumber, s.dayStatus?.name, s.remainingTasks.map { it.title to it.focusLogged }) }
                .distinctUntilChanged()
                .debounce(DEBOUNCE_MS)
                .collect { refresher.refreshTasks() }
        }

        val month = YearMonth.from(LocalDate.now(clock))
        scope.launch {
            combine(
                upi.observeRecent(1),
                upi.observeMonthDebitTotal(month),
                upi.observeBudget(month),
            ) { latest, total, budget -> Triple(latest.firstOrNull()?.let { it.id to it.category }, total, budget?.limitInPaise) }
                .distinctUntilChanged()
                .debounce(DEBOUNCE_MS)
                .collect { refresher.refreshSpend() }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 400L
    }
}
