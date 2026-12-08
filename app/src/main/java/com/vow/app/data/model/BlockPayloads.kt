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
    /** Scheduled window, minutes after local midnight. Null = a free timer with no schedule. */
    val windowStartMin: Int? = null,
    val windowEndMin: Int? = null,
) {
    val isRunning: Boolean get() = startedAtElapsedMillis != null
    val hasWindow: Boolean get() = windowStartMin != null && windowEndMin != null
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
