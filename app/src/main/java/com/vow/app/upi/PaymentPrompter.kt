package com.vow.app.upi

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.vow.app.MainActivity
import com.vow.app.R
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** A payment waiting for its amount and name. [time] is when it was paid, not when it is saved. */
data class PaymentDraft(val source: UpiSource, val time: Long) {
    val notificationId: Int get() = (time / 1000).toInt()

    fun toUri(): Uri = Uri.parse("$PREFIX${source.name}/$time")

    companion object {
        private const val PREFIX = "vow://payment/"

        fun from(uri: String?): PaymentDraft? {
            val parts = uri?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.split('/') ?: return null
            val source = UpiSource.entries.firstOrNull { it.name == parts.getOrNull(0) } ?: return null
            return PaymentDraft(source, parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return null)
        }
    }
}

/** "Did you just pay?" and "Saved" notifications. */
@Singleton
class PaymentPrompter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: UpiExpenseRepository,
    private val apps: PaymentApps,
) {
    private val manager = NotificationManagerCompat.from(context)
    private val open = LinkedHashSet<PaymentDraft>()

    suspend fun ask(payment: DetectedPayment) {
        val draft = PaymentDraft(payment.source, payment.time)
        if (draft.source !in apps.selected.value) return
        // The payment app's own notification may already have been captured with full details.
        if (repository.hasDebitNear(draft.source, draft.time)) return
        synchronized(open) { open += draft }
        show(
            draft,
            "You made a payment from ${appName(payment.packageName)}",
            "Tap to add it to SANKALP · ${timeText(draft.time)}",
        )
    }

    /** The typed reply had no usable amount and name; ask again so the payment isn't lost. */
    fun askAgain(draft: PaymentDraft) =
        show(draft, "Amount and name needed", "Type it like this: 120 Sharma Store")

    fun saved(draft: PaymentDraft, amountInPaise: Long, paidTo: String) {
        synchronized(open) { open -= draft }
        post(
            draft.notificationId,
            base(draft)
                .setContentTitle("Saved in SANKALP")
                .setContentText("${InrFormat.format(amountInPaise)} to $paidTo · ${timeText(draft.time)}")
                .setSilent(true)
                // Just opens SANKALP: the add form must not come back for a saved payment.
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .setTimeoutAfter(SAVED_TIMEOUT_MILLIS),
        )
    }

    /** A payment notification was captured automatically, so its question is no longer needed. */
    fun captured(parsed: ParsedUpiTransaction) {
        val answered = synchronized(open) {
            open.filter { it.source == parsed.source && parsed.timestamp - it.time in -60_000L..60_000L }.also { open -= it.toSet() }
        }
        answered.forEach { manager.cancel(it.notificationId) }
        saved(PaymentDraft(parsed.source, parsed.timestamp), parsed.amountInPaise, parsed.merchantName)
    }

    private fun show(draft: PaymentDraft, title: String, text: String) {
        val reply = PendingIntent.getBroadcast(
            context,
            draft.notificationId,
            Intent(context, PaymentReplyReceiver::class.java).setData(draft.toUri()),
            // The system writes the typed text into this intent, so it must be mutable. It is explicit.
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        )
        post(
            draft.notificationId,
            base(draft)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .addAction(
                    NotificationCompat.Action.Builder(R.drawable.ic_stat_vow, "Type amount & name", reply)
                        .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("120 Sharma Store").build())
                        .setAuthenticationRequired(true)
                        .build(),
                ),
        )
    }

    private fun base(draft: PaymentDraft): NotificationCompat.Builder {
        val tap = PendingIntent.getActivity(
            context,
            draft.notificationId,
            Intent(context, MainActivity::class.java)
                .setData(draft.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vow)
            .setColor(ObsidianSignalTokens.Vermilion.toArgb())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setWhen(draft.time)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(tap)
    }

    @SuppressLint("MissingPermission") // Guarded by areNotificationsEnabled().
    private fun post(id: Int, builder: NotificationCompat.Builder) {
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Payment prompts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks to add a payment right after you make one."
            },
        )
        manager.notify(id, builder.build())
    }

    private fun appName(packageName: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        "UPI"
    }

    private fun timeText(millis: Long): String =
        TIME.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    companion object {
        const val KEY_REPLY = "payment_reply"
        private const val CHANNEL_ID = "vow_payment_prompts"
        private const val SAVED_TIMEOUT_MILLIS = 10_000L
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, h:mm a")
    }
}
