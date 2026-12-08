package com.vow.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vow.app.data.db.dao.UpiTransactionDao
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.db.entity.UpiTransactionEntity
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.data.repository.UpiExpenseRepository.RecordResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * In-memory Room tests for UPI deduplication. These use plain SQLite because SQLCipher's
 * native library is unavailable on the JVM; the schema and conflict behaviour are identical.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class UpiTransactionDaoTest {

    private lateinit var db: VowDatabase
    private lateinit var dao: UpiTransactionDao

    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneId.of("Asia/Kolkata"))
    private val baseTs = clock.millis()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, VowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.upiTransactionDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun tx(
        merchant: String = "Chai Point",
        amount: Long = 4_500L,
        ts: Long = baseTs,
        hash: String = UpiExpenseRepository.dedupHash(UpiSource.GPAY, amount, merchant, ts),
    ) = UpiTransactionEntity(
        sourceApp = UpiSource.GPAY,
        amountInPaise = amount,
        merchantName = merchant,
        direction = TxDirection.DEBIT,
        category = "Food",
        timestamp = ts,
        dedupHash = hash,
    )

    @Test
    fun duplicateDedupHash_isIgnoredWithoutThrowing() = runTest {
        val first = tx()
        val firstId = dao.insert(first)
        val secondId = dao.insert(first.copy(category = "Changed", merchantName = "Chai Point Duplicate"))

        assertTrue("first insert must succeed", firstId > 0)
        assertEquals("IGNORE must return -1 for the duplicate", -1L, secondId)
        assertEquals(1, dao.count())

        val stored = dao.observeRecent(10).first().single()
        assertEquals("original row must be untouched", "Chai Point", stored.merchantName)
        assertEquals("Food", stored.category)
    }

    @Test
    fun distinctDedupHashes_areBothInserted() = runTest {
        dao.insert(tx(merchant = "Chai Point"))
        dao.insert(tx(merchant = "Metro Card Recharge", amount = 20_000L))

        assertEquals(2, dao.count())
        assertEquals(24_500L, dao.observeTotal(TxDirection.DEBIT, baseTs - 1, baseTs + 1).first())
    }

    @Test
    fun dedupHash_isStableSha256AndIgnoresMerchantCaseAndSpacing() {
        val a = UpiExpenseRepository.dedupHash(UpiSource.PHONEPE, 100L, "  Chai   Point ", baseTs)
        val b = UpiExpenseRepository.dedupHash(UpiSource.PHONEPE, 100L, "chai point", baseTs)
        val otherSource = UpiExpenseRepository.dedupHash(UpiSource.PAYTM, 100L, "chai point", baseTs)

        assertEquals(64, a.length)
        assertTrue(a.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(a, b)
        assertNotEquals(a, otherSource)
    }

    @Test
    fun repository_dropsRepeatWithin90s_evenAcrossHashBucket_andKeepsLaterRepeat() = runTest {
        val repo = UpiExpenseRepository(db, clock)
        // Last second of a 90s bucket, so +30s lands in the next bucket and gets a different hash.
        val bucketEdge = (baseTs / UpiExpenseRepository.DEDUP_WINDOW_MILLIS + 1) *
            UpiExpenseRepository.DEDUP_WINDOW_MILLIS - 1_000L

        val first = repo.record(UpiSource.PHONEPE, 15_000L, "Swiggy", TxDirection.DEBIT, bucketEdge)
        val echo = repo.record(UpiSource.PHONEPE, 15_000L, "SWIGGY", TxDirection.DEBIT, bucketEdge + 30_000L)
        val laterOrder = repo.record(UpiSource.PHONEPE, 15_000L, "Swiggy", TxDirection.DEBIT, bucketEdge + 120_000L)

        assertTrue(first is RecordResult.Inserted)
        assertEquals(RecordResult.Duplicate, echo)
        assertTrue(laterOrder is RecordResult.Inserted)
        assertEquals(2, dao.count())
    }

    @Test
    fun manualPayment_isSavedAsTodaysDebit_andCanBeDeleted() = runTest {
        val repo = UpiExpenseRepository(db, clock)

        val added = repo.addManual(UpiSource.OTHER, 12_050L, "Sharma Store")
        assertTrue(added is RecordResult.Inserted)
        assertEquals("double tap must not save twice", RecordResult.Duplicate, repo.addManual(UpiSource.OTHER, 12_050L, "Sharma Store"))

        val stored = dao.observeRecent(10).first().single()
        assertEquals("Sharma Store", stored.merchantName)
        assertEquals(12_050L, stored.amountInPaise)
        assertEquals(baseTs, stored.timestamp)
        assertEquals(12_050L, repo.observeDayDebitTotal(baseTs, baseTs + 1).first())

        repo.delete(stored.id)
        assertEquals(0, dao.count())
    }
}
