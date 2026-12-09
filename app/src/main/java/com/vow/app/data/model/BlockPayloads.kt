package com.vow.app.data.model

import com.vow.app.data.db.entity.BlockType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ChecklistItem(val text: String = "", val checked: Boolean = false)

@Serializable
data class ChecklistPayload(val items: List<ChecklistItem> = listOf(ChecklistItem()), val color: Int = 0)

/**
 * Focus Timer state persisted inside the TIMER block.
 *
 * A running session stores both wall-clock and `SystemClock.elapsedRealtime()` starts.
 * Elapsed time uses the monotonic clock, so changing the system time cannot fake focus.
 * If the device reboots mid-session (elapsedRealtime goes backwards) the session is void.
 */
@Serializable
data class TimerPayload(
    val plannedMinutes: Int = 25,
    val startedAtWallMillis: Long? = null,
    val startedAtElapsedMillis: Long? = null,
    val creditedMinutes: Int = 0,
    /**
     * Scheduled window in minutes after midnight of [windowDay]. Null = a free timer with no
     * schedule. An end past midnight is stored above 1439 (9 PM – 1 AM is 1260..1500).
     */
    val windowStartMin: Int? = null,
    val windowEndMin: Int? = null,
    /** Epoch day the window starts on. Null for tasks made before overnight windows existed. */
    val windowDay: Long? = null,
) {
    val isRunning: Boolean get() = startedAtElapsedMillis != null
    val hasWindow: Boolean get() = windowStartMin != null && windowEndMin != null
}

/** "9:00 PM – 1:00 AM (next day)" for a task window. */
fun formatWindow(startMin: Int, endMin: Int): String =
    "${formatClockTime(startMin)} – ${formatClockTime(endMin)}" + if (endMin >= TaskWindow.DAY) " (next day)" else ""

/**
 * Task time windows, including ones that run past midnight. Pure, so it is unit tested.
 */
object TaskWindow {
    const val DAY = 24 * 60

    enum class State { Before, Open, After }

    /** End minute for a picked start and end: an end at or before the start means the next day. */
    fun endFor(startMin: Int, endMin: Int): Int = if (endMin > startMin) endMin else endMin + DAY

    fun durationMinutes(startMin: Int, endMin: Int): Int = endFor(startMin, endMin) - startMin

    /** Start and end can't be the same time. */
    fun isValid(startMin: Int, endMin: Int): Boolean = startMin != endMin

    /** Minutes since midnight of the window's day (above 1439 after midnight). */
    fun minuteInWindowDay(nowMillis: Long, windowDay: Long?, zone: java.time.ZoneId): Int {
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        val day = windowDay?.let(java.time.LocalDate::ofEpochDay) ?: now.toLocalDate()
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return Math.floorDiv(nowMillis - start, 60_000L).coerceIn(-DAY.toLong() * 400, DAY.toLong() * 400).toInt()
    }

    /** Midnight (millis) that the window's minutes count from. */
    fun dayStartMillis(nowMillis: Long, windowDay: Long?, zone: java.time.ZoneId): Long {
        val day = windowDay?.let(java.time.LocalDate::ofEpochDay)
            ?: java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return day.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun state(p: TimerPayload, nowMillis: Long, zone: java.time.ZoneId): State {
        val m = minuteInWindowDay(nowMillis, p.windowDay, zone)
        return when {
            m < p.windowStartMin!! -> State.Before
            m >= p.windowEndMin!! -> State.After
            else -> State.Open
        }
    }
}

/** "8:00 AM" style label for minutes after midnight. */
fun formatClockTime(minOfDay: Int): String {
    val h = (minOfDay / 60) % 24
    val m = minOfDay % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

@Serializable
data class CodePayload(val language: String = "")

object BlockPayloads {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun defaultFor(type: BlockType): String = when (type) {
        BlockType.CHECKLIST -> encodeChecklist(ChecklistPayload())
        BlockType.TIMER -> encodeTimer(TimerPayload())
        BlockType.CODE -> json.encodeToString(CodePayload.serializer(), CodePayload())
        else -> "{}"
    }

    fun checklist(raw: String): ChecklistPayload =
        runCatching { json.decodeFromString(ChecklistPayload.serializer(), raw) }.getOrDefault(ChecklistPayload())

    fun encodeChecklist(payload: ChecklistPayload): String = json.encodeToString(ChecklistPayload.serializer(), payload)

    fun timer(raw: String): TimerPayload =
        runCatching { json.decodeFromString(TimerPayload.serializer(), raw) }.getOrDefault(TimerPayload())

    fun encodeTimer(payload: TimerPayload): String = json.encodeToString(TimerPayload.serializer(), payload)
}
