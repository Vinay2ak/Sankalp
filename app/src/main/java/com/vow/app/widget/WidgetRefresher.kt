package com.vow.app.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.vow.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Re-renders VOW's Glance widgets. With no widgets placed, each call is a cheap no-op. */
@Singleton
class WidgetRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun refreshAll() {
        refreshTasks()
        refreshSpend()
    }

    fun refreshTasks() = launchSafely { StrictTasksGlanceWidget().updateAll(context) }

    fun refreshSpend() = launchSafely { UpiSpendGlanceWidget().updateAll(context) }

    private fun launchSafely(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Widget update skipped", e)
            }
        }
    }

    private companion object {
        const val TAG = "WidgetRefresher"
    }
}
