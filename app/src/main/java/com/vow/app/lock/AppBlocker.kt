package com.vow.app.lock

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vow.app.MainActivity
import com.vow.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Blocks restricted apps WITHOUT an accessibility service or a drawn overlay, so UPI apps keep
 * working.
 *
 * Usage access tells SANKALP which app just came to the front. If it is on today's list while
 * the day is armed, SANKALP opens its own lock page ([BlockedActivity]) in front of it. Fails
 * open: with no usage access or no loaded lock state, nothing is blocked; without "Display over
 * other apps", only a notice is posted.
 */
@Singleton
class AppBlocker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cache: LockStateCache,
    private val protection: ProtectionChecker,
) {
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    private var foreground: String? = null
    private var lastQueryAt = 0L
    private var lastBlockAt = 0L
    private var runtimeSafe: Set<String> = emptySet()
    private var runtimeSafeAt = 0L
    private val labels = HashMap<String, String>()

    /** Runs until cancelled. Polls fast only while it matters: screen on, day armed, a list set. */
    suspend fun run() {
        ensureChannel()
        while (true) {
            val wait = try {
                tick()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Block check skipped", e)
                IDLE_MS
            }
            delay(wait)
        }
    }

    private fun tick(): Long {
        val snapshot = cache.snapshot.value
        val minute = LocalTime.now().let { it.hour * 60 + it.minute }
        if (!snapshot.isEnforcing(minute) || snapshot.restrictedPackages.isEmpty()) {
            lastQueryAt = 0L
            return IDLE_MS
        }
        if (power?.isInteractive != true || keyguard?.isKeyguardLocked == true) return SCREEN_OFF_MS
        if (!protection.hasUsageAccess()) return IDLE_MS

        val now = System.currentTimeMillis()
        updateForeground(now)
        val pkg = foreground
        if (LockPolicy.shouldBlock(pkg, snapshot, minute, context.packageName, safeList(now)) &&
            now - lastBlockAt > BLOCK_DEBOUNCE_MS
        ) {
            lastBlockAt = now
            block(pkg!!, snapshot)
        }
        return ACTIVE_MS
    }

    /** Reads the app-resume events since the last check; the newest one is the app in front. */
    private fun updateForeground(now: Long) {
        val from = if (lastQueryAt == 0L) now - FIRST_LOOKBACK_MS else lastQueryAt - OVERLAP_MS
        lastQueryAt = now
        val events = usage?.queryEvents(from, now) ?: return
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == RESUMED) foreground = event.packageName
        }
    }

    /**
     * Puts SANKALP's lock page in front of the blocked app. Android only lets a background app
     * open a screen when it holds "Display over other apps"; SANKALP never draws an overlay
     * with it. Without it, only the notice is posted.
     */
    private fun block(pkg: String, snapshot: LockSnapshot) {
        val label = labelOf(pkg)
        if (Settings.canDrawOverlays(context)) {
            try {
                context.startActivity(BlockedActivity.intent(context, label, pkg))
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Lock page refused", e)
            }
        }
        notifyBlocked(label, snapshot.remainingTasks.size)
    }

    private fun notifyBlocked(label: String, tasksLeft: Int) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val tasks = "$tasksLeft task${if (tasksLeft == 1) "" else "s"}"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vow)
            .setContentTitle("$label is locked")
            .setContentText("Finish today's $tasks in SANKALP to unlock it.")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification refused", e)
        }
    }

    /** The default dialer and home launcher can change; re-read them every few minutes. */
    private fun safeList(now: Long): Set<String> {
        if (now - runtimeSafeAt < SAFE_LIST_TTL_MS) return runtimeSafe
        runtimeSafeAt = now
        runtimeSafe = buildSet {
            try {
                context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
            } catch (e: SecurityException) {
                Log.w(TAG, "Default dialer unavailable", e)
            }
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
                ?.takeIf { it != "android" }
                ?.let(::add)
        }
        return runtimeSafe
    }

    private fun labelOf(pkg: String): String = labels.getOrPut(pkg) {
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Blocked apps", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Tells you which app was locked and how many tasks are left."
                setShowBadge(false)
            },
        )
    }

    private companion object {
        const val TAG = "AppBlocker"
        const val CHANNEL_ID = "sankalp_blocked_apps"
        const val NOTIFICATION_ID = 3002

        /** UsageEvents.Event.ACTIVITY_RESUMED (API 29); same value as MOVE_TO_FOREGROUND below it. */
        const val RESUMED = 1

        const val ACTIVE_MS = 1_000L
        const val SCREEN_OFF_MS = 2_000L
        const val IDLE_MS = 10_000L
        const val BLOCK_DEBOUNCE_MS = 1_500L
        const val FIRST_LOOKBACK_MS = 10 * 60_000L
        const val OVERLAP_MS = 2_000L
        const val SAFE_LIST_TTL_MS = 5 * 60_000L
    }
}
