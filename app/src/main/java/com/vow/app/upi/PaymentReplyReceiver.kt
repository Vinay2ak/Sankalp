package com.vow.app.upi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.widget.WidgetRefresher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Saves "120 Sharma Store" typed straight into the payment notification. */
@AndroidEntryPoint
class PaymentReplyReceiver : BroadcastReceiver() {

    @Inject lateinit var repository: UpiExpenseRepository
    @Inject lateinit var prompter: PaymentPrompter
    @Inject lateinit var widgets: WidgetRefresher

    override fun onReceive(context: Context, intent: Intent) {
        val draft = PaymentDraft.from(intent.dataString) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PaymentPrompter.KEY_REPLY)?.toString().orEmpty()
        val entry = QuickEntry.parse(text)
        if (entry == null) {
            prompter.askAgain(draft)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                repository.addManual(draft.source, entry.amountInPaise, entry.paidTo, draft.time)
                widgets.refreshSpend()
                prompter.saved(draft, entry.amountInPaise, entry.paidTo)
            } catch (e: Exception) {
                Log.e("PaymentReply", "Could not save: ${e.javaClass.simpleName}")
                prompter.askAgain(draft)
            } finally {
                pending.finish()
            }
        }
    }
}
