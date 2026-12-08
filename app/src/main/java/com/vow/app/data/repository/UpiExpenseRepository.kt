package com.vow.app.data.repository

import androidx.room.withTransaction
import com.vow.app.data.db.VowDatabase
import com.vow.app.data.db.dao.CategoryTotal
import com.vow.app.data.db.dao.MerchantTotal
import com.vow.app.data.db.dao.SourceTotal
import com.vow.app.data.db.entity.MerchantCategoryRuleEntity
import com.vow.app.data.db.entity.MonthlyBudgetEntity
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.db.entity.UpiTransactionEntity
import com.vow.app.upi.ParsedUpiTransaction
import com.vow.app.upi.UpiCategorizer
import com.vow.app.upi.UpiNotificationParser
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted on-device ledger for PhonePe, Paytm and GPay captures.
 *
 * Deduplication has two layers:
 * 1. A ±90-second window query catches the same payment notified twice (for example a
 *    heads-up notification plus a summary update), even across a hash-bucket boundary.
 * 2. The unique `dedupHash` index with `OnConflictStrategy.IGNORE` is the race-proof
 *    backstop when two inserts arrive at the same moment.
 *
 * The merchant_category_rules table holds only the user's own overrides; the built-in
 * merchant map lives in [UpiCategorizer].
 */
