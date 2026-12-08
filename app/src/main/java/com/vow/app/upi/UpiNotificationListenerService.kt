package com.vow.app.upi

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.vow.app.BuildConfig
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.widget.WidgetRefresher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UPI capture from notifications. Never SMS, and never the network.
 *
 * Privacy contract:
 * - Any package outside [UpiNotificationParser.WHITELIST] is dropped on the first line,
 *   before the notification object or its extras are touched.
 * - Notification text is never logged. Release builds strip every Log call below WARN
 *   (see proguard-rules.pro), and the WARN/ERROR lines here carry only the source enum.
 * - Captures go only to the SQLCipher-encrypted Room ledger.
 */
@AndroidEntryPoint
class UpiNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var repository: UpiExpenseRepository
    @Inject lateinit var widgets: WidgetRefresher
    @Inject lateinit var watcher: PaymentWatcher
    @Inject lateinit var prompter: PaymentPrompter

    private var watching: Job? = null

    /** Owned by this service and cancelled in [onDestroy]. Room writes take milliseconds. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onListenerConnected() {
        if (watching?.isActive != true) watching = scope.launch { watcher.run() }
    }

    override fun onListenerDisconnected() {
        watching?.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg !in UpiNotificationParser.WHITELIST) return

        val parsed = try {
            val notification = sbn.notification ?: return
            if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
            val extras = notification.extras ?: return
            UpiNotificationParser.parse(
                UpiNotification(
                    packageName = pkg,
                    title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                    text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                    bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
                    postedAt = sbn.postTime,
                ),
            )
        } catch (e: RuntimeException) {
            // Malformed extras from a whitelisted app: skip it, never crash the listener.
            Log.w(TAG, "Unreadable notification skipped")
            null
        } ?: return

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Captured ${parsed.source} ${parsed.direction} (${parsed.amountInPaise} paise)")
        }

        scope.launch {
            try {
                val result = repository.record(parsed)
                if (result is UpiExpenseRepository.RecordResult.Inserted) {
                    widgets.refreshSpend()
                    if (parsed.direction == TxDirection.DEBIT) prompter.captured(parsed)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to store ${parsed.source} capture: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "UpiListener"
    }
}
