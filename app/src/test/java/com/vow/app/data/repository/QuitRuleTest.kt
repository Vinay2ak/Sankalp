package com.vow.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class QuitRuleTest {
    @Test
    fun quittingTheLastTaskEndsTheDay() {
        assertEquals(QuitOutcome.DayEnded, QuitRule.after(remainingTasks = 0, verifiedTasks = 0, verifiedFocusMinutes = 0))
    }

    @Test
    fun quittingWhenTheRestAreDoneUnlocksTheDay() {
        assertEquals(QuitOutcome.DayDone(xp = 90), QuitRule.after(remainingTasks = 2, verifiedTasks = 2, verifiedFocusMinutes = 90))
    }

    @Test
    fun quittingOneOfSeveralKeepsTheLock() {
        assertEquals(QuitOutcome.TasksLeft(unfinished = 2), QuitRule.after(remainingTasks = 3, verifiedTasks = 1, verifiedFocusMinutes = 30))
    }
}
