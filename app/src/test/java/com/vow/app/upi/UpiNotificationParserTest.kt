package com.vow.app.upi

import com.vow.app.data.db.entity.MerchantCategoryRuleEntity
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiNotificationParserTest {

    private val phonePe = "com.phonepe.app"
    private val paytm = "net.one97.paytm"
    private val gpay = "com.google.android.apps.nbu.paisa.user"

    /** Start of a 90 s bucket, so +30 s stays in it and +120 s leaves it. */
    private val t0 = 20_000L * UpiNotificationParser.DEDUP_BUCKET_MILLIS

    private fun parse(pkg: String, title: String?, text: String?, at: Long = t0, big: String? = null) =
        UpiNotificationParser.parse(UpiNotification(pkg, title, text, big, at))

    private fun category(p: ParsedUpiTransaction, rules: List<MerchantCategoryRuleEntity> = emptyList()) =
        UpiCategorizer.categorize(p.merchantName, p.direction, rules)

    // ── PhonePe ─────────────────────────────────────────────────────────

    @Test
    fun phonePe_debitToPerson() {
        val p = parse(phonePe, "₹1,250 paid to Ramesh Kumar", "Payment successful. UPI Ref: 412345678901")!!
        assertEquals(UpiSource.PHONEPE, p.source)
        assertEquals(125_000L, p.amountInPaise)
        assertEquals("Ramesh Kumar", p.merchantName)
        assertEquals(TxDirection.DEBIT, p.direction)
        assertEquals(UpiCategorizer.PEER, category(p))
    }

    @Test
    fun phonePe_creditFromPerson() {
        val p = parse(phonePe, "Received ₹500 from Priya Sharma", "Credited to your HDFC Bank account")!!
        assertEquals(50_000L, p.amountInPaise)
        assertEquals("Priya Sharma", p.merchantName)
        assertEquals(TxDirection.CREDIT, p.direction)
    }

    @Test
    fun phonePe_commaDecimalAmountAndCorporateSuffixStripped() {
        val p = parse(phonePe, "Paid ₹12,450.50 to Zomato Pvt. Ltd.", "Payment successful")!!
        assertEquals(1_245_050L, p.amountInPaise)
        assertEquals("Zomato", p.merchantName)
        assertEquals(UpiCategorizer.FOOD, category(p))
    }

    @Test
    fun phonePe_vpaPayeeBecomesReadableName() {
        val p = parse(phonePe, "Sent ₹75 to chaiwala.raju@okaxis", null)!!
        assertEquals(7_500L, p.amountInPaise)
        assertEquals("Chaiwala Raju", p.merchantName)
        assertEquals(UpiCategorizer.PEER, category(p))
    }

    // ── Paytm ───────────────────────────────────────────────────────────

    @Test
    fun paytm_debitWithRsDotPrefix() {
        val p = parse(paytm, "Paid Rs.349 to Blinkit", "UPI Ref No. 432112345678")!!
        assertEquals(UpiSource.PAYTM, p.source)
        assertEquals(34_900L, p.amountInPaise)
        assertEquals("Blinkit", p.merchantName)
        assertEquals(UpiCategorizer.GROCERIES, category(p))
    }

    @Test
    fun paytm_creditWithRsSpaceAndComma() {
        val p = parse(paytm, "Rs 2,000 received from Ankit Verma", "Money added to your bank account")!!
        assertEquals(200_000L, p.amountInPaise)
        assertEquals("Ankit Verma", p.merchantName)
        assertEquals(TxDirection.CREDIT, p.direction)
    }

    @Test
    fun paytm_debitedForPaymentToBiller() {
        val p = parse(paytm, "Payment Successful", "Rs. 99.00 debited from your account for payment to Jio Prepaid")!!
        assertEquals(9_900L, p.amountInPaise)
        assertEquals("Jio Prepaid", p.merchantName)
        assertEquals(TxDirection.DEBIT, p.direction)
        assertEquals(UpiCategorizer.BILLS, category(p))
    }

    @Test
    fun paytm_rsDotWithCommaAndPaise() {
        val p = parse(paytm, "Paid Rs.12,450.50 to Amazon", null)!!
        assertEquals(1_245_050L, p.amountInPaise)
        assertEquals(UpiCategorizer.SHOPPING, category(p))
    }

    // ── Google Pay ──────────────────────────────────────────────────────

    @Test
    fun gpay_payeeOnlyInTitle() {
        val p = parse(gpay, "Swiggy", "You paid ₹245.00")!!
        assertEquals(UpiSource.GPAY, p.source)
        assertEquals(24_500L, p.amountInPaise)
        assertEquals("Swiggy", p.merchantName)
        assertEquals(TxDirection.DEBIT, p.direction)
        assertEquals(UpiCategorizer.FOOD, category(p))
    }

    @Test
    fun gpay_creditSenderPhrasing() {
        val p = parse(gpay, "Rahul Mehta sent you ₹1,500", "Tap to view details")!!
        assertEquals(150_000L, p.amountInPaise)
        assertEquals("Rahul Mehta", p.merchantName)
        assertEquals(TxDirection.CREDIT, p.direction)
    }

    @Test
    fun gpay_transportMerchant() {
        val p = parse(gpay, "₹120 paid to Uber India", null)!!
        assertEquals("Uber India", p.merchantName)
        assertEquals(UpiCategorizer.TRANSPORT, category(p))
    }

    @Test
    fun gpay_inrPrefixAndBigTextPreferred() {
        val p = parse(gpay, "Payment sent", "short", big = "INR 499.00 paid to Netflix")!!
        assertEquals(49_900L, p.amountInPaise)
        assertEquals("Netflix", p.merchantName)
        assertEquals(UpiCategorizer.SUBSCRIPTIONS, category(p))
    }

    @Test
    fun merchantAcknowledgingOurPayment_isDebitNotCredit() {
        val p = parse(gpay, "₹230 paid to Rapido", "Rapido received your payment")!!
        assertEquals(TxDirection.DEBIT, p.direction)
    }

    // ── Amount parsing ──────────────────────────────────────────────────

    @Test
    fun indianLakhGroupingAndSingleDecimal() {
        assertEquals(12_345_670L, UpiNotificationParser.parseAmountToPaise("1,23,456.7"))
        assertEquals(1_245_050L, UpiNotificationParser.parseAmountToPaise("12,450.50"))
        assertEquals(34_900L, UpiNotificationParser.parseAmountToPaise("349"))
        assertEquals(50_000L, UpiNotificationParser.parseAmountToPaise("500,"))
    }

    @Test
    fun zeroOrMissingAmount_isRejected() {
        assertNull(parse(phonePe, "Paid ₹0 to Test Merchant", null))
        assertNull(parse(phonePe, "Payment successful", "Your payment went through"))
    }

    // ── Anti-spam ───────────────────────────────────────────────────────

    @Test
    fun cashbackAndScratchCard_rejected() {
        assertNull(parse(phonePe, "You've won ₹50 cashback!", "Scratch card waiting for you"))
    }

    @Test
    fun loanOffer_rejected() {
        assertNull(parse(paytm, "Get a personal loan up to ₹5,00,000", "Pre-approved. Apply in 2 minutes"))
    }

    @Test
    fun creditScore_rejected() {
        assertNull(parse(gpay, "Your credit score is ready", "Check it free"))
    }

    @Test
    fun billReminder_rejected() {
        assertNull(parse(phonePe, "Reminder: pay ₹499 for your Airtel bill", "Due tomorrow"))
    }

    @Test
    fun percentOffPromotion_rejected() {
        assertNull(parse(paytm, "Flat 50% off on recharges", "Pay ₹199 and save"))
    }

    @Test
    fun failedPayment_rejected() {
        assertNull(parse(gpay, "Payment of ₹300 to Rapido failed", "Money will be refunded"))
    }

    @Test
    fun collectRequest_rejected() {
        assertNull(parse(gpay, "Ramesh requested ₹200", "Tap to pay"))
    }

    // ── Whitelist ───────────────────────────────────────────────────────

    @Test
    fun nonWhitelistedApps_returnNullEvenForPerfectText() {
        listOf("com.whatsapp", "com.sbi.upi", "in.amazon.mShop.android.shopping", "com.android.messaging").forEach { pkg ->
            assertNull(pkg, parse(pkg, "₹500 paid to Swiggy", "Payment successful"))
        }
    }

    @Test
    fun whitelistIsExactlyThreeApps() {
        assertEquals(setOf(phonePe, paytm, gpay), UpiNotificationParser.WHITELIST.keys)
    }

    // ── Deduplication hash ──────────────────────────────────────────────

    @Test
    fun repeatWithin90Seconds_producesSameHash() {
        val first = parse(phonePe, "₹1,250 paid to Ramesh Kumar", null, at = t0)!!
        val echo = parse(phonePe, "₹1,250 paid to RAMESH KUMAR", null, at = t0 + 30_000)!!
        assertEquals(first.dedupHash, echo.dedupHash)
    }

    @Test
    fun repeatAfter90Seconds_producesNewHash() {
        val first = parse(phonePe, "₹1,250 paid to Ramesh Kumar", null, at = t0)!!
        val later = parse(phonePe, "₹1,250 paid to Ramesh Kumar", null, at = t0 + 120_000)!!
        assertNotEquals(first.dedupHash, later.dedupHash)
    }

    @Test
    fun hashIsSha256HexAndBindsPackageAndAmount() {
        val a = UpiNotificationParser.dedupHash(phonePe, 100L, "Chai Point", t0)
        assertEquals(64, a.length)
        assertTrue(a.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(a, UpiNotificationParser.dedupHash(phonePe, 100L, "  chai   POINT ", t0 + 1_000))
        assertNotEquals(a, UpiNotificationParser.dedupHash(paytm, 100L, "Chai Point", t0))
        assertNotEquals(a, UpiNotificationParser.dedupHash(phonePe, 101L, "Chai Point", t0))
    }

    // ── Categorizer ─────────────────────────────────────────────────────

    @Test
    fun userRuleOverridesBuiltInMap() {
        val p = parse(phonePe, "Paid ₹300 to Swiggy", null)!!
        val rules = listOf(MerchantCategoryRuleEntity(pattern = "swiggy", category = "Office Lunch", priority = 100))
        assertEquals("Office Lunch", category(p, rules))
    }

    @Test
    fun higherPriorityRuleWins() {
        val rules = listOf(
            MerchantCategoryRuleEntity(pattern = "zepto", category = "Groceries+", priority = 1),
            MerchantCategoryRuleEntity(pattern = "zepto cafe", category = "Snacks", priority = 50),
        )
        assertEquals("Snacks", UpiCategorizer.categorize("Zepto Cafe", TxDirection.DEBIT, rules))
    }

    @Test
    fun businessFallbackIsOtherAndWordBoundariesHold() {
        val shop = parse(phonePe, "Paid ₹300 to Sharma Medical Store", null)!!
        assertEquals(UpiCategorizer.OTHER, category(shop))
        // "ola" must not match inside "Coca Cola".
        assertEquals(UpiCategorizer.OTHER, UpiCategorizer.categorize("Coca Cola Store", TxDirection.DEBIT, emptyList()))
        assertEquals(UpiCategorizer.TRANSPORT, UpiCategorizer.categorize("Ola", TxDirection.DEBIT, emptyList()))
    }

    @Test
    fun unknownMerchant_isNeverAPeerTransfer() {
        assertNotNull(UpiNotificationParser.cleanMerchant("SWIGGY LIMITED"))
        assertEquals("Swiggy", UpiNotificationParser.cleanMerchant("SWIGGY LIMITED"))
        assertEquals(UpiCategorizer.OTHER, UpiCategorizer.categorize(UpiNotificationParser.UNKNOWN_MERCHANT, TxDirection.DEBIT, emptyList()))
    }
}
