package com.vow.app.di

import android.content.Context
import com.vow.app.data.db.VowDatabase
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
import com.vow.app.data.security.KeystorePassphraseProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passphraseProvider: KeystorePassphraseProvider,
    ): VowDatabase =
        // Keystore unwrap and SQLCipher native load are deferred to the first DB open,
        // which Room performs off the main thread.
        VowDatabase.buildEncrypted(context, passphraseProvider::getOrCreatePassphrase)

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemDefaultZone()

    @Provides fun provideContractDao(db: VowDatabase): ContractDao = db.contractDao()
    @Provides fun provideDailyPlanDao(db: VowDatabase): DailyPlanDao = db.dailyPlanDao()
    @Provides fun provideTaskDao(db: VowDatabase): TaskDao = db.taskDao()
    @Provides fun provideTaskBlockDao(db: VowDatabase): TaskBlockDao = db.taskBlockDao()
    @Provides fun provideProofGateDao(db: VowDatabase): ProofGateDao = db.proofGateDao()
    @Provides fun provideEmergencyOverrideDao(db: VowDatabase): EmergencyOverrideDao = db.emergencyOverrideDao()
    @Provides fun provideFutureBriefingDao(db: VowDatabase): FutureBriefingDao = db.futureBriefingDao()
    @Provides fun provideUpiTransactionDao(db: VowDatabase): UpiTransactionDao = db.upiTransactionDao()
    @Provides fun provideMonthlyBudgetDao(db: VowDatabase): MonthlyBudgetDao = db.monthlyBudgetDao()
    @Provides fun provideMerchantCategoryRuleDao(db: VowDatabase): MerchantCategoryRuleDao = db.merchantCategoryRuleDao()
}
