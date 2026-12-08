package com.vow.app.upi

import android.content.Context
import com.vow.app.data.db.entity.UpiSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

fun UpiSource.displayName(): String = when (this) {
    UpiSource.PHONEPE -> "PhonePe"
    UpiSource.PAYTM -> "Paytm"
    UpiSource.GPAY -> "Google Pay"
    UpiSource.OTHER -> "Other UPI apps"
}

/** The payment apps the user picked. VOW asks about payments only from these. All by default. */
@Singleton
class PaymentApps @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("payment_apps", Context.MODE_PRIVATE)
    private val _selected = MutableStateFlow(load())
    val selected: StateFlow<Set<UpiSource>> = _selected

    fun set(apps: Set<UpiSource>) {
        if (apps.isEmpty()) return
        prefs.edit().putStringSet(KEY, apps.map { it.name }.toSet()).apply()
        _selected.value = apps
    }

    private fun load(): Set<UpiSource> {
        val names = prefs.getStringSet(KEY, null) ?: return UpiSource.entries.toSet()
        return UpiSource.entries.filter { it.name in names }.toSet().ifEmpty { UpiSource.entries.toSet() }
    }

    private companion object {
        const val KEY = "selected"
    }
}
