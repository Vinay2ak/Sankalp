package com.vow.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import com.vow.app.ui.shell.VowApp
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.ObsidianSignalTokens
import com.vow.app.upi.PaymentDraft
import dagger.hilt.android.AndroidEntryPoint

/** Single-activity host for the VOW navigation shell. Handles widget task deep links. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** Task id from a widget tap ("vow://task/{id}"), consumed once by the shell. */
    private val pendingTaskId = mutableStateOf<Long?>(null)

    /** Payment prompt tap, consumed once by the shell. */
    private val pendingPayment = mutableStateOf<PaymentDraft?>(null)

    /** Set when the lock page asks for today's tasks; a fresh value re-triggers the jump. */
    private val pendingOpenToday = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val canvas = ObsidianSignalTokens.Canvas.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(canvas),
            navigationBarStyle = SystemBarStyle.dark(canvas),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingTaskId.value = taskIdFrom(intent)
            pendingPayment.value = PaymentDraft.from(intent?.dataString)
            if (intent?.getBooleanExtra(EXTRA_OPEN_TODAY, false) == true) pendingOpenToday.value = System.nanoTime()
        }

        setContent {
            ObsidianSignalTheme {
                VowApp(
                    deepLinkTaskId = pendingTaskId.value,
                    onDeepLinkConsumed = { pendingTaskId.value = null },
                    paymentDraft = pendingPayment.value,
                    onPaymentDraftConsumed = { pendingPayment.value = null },
                    openTodayRequest = pendingOpenToday.value,
                    onOpenTodayConsumed = { pendingOpenToday.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        taskIdFrom(intent)?.let { pendingTaskId.value = it }
        PaymentDraft.from(intent.dataString)?.let { pendingPayment.value = it }
        if (intent.getBooleanExtra(EXTRA_OPEN_TODAY, false)) pendingOpenToday.value = System.nanoTime()
    }

    private fun taskIdFrom(intent: Intent?): Long? {
        val data = intent?.data?.toString() ?: return null
        if (!data.startsWith(DEEP_LINK_TASK_PREFIX)) return null
        return data.removePrefix(DEEP_LINK_TASK_PREFIX).toLongOrNull()
    }

    companion object {
        const val DEEP_LINK_TASK_PREFIX = "vow://task/"

        /** Boolean extra: open straight on the Today tab (today's tasks). */
        const val EXTRA_OPEN_TODAY = "open_today"
    }
}
