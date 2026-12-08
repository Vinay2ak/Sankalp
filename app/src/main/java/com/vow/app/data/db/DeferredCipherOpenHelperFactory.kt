package com.vow.app.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * SQLCipher open-helper factory that defers the expensive, blocking work until the database
 * is actually opened, which Room does on its own background executor:
 * - System.loadLibrary("sqlcipher")
 * - the Android Keystore unwrap of the passphrase (plus its SharedPreferences read)
 *
 * Room calls [create] while the database object is being built, which happens on the main
 * thread during Hilt injection at app start. Doing the real work there would stall cold start.
 */
class DeferredCipherOpenHelperFactory(
    private val passphrase: () -> ByteArray,
) : SupportSQLiteOpenHelper.Factory {

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        DeferredHelper(configuration)

    private inner class DeferredHelper(
        private val configuration: SupportSQLiteOpenHelper.Configuration,
    ) : SupportSQLiteOpenHelper {

        @Volatile private var pendingWal: Boolean? = null

        private val delegateLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            System.loadLibrary("sqlcipher")
            val key = passphrase()
            try {
                SupportOpenHelperFactory(key.copyOf()).create(configuration).also { helper ->
                    pendingWal?.let(helper::setWriteAheadLoggingEnabled)
                }
            } finally {
                key.fill(0)
            }
        }
        private val delegate: SupportSQLiteOpenHelper by delegateLazy

        override val databaseName: String? get() = configuration.name

        override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
            if (delegateLazy.isInitialized()) delegate.setWriteAheadLoggingEnabled(enabled) else pendingWal = enabled
        }

        override val writableDatabase: SupportSQLiteDatabase get() = delegate.writableDatabase

        override val readableDatabase: SupportSQLiteDatabase get() = delegate.readableDatabase

        override fun close() {
            if (delegateLazy.isInitialized()) delegate.close()
        }
    }
}
