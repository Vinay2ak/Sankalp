package com.vow.app.upi

import com.vow.app.data.db.entity.UpiSource

/** One app-screen change, reduced to what detection needs. */
data class ScreenEvent(val packageName: String, val className: String, val closed: Boolean, val time: Long)

data class DetectedPayment(val packageName: String, val time: Long) {
    val source: UpiSource get() = UpiSource.fromPackage(packageName) ?: UpiSource.OTHER
}

/**
 * Spots a probable UPI payment from screen names alone. Every UPI app shows NPCI's own PIN
 * screen, so that screen closing is the signal. Paytm's result screen also covers payments
 * that need no PIN. A balance check or a cancelled PIN looks the same, so callers must ask
 * the user and never record by themselves.
 */
class PaymentScreenDetector {
    private val lastByApp = HashMap<String, Long>()

    /** Safe to call with overlapping batches: an event already reported is not reported again. */
    fun detect(events: List<ScreenEvent>): List<DetectedPayment> = events.sortedBy { it.time }.mapNotNull { e ->
        val pinClosed = e.closed && e.className.startsWith(NPCI_PIN_PREFIX)
        val resultShown = !e.closed && e.packageName == UpiSource.PAYTM.packageName && PAYTM_RESULT in e.className
        if (!pinClosed && !resultShown) return@mapNotNull null
        val last = lastByApp[e.packageName]
        if (last != null && e.time <= last + SAME_PAYMENT_MILLIS) return@mapNotNull null
        lastByApp[e.packageName] = e.time
        DetectedPayment(e.packageName, e.time)
    }

    companion object {
        const val SAME_PAYMENT_MILLIS = 15_000L
        private const val NPCI_PIN_PREFIX = "org.npci.upi.security."
        private const val PAYTM_RESULT = ".postpayment."
    }
}

/** "120 Sharma Store", "Rs 99.50 to Raju" or "Sharma Store 120", typed into the notification. */
object QuickEntry {
    data class Entry(val amountInPaise: Long, val paidTo: String)

    private const val AMOUNT = """(?:₹|rs\.?|inr)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:/-|rs\.?|rupees)?"""
    private val FIRST = Regex("""^$AMOUNT(?:\s+(.*))?$""", RegexOption.IGNORE_CASE)
    private val LAST = Regex("""^(.*\S)\s+$AMOUNT$""", RegexOption.IGNORE_CASE)
    private val TO = Regex("""^to\s+""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Entry? {
        val t = text.trim()
        val (amount, name) = FIRST.find(t)?.let { it.groupValues[1] to it.groupValues[2] }
            ?: LAST.find(t)?.let { it.groupValues[2] to it.groupValues[1] }
            ?: return null
        val paise = UpiNotificationParser.parseAmountToPaise(amount)?.takeIf { it > 0 } ?: return null
        val paidTo = name.trim().replace(TO, "")
        if (paidTo.none(Char::isLetter)) return null
        return Entry(paise, paidTo.take(60))
    }
}
