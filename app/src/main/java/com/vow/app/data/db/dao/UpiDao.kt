package com.vow.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.vow.app.data.db.entity.MerchantCategoryRuleEntity
import com.vow.app.data.db.entity.MonthlyBudgetEntity
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.db.entity.UpiTransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UpiTransactionDao {

    /**
     * Returns the new row id, or -1 when a row with the same `dedupHash` already exists.
     * The duplicate is dropped silently by SQLite; it never throws.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tx: UpiTransactionEntity): Long

    @Query(
        "SELECT EXISTS(SELECT 1 FROM upi_transactions WHERE sourceApp = :source " +
            "AND amountInPaise = :amountInPaise AND direction = :direction " +
            "AND LOWER(merchantName) = LOWER(:merchantName) " +
            "AND timestamp BETWEEN :fromMillis AND :toMillis)",
    )
    suspend fun existsInWindow(
        source: UpiSource,
        amountInPaise: Long,
        merchantName: String,
        direction: TxDirection,
        fromMillis: Long,
        toMillis: Long,
    ): Boolean

    @Query(
        "SELECT * FROM upi_transactions WHERE timestamp >= :fromMillis AND timestamp < :toMillis " +
            "ORDER BY timestamp DESC",
    )
    fun observeBetween(fromMillis: Long, toMillis: Long): Flow<List<UpiTransactionEntity>>

    @Query("SELECT * FROM upi_transactions ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<UpiTransactionEntity>>

    @Query(
        "SELECT COALESCE(SUM(amountInPaise), 0) FROM upi_transactions " +
            "WHERE direction = :direction AND timestamp >= :fromMillis AND timestamp < :toMillis",
    )
    fun observeTotal(direction: TxDirection, fromMillis: Long, toMillis: Long): Flow<Long>

    @Query(
        "SELECT category, SUM(amountInPaise) AS totalInPaise FROM upi_transactions " +
            "WHERE direction = 'DEBIT' AND timestamp >= :fromMillis AND timestamp < :toMillis " +
            "GROUP BY category ORDER BY totalInPaise DESC",
    )
    fun observeDebitByCategory(fromMillis: Long, toMillis: Long): Flow<List<CategoryTotal>>

    @Query("UPDATE upi_transactions SET category = :category WHERE id = :id")
    suspend fun setCategory(id: Long, category: String)

    @Query("UPDATE upi_transactions SET category = :category WHERE LOWER(merchantName) = LOWER(:merchantName)")
    suspend fun setCategoryForMerchant(merchantName: String, category: String): Int

    @Query(
        "SELECT EXISTS(SELECT 1 FROM upi_transactions WHERE sourceApp = :source AND direction = 'DEBIT' " +
            "AND timestamp BETWEEN :fromMillis AND :toMillis)",
    )
    suspend fun hasDebitBetween(source: UpiSource, fromMillis: Long, toMillis: Long): Boolean

    @Query("DELETE FROM upi_transactions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM upi_transactions WHERE id = :id")
    suspend fun getById(id: Long): UpiTransactionEntity?

    @Query(
        "SELECT sourceApp, SUM(amountInPaise) AS totalInPaise, COUNT(*) AS count FROM upi_transactions " +
            "WHERE direction = 'DEBIT' AND timestamp >= :fromMillis AND timestamp < :toMillis " +
            "GROUP BY sourceApp ORDER BY totalInPaise DESC",
    )
    fun observeDebitBySource(fromMillis: Long, toMillis: Long): Flow<List<SourceTotal>>

    @Query(
        "SELECT merchantName, SUM(amountInPaise) AS totalInPaise, COUNT(*) AS count FROM upi_transactions " +
            "WHERE direction = 'DEBIT' AND timestamp >= :fromMillis AND timestamp < :toMillis " +
            "GROUP BY LOWER(merchantName) ORDER BY totalInPaise DESC LIMIT :limit",
    )
    fun observeTopMerchants(fromMillis: Long, toMillis: Long, limit: Int): Flow<List<MerchantTotal>>

    @Query("SELECT COUNT(*) FROM upi_transactions")
    suspend fun count(): Int
}

data class CategoryTotal(val category: String, val totalInPaise: Long)

data class SourceTotal(val sourceApp: UpiSource, val totalInPaise: Long, val count: Int)

data class MerchantTotal(val merchantName: String, val totalInPaise: Long, val count: Int)

@Dao
interface MonthlyBudgetDao {

    @Upsert
    suspend fun upsert(budget: MonthlyBudgetEntity)

    @Query("SELECT * FROM monthly_budgets WHERE yearMonth = :yearMonth")
    fun observe(yearMonth: String): Flow<MonthlyBudgetEntity?>
}

@Dao
interface MerchantCategoryRuleDao {

    @Upsert
    suspend fun upsert(rule: MerchantCategoryRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoring(rules: List<MerchantCategoryRuleEntity>)

    @Query("SELECT * FROM merchant_category_rules WHERE pattern = :pattern")
    suspend fun getByPattern(pattern: String): MerchantCategoryRuleEntity?

    @Query("DELETE FROM merchant_category_rules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM merchant_category_rules ORDER BY priority DESC, LENGTH(pattern) DESC")
    suspend fun getAllRanked(): List<MerchantCategoryRuleEntity>

    @Query("SELECT * FROM merchant_category_rules ORDER BY category ASC, pattern ASC")
    fun observeAll(): Flow<List<MerchantCategoryRuleEntity>>
}
