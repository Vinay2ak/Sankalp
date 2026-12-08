package com.vow.app.lock

import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.repository.ActiveDay
import com.vow.app.data.repository.JsonLists
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.WorkspaceRepository
import com.vow.app.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide hot cache of the lock state. Room queries run on Room's executors; consumers
 * read [snapshot].value, an O(1) field read that is safe on the main thread.
 */
@Singleton
class LockStateCache @Inject constructor(
    lock: LockRepository,
    workspace: WorkspaceRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val snapshot: StateFlow<LockSnapshot> = lock.observeActiveDay()
        .flatMapLatest { active ->
            if (active == null) {
                flowOf(LockSnapshot(loaded = true))
            } else {
                workspace.observeTasksForDay(active.plan.id).map { tasks -> build(active, tasks) }
            }
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, LockSnapshot())

    private fun build(active: ActiveDay, tasks: List<TaskWithDetails>): LockSnapshot {
        val contract = active.contract
        return LockSnapshot(
            loaded = true,
            contractFrozen = contract.isFrozen,
            dayNumber = active.plan.dayNumber,
            goal = contract.goal,
            dayStatus = active.plan.status,
            lockWindowStart = contract.lockWindowStart,
            lockWindowEnd = contract.lockWindowEnd,
            restrictedPackages = JsonLists.decode(contract.restrictedPackagesJson).toSet(),
            restrictedDomains = JsonLists.decode(contract.restrictedDomainsJson).toSet(),
            remainingTasks = tasks
                .filter { it.gate?.isVerified != true }
                .map { t ->
                    RemainingTask(
                        title = t.task.title,
                        focusLogged = t.gate?.loggedFocusMinutes ?: 0,
                        focusRequired = t.gate?.requiredFocusMinutes ?: 0,
                        words = t.gate?.currentWordCount ?: 0,
                        minWords = t.gate?.minWordCount ?: 0,
                    )
                },
        )
    }
}
