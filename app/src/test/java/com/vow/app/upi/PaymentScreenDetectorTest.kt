package com.vow.app.upi

import com.vow.app.data.db.entity.UpiSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentScreenDetectorTest {
    private val pin = "org.npci.upi.security.pinactivitycomponent.GetCredential"
    private val result = "net.one97.paytm.moneytransfer.postpayment.view.MTPostTxnV2"
    private val paytm = "net.one97.paytm"

    /** The sequence seen on a real phone: PIN opens, PIN closes, result screen one second later. */
    private val realPayment = listOf(
        ScreenEvent(paytm, pin, closed = false, time = 100_000),
        ScreenEvent(paytm, pin, closed = true, time = 102_000),
        ScreenEvent(paytm, result, closed = false, time = 103_000),
        ScreenEvent(paytm, result, closed = true, time = 113_000),
    )

    @Test
    fun onePaymentIsReportedOnce_evenWhenBatchesOverlap() {
        val d = PaymentScreenDetector()
        assertEquals(listOf(DetectedPayment(paytm, 102_000)), d.detect(realPayment))
        assertTrue(d.detect(realPayment).isEmpty())
    }

    @Test
    fun nextPaymentIsReportedAgain() {
        val d = PaymentScreenDetector()
        d.detect(realPayment)
        assertEquals(1, d.detect(realPayment.map { it.copy(time = it.time + 60_000) }).size)
    }

    @Test
    fun paytmPaymentWithoutPinIsReported() {
        assertEquals(1, PaymentScreenDetector().detect(realPayment.drop(2)).size)
    }

    @Test
    fun anyOtherUpiAppWorks_andOrdinaryScreensDoNot() {
        val d = PaymentScreenDetector()
        assertEquals(UpiSource.OTHER, d.detect(listOf(ScreenEvent("com.naviapp", pin, true, 1_000))).single().source)
        assertEquals(UpiSource.PHONEPE, d.detect(listOf(ScreenEvent("com.phonepe.app", pin, true, 1_000))).single().source)
        assertTrue(d.detect(listOf(ScreenEvent(paytm, "net.one97.paytm.landingpage.activity.AJRMainActivity", true, 1_000))).isEmpty())
    }

    @Test
    fun quickEntryReadsAmountAndName() {
        assertEquals(QuickEntry.Entry(12_000, "Sharma Store"), QuickEntry.parse("120 Sharma Store"))
        assertEquals(QuickEntry.Entry(12_000, "Sharma Store"), QuickEntry.parse(" Sharma Store 120 "))
        assertEquals(QuickEntry.Entry(9_950, "Raju"), QuickEntry.parse("Rs 99.50 to Raju"))
        assertEquals(QuickEntry.Entry(125_000, "Rent"), QuickEntry.parse("₹1,250 Rent"))
    }

    @Test
    fun quickEntryRejectsMissingParts() {
        listOf("", "120", "Sharma Store", "0 Raju", "120 450").forEach { assertNull(it, QuickEntry.parse(it)) }
    }
}
