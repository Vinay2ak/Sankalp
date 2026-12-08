package com.vow.app.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One captured UPI transaction. Money is stored as integer paise, never floating point.
 * [dedupHash] is unique: an insert with an existing hash is ignored at the SQLite level.
 */
@Entity(
    tableName = "upi_transactions",
    indices = [
        Index(value = ["dedupHash"], unique = true),
        Index(value = ["timestamp"]),
    ],
)
data class UpiTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceApp: UpiSource,
    val amountInPaise: Long,
    val merchantName: String,
    val direction: TxDirection,
    val category: String,
    val timestamp: Long,
    val dedupHash: String,
) {
    init {
        require(amountInPaise > 0) { "amountInPaise must be positive, was $amountInPaise" }
    }
}

/** Spending limit for one calendar month, keyed "yyyy-MM". */
@Entity(tableName = "monthly_budgets")
data class MonthlyBudgetEntity(
    @PrimaryKey val yearMonth: String,
    val limitInPaise: Long,
    val updatedAt: Long,
)

/**
 * Case-insensitive substring rule: if a merchant name contains [pattern], it gets [category].
 * Higher [priority] wins when several rules match.
 */
@Entity(
    tableName = "merchant_category_rules",
    indices = [Index(value = ["pattern"], unique = true)],
)
data class MerchantCategoryRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val category: String,
    val priority: Int = 0,
)
