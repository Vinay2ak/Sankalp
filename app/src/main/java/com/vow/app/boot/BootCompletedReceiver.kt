package com.vow.app.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.vow.app.data.repository.LockRepository
import com.vow.app.di.ApplicationScope
import com.vow.app.lock.LockEngineService
import com.vow.app.lock.LockHealthLog
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Re-arms after a reboot or an app update: rolls the contract forward to today, then starts
 * the lock heartbeat.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BootEntryPoint {
        fun lockRepository(): LockRepository

        fun lockHealthLog(): LockHealthLog

        @ApplicationScope
        fun applicationScope(): CoroutineScope
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appContext = context.applicationContext
        val deps = EntryPointAccessors.fromApplication(appContext, BootEntryPoint::class.java)
        val lock = deps.lockRepository()
        val pending = goAsync()

        deps.applicationScope().launch {
            try {
                withTimeoutOrNull(RECEIVER_BUDGET_MS) {
                    lock.syncRollover()
                    val testing = deps.lockHealthLog().testStartedAt.value != null
                    if (testing || lock.observeActiveContract().first()?.isFrozen == true) {
                        LockEngineService.start(appContext)
                    }
                } ?: Log.w(TAG, "Re-arm exceeded ${RECEIVER_BUDGET_MS}ms budget")
            } catch (e: Exception) {
                Log.e(TAG, "Re-arm after ${intent.action} failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "VowBoot"
        const val RECEIVER_BUDGET_MS = 8_000L
    }
}
