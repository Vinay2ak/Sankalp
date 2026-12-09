package com.vow.app.data.repository

/** What happens to the day after a task is quit. Pure, so it is unit tested. */
sealed interface QuitOutcome {
    /** Other unfinished tasks remain: the day (and the app lock) carries on. */
    data class TasksLeft(val unfinished: Int) : QuitOutcome

    /** Every remaining task is already done: the day unlocks normally with its XP. */
    data class DayDone(val xp: Int) : QuitOutcome

    /** No tasks are left: the day ends with 0 XP and the blocked apps are released. */
    data object DayEnded : QuitOutcome
}

object QuitRule {
    fun after(remainingTasks: Int, verifiedTasks: Int, verifiedFocusMinutes: Int): QuitOutcome = when {
        remainingTasks == 0 -> QuitOutcome.DayEnded
        verifiedTasks >= remainingTasks -> QuitOutcome.DayDone(verifiedFocusMinutes * LockRepository.XP_PER_MINUTE)
        else -> QuitOutcome.TasksLeft(remainingTasks - verifiedTasks)
    }
}
