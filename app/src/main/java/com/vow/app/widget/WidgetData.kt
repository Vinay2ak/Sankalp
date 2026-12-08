package com.vow.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.vow.app.MainActivity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.UpiTransactionEntity
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.data.repository.WorkspaceRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun lockRepository(): LockRepository
    fun workspaceRepository(): WorkspaceRepository
    fun upiExpenseRepository(): UpiExpenseRepository
    fun clock(): Clock
}

data class WidgetTask(val id: Long, val title: String, val focusLogged: Int, val focusRequired: Int)

data class TasksWidgetData(
    val hasContract: Boolean = false,
    val planning: Boolean = false,
    val dayNumber: Int = 0,
    val status: DayStatus? = null,
    val total: Int = 0,
    val verified: Int = 0,
    val remaining: List<WidgetTask> = emptyList(),
) {
    val progress: Float get() = if (total == 0) 0f else verified.toFloat() / total
}

data class SpendWidgetData(
    val month: YearMonth,
    val todayPaise: Long,
    val monthPaise: Long,
    val budgetPaise: Long?,
    val latest: UpiTransactionEntity?,
) {
    val burn: Float get() = if (budgetPaise == null || budgetPaise <= 0) 0f else (monthPaise.toFloat() / budgetPaise).coerceIn(0f, 1f)
    val overBudget: Boolean get() = budgetPaise != null && monthPaise > budgetPaise
}

/** One-shot reads for widget renders. Glance calls these off the main thread. */
object WidgetDataLoader {

    private fun deps(context: Context) =
        EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)

    suspend fun tasks(context: Context): TasksWidgetData {
        val deps = deps(context)
        val active = deps.lockRepository().observeActiveDay().first() ?: return TasksWidgetData()
        val tasks = deps.workspaceRepository().getTasksForDay(active.plan.id)
        return TasksWidgetData(
            hasContract = true,
            planning = active.isPlanning,
            dayNumber = active.plan.dayNumber,
            status = active.plan.status,
            total = tasks.size,
            verified = tasks.count { it.gate?.isVerified == true },
            remaining = tasks
                .filter { it.gate?.isVerified != true }
                .map { WidgetTask(it.task.id, it.task.title, it.gate?.loggedFocusMinutes ?: 0, it.gate?.requiredFocusMinutes ?: 0) },
        )
    }

    suspend fun spend(context: Context): SpendWidgetData {
        val deps = deps(context)
        val upi = deps.upiExpenseRepository()
        val clock = deps.clock()
        val today = LocalDate.now(clock)
        val month = YearMonth.from(today)
        val start = today.atStartOfDay(clock.zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        return SpendWidgetData(
            month = month,
            todayPaise = upi.observeDayDebitTotal(start, end).first(),
            monthPaise = upi.observeMonthDebitTotal(month).first(),
            budgetPaise = upi.observeBudget(month).first()?.limitInPaise,
            latest = upi.observeRecent(1).first().firstOrNull(),
        )
    }

    /** Explicit intent with a unique data URI, so each task row gets its own PendingIntent. */
    fun openTaskIntent(context: Context, taskId: Long): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("${MainActivity.DEEP_LINK_TASK_PREFIX}$taskId"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