@Singleton
class UpiExpenseRepository @Inject constructor(
    private val db: VowDatabase,
    private val clock: Clock,
) {
    private val txDao = db.upiTransactionDao()
    private val budgetDao = db.monthlyBudgetDao()
    private val ruleDao = db.merchantCategoryRuleDao()

    sealed interface RecordResult {
        data class Inserted(val id: Long, val category: String) : RecordResult
        data object Duplicate : RecordResult
    }

    /** Stores a parsed notification capture. */
    suspend fun record(parsed: ParsedUpiTransaction): RecordResult = db.withTransaction {
        val nearDuplicate = txDao.existsInWindow(
            source = parsed.source,
            amountInPaise = parsed.amountInPaise,
            merchantName = parsed.merchantName,
            direction = parsed.direction,
            fromMillis = parsed.timestamp - DEDUP_WINDOW_MILLIS,
            toMillis = parsed.timestamp + DEDUP_WINDOW_MILLIS,
        )
        if (nearDuplicate) return@withTransaction RecordResult.Duplicate

        val category = categorize(parsed.merchantName, parsed.direction)
        val id = txDao.insert(
            UpiTransactionEntity(
                sourceApp = parsed.source,
                amountInPaise = parsed.amountInPaise,
                merchantName = parsed.merchantName,
                direction = parsed.direction,
                category = category,
                timestamp = parsed.timestamp,
                dedupHash = parsed.dedupHash,
            ),
        )
        if (id == -1L) RecordResult.Duplicate else RecordResult.Inserted(id, category)
    }

    /** Convenience entry for already-structured data (tests, manual entry). */
    suspend fun record(
        source: UpiSource,
        amountInPaise: Long,
        merchantName: String,
        direction: TxDirection,
        timestamp: Long,
    ): RecordResult {
        require(amountInPaise > 0) { "amountInPaise must be positive" }
        val merchant = UpiNotificationParser.cleanMerchant(merchantName) ?: UpiNotificationParser.UNKNOWN_MERCHANT
        return record(
            ParsedUpiTransaction(
                source = source,
                amountInPaise = amountInPaise,
                merchantName = merchant,
                direction = direction,
                timestamp = timestamp,
                dedupHash = dedupHash(source, amountInPaise, merchant, timestamp),
            ),
        )
    }

    /** A payment the user typed in: payment apps don't always post a notification to capture. */
    suspend fun addManual(
        source: UpiSource,
        amountInPaise: Long,
        paidTo: String,
        paidAt: Long = clock.millis(),
    ): RecordResult = record(source, amountInPaise, paidTo, TxDirection.DEBIT, paidAt)

    /** True when a debit from [source] is already stored for the payment made at [paidAt]. */
    suspend fun hasDebitNear(source: UpiSource, paidAt: Long): Boolean =
        txDao.hasDebitBetween(source, paidAt - 15_000L, paidAt + 60_000L)

    suspend fun delete(transactionId: Long) = txDao.delete(transactionId)

    suspend fun categorize(merchantName: String, direction: TxDirection): String =
        UpiCategorizer.categorize(merchantName, direction, ruleDao.getAllRanked())

    // ── Dashboard reads ─────────────────────────────────────────────────

    fun observeRecent(limit: Int = 50): Flow<List<UpiTransactionEntity>> = txDao.observeRecent(limit)

    fun observeMonth(month: YearMonth): Flow<List<UpiTransactionEntity>> {
        val (from, to) = monthBounds(month)
        return txDao.observeBetween(from, to)
    }

    fun observeMonthDebitTotal(month: YearMonth): Flow<Long> {
        val (from, to) = monthBounds(month)
        return txDao.observeTotal(TxDirection.DEBIT, from, to)
    }

    fun observeDayDebitTotal(dayStartMillis: Long, dayEndMillis: Long): Flow<Long> =
        txDao.observeTotal(TxDirection.DEBIT, dayStartMillis, dayEndMillis)

    fun observeMonthByCategory(month: YearMonth): Flow<List<CategoryTotal>> {
        val (from, to) = monthBounds(month)
        return txDao.observeDebitByCategory(from, to)
    }

    fun observeMonthBySource(month: YearMonth): Flow<List<SourceTotal>> {
        val (from, to) = monthBounds(month)
        return txDao.observeDebitBySource(from, to)
    }

    fun observeTopMerchants(month: YearMonth, limit: Int = 5): Flow<List<MerchantTotal>> {
        val (from, to) = monthBounds(month)
        return txDao.observeTopMerchants(from, to, limit)
    }

    fun observeBudget(month: YearMonth): Flow<MonthlyBudgetEntity?> = budgetDao.observe(month.toString())

    suspend fun setBudget(month: YearMonth, limitInPaise: Long) {
        require(limitInPaise >= 0) { "limitInPaise must not be negative" }
        budgetDao.upsert(MonthlyBudgetEntity(month.toString(), limitInPaise, clock.millis()))
    }

    // ── Category editing ────────────────────────────────────────────────

    /**
     * Sets [category] on one transaction. With [applyToMerchant], it also stores a user rule
     * for that merchant (future captures) and re-tags every past transaction from it.
     */
    suspend fun recategorize(transactionId: Long, category: String, applyToMerchant: Boolean) {
        require(category.isNotBlank()) { "category must not be blank" }
        val clean = category.trim()
        db.withTransaction {
            val tx = txDao.getById(transactionId) ?: throw VowRuleViolation.NotFound("Transaction $transactionId")
            if (applyToMerchant && tx.merchantName != UpiNotificationParser.UNKNOWN_MERCHANT) {
                upsertRuleInternal(UpiNotificationParser.normalizeMerchant(tx.merchantName), clean, USER_RULE_PRIORITY)
                txDao.setCategoryForMerchant(tx.merchantName, clean)
            } else {
                txDao.setCategory(transactionId, clean)
            }
        }
    }

    fun observeRules(): Flow<List<MerchantCategoryRuleEntity>> = ruleDao.observeAll()

    suspend fun upsertRule(pattern: String, category: String, priority: Int = USER_RULE_PRIORITY) {
        require(pattern.isNotBlank() && category.isNotBlank()) { "pattern and category must not be blank" }
        db.withTransaction { upsertRuleInternal(pattern.trim().lowercase(), category.trim(), priority) }
    }

    suspend fun deleteRule(ruleId: Long) = ruleDao.delete(ruleId)

    private suspend fun upsertRuleInternal(pattern: String, category: String, priority: Int) {
        val existingId = ruleDao.getByPattern(pattern)?.id ?: 0L
        ruleDao.upsert(MerchantCategoryRuleEntity(id = existingId, pattern = pattern, category = category, priority = priority))
    }

    private fun monthBounds(month: YearMonth): Pair<Long, Long> {
        val zone = clock.zone
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }

    companion object {
        const val DEDUP_WINDOW_MILLIS = UpiNotificationParser.DEDUP_BUCKET_MILLIS
        const val USER_RULE_PRIORITY = 100

        fun normalizeMerchant(raw: String): String = UpiNotificationParser.normalizeMerchant(raw)

        /** Same SHA-256 the parser uses: (package, paise, normalized merchant, ts / 90 000). */
        fun dedupHash(source: UpiSource, amountInPaise: Long, merchantName: String, timestamp: Long): String =
            UpiNotificationParser.dedupHash(source.packageName, amountInPaise, merchantName, timestamp)
    }
}
