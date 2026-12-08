package com.vow.app.upi

import com.vow.app.data.db.entity.TxDirection
import com.vow.app.data.db.entity.UpiSource
import java.security.MessageDigest

/** Raw text pulled from a posted notification. No Android types, so parsing is JVM-testable. */
data class UpiNotification(
    val packageName: String,
    val title: String?,
    val text: String?,
    val bigText: String? = null,
    val postedAt: Long,
)

data class ParsedUpiTransaction(
    val source: UpiSource,
    val amountInPaise: Long,
    val merchantName: String,
    val direction: TxDirection,
    val timestamp: Long,
    val dedupHash: String,
)

/**
 * Pure-Kotlin parser for PhonePe, Paytm and Google Pay payment notifications.
 *
 * Pipeline: hard package whitelist → anti-spam filter → direction → amount → merchant →
 * SHA-256 dedup hash. Anything ambiguous returns null: a missed capture is better than a
 * fake one in the ledger.
 */
object UpiNotificationParser {

    /** The ONLY packages ever parsed. Every other notification is ignored unread. */
    val WHITELIST: Map<String, UpiSource> = mapOf(
        "com.phonepe.app" to UpiSource.PHONEPE,
        "net.one97.paytm" to UpiSource.PAYTM,
        "com.google.android.apps.nbu.paisa.user" to UpiSource.GPAY,
    )

    const val DEDUP_BUCKET_MILLIS = 90_000L
    private const val MAX_PAISE = 10_00_000_00L // ₹10,00,000: well above any UPI per-transaction limit
    const val UNKNOWN_MERCHANT = "Unknown"

    private val RX = setOf(RegexOption.IGNORE_CASE)

    /** Promotions, reminders, requests and failures never become ledger entries. */
    private val SPAM = Regex(
        """\b(?:cashback|offers?|loans?|scratch\s?cards?|credit\s+score|cibil|reminders?|remind|due|coupons?|""" +
            """vouchers?|rewards?|won|win|pre-?approved|emi|refer|invite|deals?|sale|discount|requested|""" +
            """requests?|collect|failed|declined|unsuccessful|pending|expired|expires|bill\s+is\s+ready)\b""" +
            """|\d+\s?%\s?off""",
        RX,
    )

    /** "received your payment" is a merchant acknowledging OUR debit, so it is excluded. */
    private val CREDIT = Regex("""\b(?:received(?!\s+your)|credited|sent\s+you|paid\s+you|added\s+to\s+your|refund(?:ed)?)\b""", RX)
    private val DEBIT = Regex("""\b(?:paid|sent|debited|transferred|spent|payment\s+of|payment\s+to)\b""", RX)

