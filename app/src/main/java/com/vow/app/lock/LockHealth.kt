package com.vow.app.lock

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Why the lock engine stopped beating for a while. */
enum class GapCause { KILLED, REBOOT }

data class EngineGap(val startMillis: Long, val endMillis: Long, val cause: GapCause) {
    val minutes: Long get() = (endMillis - startMillis) / 60_000L
}

enum class HealthVerdict { NOT_TESTED, RUNNING, PASSED, FAILED }

data class LockHealthReport(
    val verdict: HealthVerdict = HealthVerdict.NOT_TESTED,
    val testStartedAt: Long? = null,
    val aliveNow: Boolean = false,
    val kills: Int = 0,
    val killedMinutes: Long = 0,
    val reboots: Int = 0,
    /** 0..1 progress through the 24-hour test. */
    val progress: Float = 0f,
)

/**
 * Pure rules for the Lock Health Check, so they are testable on the JVM.
 *
 * The lock engine beats once a minute. When it starts again after a silence longer than
 * [GAP_MILLIS], the silence is a gap: a REBOOT if the phone's uptime clock went backwards,
 * otherwise the phone KILLED it (battery saver, task cleaner, force-stop).
 */
object LockHealthPolicy {
    const val BEAT_MILLIS = 60_000L
    const val GAP_MILLIS = 3 * 60_000L
    const val TEST_MILLIS = 24 * 60 * 60_000L

    fun classifyGap(lastBeatWall: Long, lastBeatElapsed: Long, nowWall: Long, nowElapsed: Long): EngineGap? {
        if (lastBeatWall <= 0L) return null
        if (nowWall - lastBeatWall < GAP_MILLIS) return null
        val cause = if (nowElapsed < lastBeatElapsed) GapCause.REBOOT else GapCause.KILLED
        return EngineGap(lastBeatWall, nowWall, cause)
    }

    fun evaluate(testStartedAt: Long?, lastBeatWall: Long, gaps: List<EngineGap>, now: Long): LockHealthReport {
        val alive = lastBeatWall > 0L && now - lastBeatWall < GAP_MILLIS
        if (testStartedAt == null) return LockHealthReport(aliveNow = alive)
        val inTest = gaps.filter { it.endMillis >= testStartedAt }
        val killed = inTest.filter { it.cause == GapCause.KILLED }
        val elapsed = (now - testStartedAt).coerceAtLeast(0L)
        val verdict = when {
            killed.isNotEmpty() -> HealthVerdict.FAILED
            !alive && elapsed >= GAP_MILLIS -> HealthVerdict.FAILED
            elapsed >= TEST_MILLIS -> HealthVerdict.PASSED
            else -> HealthVerdict.RUNNING
        }
        return LockHealthReport(
            verdict = verdict,
            testStartedAt = testStartedAt,
            aliveNow = alive,
            kills = killed.size + if (!alive && elapsed >= GAP_MILLIS) 1 else 0,
            killedMinutes = killed.sumOf { it.minutes } +
                if (!alive && lastBeatWall > 0L && elapsed >= GAP_MILLIS) (now - lastBeatWall) / 60_000L else 0L,
            reboots = inTest.count { it.cause == GapCause.REBOOT },
            progress = (elapsed.toFloat() / TEST_MILLIS).coerceIn(0f, 1f),
        )
    }

    fun encode(gaps: List<EngineGap>): String =
        gaps.joinToString(";") { "${it.startMillis}:${it.endMillis}:${it.cause.name}" }

    fun decode(raw: String?): List<EngineGap> =
        raw.orEmpty().split(';').mapNotNull { part ->
            val bits = part.split(':')
            if (bits.size != 3) return@mapNotNull null
            val start = bits[0].toLongOrNull() ?: return@mapNotNull null
            val end = bits[1].toLongOrNull() ?: return@mapNotNull null
            val cause = GapCause.entries.firstOrNull { it.name == bits[2] } ?: return@mapNotNull null
            EngineGap(start, end, cause)
        }
}

/** On-device record of lock-engine heartbeats. Nothing leaves the phone. */
@Singleton
class LockHealthLog @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("lock_health", Context.MODE_PRIVATE)

    private val _testStartedAt = MutableStateFlow(prefs.getLong(KEY_TEST, 0L).takeIf { it > 0L })
    val testStartedAt: StateFlow<Long?> = _testStartedAt

    @Synchronized
    fun onEngineStart(nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()) {
        val gap = LockHealthPolicy.classifyGap(
            prefs.getLong(KEY_BEAT_WALL, 0L),
            prefs.getLong(KEY_BEAT_ELAPSED, 0L),
            nowWall,
            nowElapsed,
        )
        if (gap != null) {
            val gaps = (gaps() + gap).takeLast(MAX_GAPS)
            prefs.edit().putString(KEY_GAPS, LockHealthPolicy.encode(gaps)).apply()
        }
        beat(nowWall, nowElapsed)
    }

    @Synchronized
    fun beat(nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()) {
        prefs.edit().putLong(KEY_BEAT_WALL, nowWall).putLong(KEY_BEAT_ELAPSED, nowElapsed).apply()
    }

    /** The engine is stopping on purpose (no contract, no test): the silence after this is not a kill. */
    @Synchronized
    fun markCleanStop() {
        prefs.edit().putLong(KEY_BEAT_WALL, 0L).putLong(KEY_BEAT_ELAPSED, 0L).apply()
    }

    @Synchronized
    fun startTest(now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_TEST, now).putString(KEY_GAPS, "").apply()
        _testStartedAt.value = now
    }

    @Synchronized
    fun endTest() {
        prefs.edit().remove(KEY_TEST).apply()
        _testStartedAt.value = null
    }

    fun report(now: Long = System.currentTimeMillis()): LockHealthReport =
        LockHealthPolicy.evaluate(_testStartedAt.value, prefs.getLong(KEY_BEAT_WALL, 0L), gaps(), now)

    private fun gaps(): List<EngineGap> = LockHealthPolicy.decode(prefs.getString(KEY_GAPS, ""))

    private companion object {
        const val KEY_BEAT_WALL = "last_beat_wall"
        const val KEY_BEAT_ELAPSED = "last_beat_elapsed"
        const val KEY_TEST = "test_started_at"
        const val KEY_GAPS = "gaps"
        const val MAX_GAPS = 50
    }
}
