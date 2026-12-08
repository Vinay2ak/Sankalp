package com.vow.app.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.vow.app.MainActivity
import com.vow.app.R
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.repository.LockRepository
import com.vow.app.widget.WidgetRefresher
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.theme.ObsidianSignalTokens
import androidx.compose.ui.graphics.toArgb
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject

/**
 * Foreground (specialUse) engine for an armed contract. It keeps the process, and so the
 * [LockStateCache], alive on aggressive OEM builds, runs the [AppBlocker], and shows the live
 * lock state in a silent ongoing notification. It stops itself when no frozen contract exists.
 */
@AndroidEntryPoint
class LockEngineService : LifecycleService() {

    @Inject lateinit var cache: LockStateCache
    @Inject lateinit var lock: LockRepository
    @Inject lateinit var widgets: WidgetRefresher
    @Inject lateinit var health: LockHealthLog
    @Inject lateinit var blocker: AppBlocker

    /** True once this service decided to stop itself, so the silence after it is not a kill. */
    private var stoppingCleanly = false

    /**
     * Day rollover triggers. Without these, the next contract day would stay LOCKED (not
     * enforced) after midnight until the user happened to open SANKALP.
     */
    private val rolloverReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lifecycleScope.launch { rollover() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val first = cache.snapshot.value
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(first, testing = health.testStartedAt.value != null),
                foregroundType(),
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "Foreground start refused", e)
            stopSelf()
            return
        }

        // Lock Health Check: a silence since the last beat means the phone killed the engine.
        health.onEngineStart()
        // Enforcement: locks the screen when a restricted app comes to the front on an armed day.
        lifecycleScope.launch { blocker.run() }
        lifecycleScope.launch {
            while (!stoppingCleanly) {
                health.beat()
                // Re-post from the live state each minute, so the status line can never stay stale.
                val snapshot = cache.snapshot.value
                if (snapshot.loaded) {
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, buildNotification(snapshot, health.testStartedAt.value != null))
                }
                delay(LockHealthPolicy.BEAT_MILLIS)
            }
        }

        lifecycleScope.launch {
            combine(cache.snapshot, health.testStartedAt) { snapshot, test -> snapshot to (test != null) }
                .collect { (snapshot, testing) ->
                    if (snapshot.loaded && !snapshot.contractFrozen && !testing) {
                        stoppingCleanly = true
                        health.markCleanStop()
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            ?.notify(NOTIFICATION_ID, buildNotification(snapshot, testing))
                    }
                }
        }

        ContextCompat.registerReceiver(
            this,
            rolloverReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        lifecycleScope.launch { midnightLoop() }
    }

    override fun onDestroy() {
        if (stoppingCleanly) health.markCleanStop()
        runCatching { unregisterReceiver(rolloverReceiver) }
        super.onDestroy()
    }

    /** Sleeps until just after local midnight, rolls the contract over, repeats. */
    private suspend fun midnightLoop() {
        while (true) {
            val now = ZonedDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusSeconds(2)
            delay(Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1_000L))
            rollover()
        }
    }

    private suspend fun rollover() {
        try {
            lock.syncRollover()
            // "Today" totals and the day badge change at midnight even when no row does.
            widgets.refreshAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Rollover failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    private fun buildNotification(s: LockSnapshot, testing: Boolean = false): Notification {
        val (title, text) = when (s.dayStatus) {
            DayStatus.ARMED -> "LOCK ARMED · DAY ${s.dayNumber.twoDigits()}/30" to
                "${s.remainingTasks.size} task${if (s.remainingTasks.size == 1) "" else "s"} left to unlock"
            DayStatus.UNLOCKED -> "UNLOCKED · DAY ${s.dayNumber.twoDigits()}/30" to "Leisure window open"
            DayStatus.SCARRED -> "SCARRED · DAY ${s.dayNumber.twoDigits()}/30" to "Override used today"
            else -> if (testing) {
                "LOCK HEALTH TEST" to "Checking SANKALP stays alive on this phone for 24 hours"
            } else {
                "SANKALP" to "Contract standing by"
            }
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vow)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(
                when (s.dayStatus) {
                    DayStatus.UNLOCKED -> ObsidianSignalTokens.Emerald
                    DayStatus.SCARRED -> ObsidianSignalTokens.Amber
                    else -> ObsidianSignalTokens.Vermilion
                }.toArgb(),
            )
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .build()
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    companion object {
        private const val TAG = "LockEngine"
        private const val CHANNEL_ID = "vow_lock_engine"
        private const val NOTIFICATION_ID = 3001

        /**
         * Starts the heartbeat. Android refuses background foreground-service starts in some
         * states; callers are the foreground app and boot receiver, and
         * a refusal is logged, not thrown.
         */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, LockEngineService::class.java))
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not start lock engine service", e)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.lock_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.lock_channel_description)
                    setShowBadge(false)
                },
            )
        }
    }
}
