package com.vow.app.lock

import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.repository.LockRepository

data class RemainingTask(
    val title: String,
    val focusLogged: Int,
    val focusRequired: Int,
    val words: Int,
    val minWords: Int,
)

/**
 * Immutable in-memory picture of the lock, rebuilt whenever Room changes. Consumers
 * read it without touching the database.
 */
data class LockSnapshot(
    val loaded: Boolean = false,
    val contractFrozen: Boolean = false,
    val dayNumber: Int = 0,
    val goal: String = "",
    val dayStatus: DayStatus? = null,
    val lockWindowStart: Int = 0,
    val lockWindowEnd: Int = 0,
    val restrictedPackages: Set<String> = emptySet(),
    val restrictedDomains: Set<String> = emptySet(),
    val remainingTasks: List<RemainingTask> = emptyList(),
) {
    /**
     * True when restrictions apply right now: armed day with at least one unfinished task,
     * frozen contract, inside the lock window. With no unfinished task there is nothing to
     * finish, so nothing is blocked.
     */
    fun isEnforcing(minuteOfDay: Int): Boolean =
        contractFrozen && dayStatus == DayStatus.ARMED && remainingTasks.isNotEmpty() &&
            LockRepository.isWithinLockWindow(lockWindowStart, lockWindowEnd, minuteOfDay)
}
