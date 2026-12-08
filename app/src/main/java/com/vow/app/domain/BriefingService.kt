package com.vow.app.domain

import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.data.repository.VowRuleViolation
import com.vow.app.data.repository.WorkspaceRepository
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** Gathers a day's notes, contract pace and UPI spend, then stores the Future-Path briefing. */
@Singleton
class BriefingService @Inject constructor(
    private val lock: LockRepository,
    private val workspace: WorkspaceRepository,
    private val upi: UpiExpenseRepository,
    private val clock: Clock,
) {
    suspend fun generateAndSave(contractId: Long, dayNumber: Int) {
        val contract = lock.getContract(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
        val days = lock.getDays(contractId)
        val plan = days.firstOrNull { it.dayNumber == dayNumber } ?: throw VowRuleViolation.NotFound("Day $dayNumber")
        val tasks = workspace.getTasksForDay(plan.id)

        val zone = clock.zone
        val today = LocalDate.now(clock)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val month = YearMonth.from(today)

        val briefing = BriefingGenerator.generate(
            BriefingInput(
                dayNumber = dayNumber,
                goal = contract.goal,
                tasks = tasks,
                days = days,
                todaySpendPaise = upi.observeDayDebitTotal(dayStart, dayEnd).first(),
                monthSpendPaise = upi.observeMonthDebitTotal(month).first(),
                monthBudgetPaise = upi.observeBudget(month).first()?.limitInPaise,
                dayOfMonth = today.dayOfMonth,
                daysInMonth = month.lengthOfMonth(),
            ),
        )

        lock.saveBriefing(
            contractId = contractId,
            dayNumber = dayNumber,
            tomorrowPriorities = briefing.tomorrowPriorities,
            bottleneckSummary = briefing.bottleneckSummary,
            trajectory30d = briefing.trajectory30d,
            trajectory90d = briefing.trajectory90d,
            spendFeedback = briefing.spendFeedback,
        )
    }
}
