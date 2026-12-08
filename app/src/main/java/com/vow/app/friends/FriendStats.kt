package com.vow.app.friends

import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/**
 * The only numbers the Friends Circle ever shares, all computed on the phone from the
 * contract's days. Pure functions, unit-tested.
 */
data class SharedStats(
    val weekId: String,
    val weekXp: Int,
    val totalXp: Int,
    val streak: Int,
    val day: Int,
    val doneToday: Boolean,
)

object FriendStats {

    /** ISO week id like "2026-W49". The leaderboard resets every Monday. */
    fun weekId(date: LocalDate): String =
        "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    fun compute(days: List<DailyPlanEntity>, currentDay: Int, now: Instant, zone: ZoneId): SharedStats {
        val today = now.atZone(zone).toLocalDate()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekStart = monday.atStartOfDay(zone).toInstant().toEpochMilli()

        val weekXp = days
            .filter { it.completedAt != null && it.completedAt >= weekStart }
            .sumOf { it.xpAwarded }

        // Streak: unlocked days in a row, counting back from the newest closed day.
        val closed = days.filter { it.status == DayStatus.UNLOCKED || it.status == DayStatus.SCARRED }
            .sortedByDescending { it.dayNumber }
        var streak = 0
        for (d in closed) {
            if (d.status == DayStatus.UNLOCKED) streak++ else break
        }

        val doneToday = days.any { d ->
            d.status == DayStatus.UNLOCKED && d.completedAt != null &&
                Instant.ofEpochMilli(d.completedAt).atZone(zone).toLocalDate() == today
        }

        return SharedStats(
            weekId = weekId(today),
            weekXp = weekXp,
            totalXp = days.sumOf { it.xpAwarded },
            streak = streak,
            day = currentDay,
            doneToday = doneToday,
        )
    }

    // ── Levels ───────────────────────────────────────────────────────────

    data class Level(val name: String, val minXp: Int)

    val LEVELS = listOf(
        Level("Beginner", 0),
        Level("Focused", 250),
        Level("Disciplined", 750),
        Level("Warrior", 1500),
        Level("Master", 3000),
        Level("Legend", 5000),
    )

    data class LevelProgress(val level: Level, val next: Level?, val fraction: Float, val xpToNext: Int)

    fun level(totalXp: Int): LevelProgress {
        val current = LEVELS.last { totalXp >= it.minXp }
        val next = LEVELS.firstOrNull { it.minXp > totalXp }
        if (next == null) return LevelProgress(current, null, 1f, 0)
        val span = (next.minXp - current.minXp).toFloat()
        return LevelProgress(
            level = current,
            next = next,
            fraction = ((totalXp - current.minXp) / span).coerceIn(0f, 1f),
            xpToNext = next.minXp - totalXp,
        )
    }

    // ── Friend codes ─────────────────────────────────────────────────────

    /** No 0/O, 1/I/L: easy to read out loud and type. */
    private const val CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

    fun newCode(random: Random = Random.Default): String =
        (1..6).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")

    /** "snk-7q2 m4" → "7Q2M4…": accepts the code however the friend typed it. */
    fun normalizeCode(raw: String): String =
        raw.uppercase().removePrefix("SNK").filter { it in CODE_ALPHABET }

    fun display(code: String): String = "SNK-" + code

    /** Nicknames: 2..20 visible characters, no line breaks. */
    fun cleanNickname(raw: String): String? =
        raw.replace(Regex("""\s+"""), " ").trim().take(20).takeIf { it.length >= 2 }
}
