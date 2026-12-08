package com.vow.app.upi

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.vow.app.lock.ProtectionChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Polls Android's usage events for a UPI PIN screen closing, then asks the user about it.
 * It sees app and screen names only, never what is on a screen. Runs inside the notification
 * listener, which the system keeps bound, and idles while the screen is off.
 */
@Singleton
class PaymentWatcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val protection: ProtectionChecker,
    private val prompter: PaymentPrompter,
) {
    private val detector = PaymentScreenDetector()

    suspend fun run() {
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return
        val power = context.getSystemService(PowerManager::class.java) ?: return
        val startedAt = System.currentTimeMillis()
        var checkedUntil = startedAt
        while (true) {
            if (!power.isInteractive) {
                delay(SCREEN_OFF_POLL_MILLIS)
                continue
            }
            if (!protection.hasUsageAccess()) {
                checkedUntil = System.currentTimeMillis()
                delay(NO_ACCESS_POLL_MILLIS)
                continue
            }
            try {
                val now = System.currentTimeMillis()
                // Events can be published a little late, so each read overlaps the last one.
                val from = maxOf(checkedUntil - OVERLAP_MILLIS, startedAt, now - MAX_CATCH_UP_MILLIS)
                detector.detect(read(usage, from, now)).forEach { prompter.ask(it) }
                checkedUntil = now
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Payment check skipped: ${e.javaClass.simpleName}")
            }
            delay(POLL_MILLIS)
        }
    }

    @Suppress("DEPRECATION") // Same values as ACTIVITY_RESUMED / ACTIVITY_PAUSED, available from API 26.
    private fun read(usage: UsageStatsManager, from: Long, to: Long): List<ScreenEvent> {
        val events = usage.queryEvents(from, to) ?: return emptyList()
        val result = ArrayList<ScreenEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val closed = when (e.eventType) {
                UsageEvents.Event.MOVE_TO_BACKGROUND -> true
                UsageEvents.Event.MOVE_TO_FOREGROUND -> false
                else -> continue
            }
            result += ScreenEvent(e.packageName ?: continue, e.className ?: continue, closed, e.timeStamp)
        }
        return result
    }

    private companion object {
        const val TAG = "PaymentWatcher"
        const val POLL_MILLIS = 2_000L
        const val SCREEN_OFF_POLL_MILLIS = 5_000L
        const val NO_ACCESS_POLL_MILLIS = 15_000L
        const val OVERLAP_MILLIS = 5_000L
        const val MAX_CATCH_UP_MILLIS = 10 * 60_000L
    }
}
