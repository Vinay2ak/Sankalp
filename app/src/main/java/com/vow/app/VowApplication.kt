package com.vow.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.vow.app.friends.FriendsRepository
import com.vow.app.lock.LockEngineStarter
import com.vow.app.widget.VowWidgetSync
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * VOW process root.
 *
 * Implements [Configuration.Provider] so WorkManager is built lazily with Hilt's
 * [HiltWorkerFactory] (the default auto-initializer is removed in the manifest), and starts
 * the lock heartbeat whenever an armed contract exists.
 */
@HiltAndroidApp
class VowApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var lockEngineStarter: LockEngineStarter

    @Inject
    lateinit var widgetSync: VowWidgetSync

    @Inject
    lateinit var friends: FriendsRepository

    override fun onCreate() {
        super.onCreate()
        lockEngineStarter.watch()
        widgetSync.start()
        // Opt-in: does nothing until the user joins the Friends Circle.
        friends.startSync()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.ERROR)
            .build()
}