    private val AMOUNT = Regex("""(?:₹|\bRs\.?|\bINR)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RX)

    private const val NAME = """([\p{L}\p{N}][\p{L}\p{N}&'@._\- ]{0,59}?)"""
    private const val END =
        """(?=\s+(?:via|using|from|on|is|was|has|for|at|upi|ref|txn|successful|successfully|with|through|and)\b|[.!,|:;](?:\s|$)|\s*$)"""

    private val DEBIT_TO = Regex("""\b(?:paid|sent|transferred|payment|debited)\b.*?\bto\s+$NAME$END""", RX)
    private val DEBIT_AT = Regex("""\b(?:paid|spent)\b.*?\bat\s+$NAME$END""", RX)
    private val CREDIT_FROM = Regex("""\bfrom\s+$NAME$END""", RX)
    private val CREDIT_SENDER = Regex("""^$NAME\s+(?:has\s+)?(?:sent|paid)\s+you\b""", RX)

    private val APP_NAMES = setOf("phonepe", "paytm", "google pay", "gpay", "g pay")
    private val SUFFIX = Regex("""\s+(?:pvt\.?\s*ltd\.?|private\s+limited|limited|ltd\.?|pvt\.?)$""", RX)
    private val WS = Regex("""\s+""")

    fun parse(n: UpiNotification): ParsedUpiTransaction? {
        val source = WHITELIST[n.packageName] ?: return null

        val segments = listOfNotNull(n.title, n.bigText ?: n.text)
            .map { it.replace(WS, " ").trim() }
            .filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        val all = segments.joinToString(" \n ")

        if (SPAM.containsMatchIn(all)) return null

        val direction = when {
            CREDIT.containsMatchIn(all) -> TxDirection.CREDIT
            DEBIT.containsMatchIn(all) -> TxDirection.DEBIT
            else -> return null
        }

        val amount = segments.firstNotNullOfOrNull { seg -> AMOUNT.find(seg)?.groupValues?.get(1)?.let(::parseAmountToPaise) }
            ?: return null
        if (amount <= 0 || amount > MAX_PAISE) return null

        val merchant = extractMerchant(segments, n.title, direction) ?: UNKNOWN_MERCHANT

        return ParsedUpiTransaction(
            source = source,
            amountInPaise = amount,
            merchantName = merchant,
            direction = direction,
            timestamp = n.postedAt,
            dedupHash = dedupHash(n.packageName, amount, merchant, n.postedAt),
        )
    }

    /** "12,450.50" → 1245050, "1,23,456.7" → 12345670, "349" → 34900. */
    fun parseAmountToPaise(raw: String): Long? {
        val clean = raw.trimEnd(',', '.').replace(",", "")
        val rupeesPart = clean.substringBefore('.')
        if (rupeesPart.isEmpty() || rupeesPart.length > 9) return null
        val rupees = rupeesPart.toLongOrNull() ?: return null
        val paise = if (clean.contains('.')) {
            clean.substringAfter('.').padEnd(2, '0').take(2).toLongOrNull() ?: return null
        } else {
            0L
        }
        return rupees * 100 + paise
    }

    private fun extractMerchant(segments: List<String>, title: String?, direction: TxDirection): String? {
        val patterns = if (direction == TxDirection.DEBIT) listOf(DEBIT_TO, DEBIT_AT) else listOf(CREDIT_SENDER, CREDIT_FROM)
        for (pattern in patterns) {
            for (seg in segments) {
                val found = pattern.find(seg)?.groupValues?.get(1)?.let(::cleanMerchant)
                if (found != null) return found
            }
        }
        // Google Pay often puts the payee alone in the title: "Swiggy" / "You paid ₹245.00".
        val t = title?.trim().orEmpty()
        val titleIsName = t.length in 2..40 &&
            t.none { it.isDigit() || it == '₹' } &&
            t.lowercase() !in APP_NAMES &&
            !CREDIT.containsMatchIn(t) && !DEBIT.containsMatchIn(t)
        return if (titleIsName) cleanMerchant(t) else null
    }

    /**
     * Display-ready merchant: VPA → local part ("chaiwala.raju@okaxis" → "Chaiwala Raju"),
     * corporate suffixes dropped ("Zomato Pvt Ltd" → "Zomato"), ALL-CAPS/lowercase title-cased.
     */
    fun cleanMerchant(raw: String): String? {
        var s = raw.trim().trim('.', ',', '-', ':', ';', ' ')
        if ('@' in s) s = s.substringBefore('@').replace('.', ' ').replace('_', ' ')
        s = s.replace(WS, " ").trim()
        while (true) {
            val stripped = s.replace(SUFFIX, "").trim()
            if (stripped == s || stripped.isEmpty()) break
            s = stripped
        }
        if (s.none(Char::isLetter)) return null
        if (s == s.uppercase() || s == s.lowercase()) {
            s = s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercaseChar) }
        }
        return s.take(60)
    }

    /** Lowercase, single-spaced merchant key used for hashing, dedup and rule matching. */
    fun normalizeMerchant(name: String): String = name.trim().lowercase().replace(WS, " ")

    /** SHA-256 of (packageName, amountInPaise, normalizedMerchant, timestamp / 90 000) as hex. */
    fun dedupHash(packageName: String, amountInPaise: Long, merchantName: String, timestamp: Long): String {
        val key = "$packageName|$amountInPaise|${normalizeMerchant(merchantName)}|${timestamp / DEDUP_BUCKET_MILLIS}"
        return MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
