package com.vow.app.domain

import android.util.Log
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.VowRuleViolation
import com.vow.app.data.repository.WorkspaceRepository
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Verifies one task's proof gate. If that was the last open gate of an ARMED day, the day
 * flips to UNLOCKED, XP is awarded, and tomorrow's Future-Path briefing is generated.
 */
class VerifyTaskUseCase @Inject constructor(
    private val workspace: WorkspaceRepository,
    private val lock: LockRepository,
    private val briefings: BriefingService,
) {
    sealed interface Outcome {
        data object TaskVerified : Outcome
        data class DayUnlocked(val contractId: Long, val dayNumber: Int, val xpAwarded: Int) : Outcome
    }

    suspend operator fun invoke(taskId: Long): Outcome {
        val planId = workspace.verifyTask(taskId)
        if (!lock.allGatesVerified(planId)) return Outcome.TaskVerified
        val plan = lock.getPlan(planId) ?: return Outcome.TaskVerified

        val xp = try {
            lock.completeDay(plan.contractId, plan.dayNumber)
        } catch (_: VowRuleViolation.DayNotArmed) {
            // A concurrent verify already closed the day.
            return Outcome.TaskVerified
        }

        try {
            briefings.generateAndSave(plan.contractId, plan.dayNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The day is already unlocked; the Reward screen regenerates a missing briefing.
            Log.w(TAG, "Briefing generation deferred for day ${plan.dayNumber}", e)
        }
        return Outcome.DayUnlocked(plan.contractId, plan.dayNumber, xp)
    }

    private companion object {
        const val TAG = "VerifyTask"
    }
}
