package com.vow.app.lock

import android.content.Context
import com.vow.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Starts [LockEngineService] whenever a frozen (armed) contract exists. */
@Singleton
class LockEngineStarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cache: LockStateCache,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun watch() {
        scope.launch(Dispatchers.Main) {
            cache.snapshot
                .filter { it.loaded }
                .map { it.contractFrozen }
                .distinctUntilChanged()
                .collect { frozen -> if (frozen) LockEngineService.start(context) }
        }
    }
}
