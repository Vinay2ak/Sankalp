package com.vow.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.vow.app.data.db.dao.ContractDao
import com.vow.app.data.db.dao.DailyPlanDao
import com.vow.app.data.db.dao.EmergencyOverrideDao
import com.vow.app.data.db.dao.FutureBriefingDao
import com.vow.app.data.db.dao.MerchantCategoryRuleDao
import com.vow.app.data.db.dao.MonthlyBudgetDao
import com.vow.app.data.db.dao.ProofGateDao
import com.vow.app.data.db.dao.TaskBlockDao
import com.vow.app.data.db.dao.TaskDao
import com.vow.app.data.db.dao.UpiTransactionDao
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.EmergencyOverrideEntity
import com.vow.app.data.db.entity.FutureBriefingEntity
import com.vow.app.data.db.entity.MerchantCategoryRuleEntity
import com.vow.app.data.db.entity.MonthlyBudgetEntity
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.db.entity.TaskEntity
import com.vow.app.data.db.entity.ThirtyDayContractEntity
import com.vow.app.data.db.entity.UpiTransactionEntity

@Database(
    entities = [
        ThirtyDayContractEntity::class,
        DailyPlanEntity::class,
        TaskEntity::class,
        TaskBlockEntity::class,
        ProofGateEntity::class,
        EmergencyOverrideEntity::class,
        FutureBriefingEntity::class,
        UpiTransactionEntity::class,
        MonthlyBudgetEntity::class,
        MerchantCategoryRuleEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class VowDatabase : RoomDatabase() {

    abstract fun contractDao(): ContractDao
    abstract fun dailyPlanDao(): DailyPlanDao
    abstract fun taskDao(): TaskDao
    abstract fun taskBlockDao(): TaskBlockDao
    abstract fun proofGateDao(): ProofGateDao
    abstract fun emergencyOverrideDao(): EmergencyOverrideDao
    abstract fun futureBriefingDao(): FutureBriefingDao
    abstract fun upiTransactionDao(): UpiTransactionDao
    abstract fun monthlyBudgetDao(): MonthlyBudgetDao
    abstract fun merchantCategoryRuleDao(): MerchantCategoryRuleDao

    companion object {
        const val FILE_NAME = "vow_vault.db"

        /**
         * Builds the SQLCipher-encrypted database. [passphrase] is invoked once, lazily, on
         * Room's executor the first time the database is opened, never on the caller's thread.
         * The returned array is zeroed after use.
         */
        fun buildEncrypted(context: Context, passphrase: () -> ByteArray): VowDatabase =
            Room.databaseBuilder(context.applicationContext, VowDatabase::class.java, FILE_NAME)
                .openHelperFactory(DeferredCipherOpenHelperFactory(passphrase))
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
