package com.vow.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TaskWindowTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 9)
    private val ninePm = 21 * 60 + 5
    private val oneAm = 1 * 60 + 5

    private fun at(date: LocalDate, h: Int, m: Int) = LocalDateTime.of(date, java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    private val overnight = TimerPayload(
        windowStartMin = ninePm,
        windowEndMin = TaskWindow.endFor(ninePm, oneAm),
        windowDay = day.toEpochDay(),
    )

    @Test
    fun endBeforeStartMeansNextDay() {
        assertEquals(24 * 60 + oneAm, TaskWindow.endFor(ninePm, oneAm))
        assertEquals(240, TaskWindow.durationMinutes(ninePm, oneAm))
        assertEquals(240, TaskWindow.durationMinutes(8 * 60, 12 * 60))
        assertFalse(TaskWindow.isValid(ninePm, ninePm))
    }

    @Test
    fun labelSaysNextDay() {
        assertEquals("9:05 PM – 1:05 AM (next day)", formatWindow(ninePm, TaskWindow.endFor(ninePm, oneAm)))
        assertEquals("8:00 AM – 12:00 PM", formatWindow(8 * 60, 12 * 60))
    }

    @Test
    fun overnightWindowIsOpenAcrossMidnight() {
        assertEquals(TaskWindow.State.Before, TaskWindow.state(overnight, at(day, 20, 0), zone))
        assertEquals(TaskWindow.State.Open, TaskWindow.state(overnight, at(day, 23, 30), zone))
        assertEquals(TaskWindow.State.Open, TaskWindow.state(overnight, at(day.plusDays(1), 0, 30), zone))
        assertEquals(TaskWindow.State.After, TaskWindow.state(overnight, at(day.plusDays(1), 2, 0), zone))
    }

    @Test
    fun windowMinutesCountFromTheWindowsOwnDay() {
        assertEquals(24 * 60 + 30, TaskWindow.minuteInWindowDay(at(day.plusDays(1), 0, 30), day.toEpochDay(), zone))
        assertEquals(at(day, 0, 0), TaskWindow.dayStartMillis(at(day.plusDays(1), 0, 30), day.toEpochDay(), zone))
    }

    @Test
    fun oldTasksWithoutADayStillWorkSameDay() {
        val old = TimerPayload(windowStartMin = 8 * 60, windowEndMin = 12 * 60)
        assertEquals(TaskWindow.State.Open, TaskWindow.state(old, at(day, 9, 0), zone))
        assertEquals(TaskWindow.State.After, TaskWindow.state(old, at(day, 13, 0), zone))
    }
}
