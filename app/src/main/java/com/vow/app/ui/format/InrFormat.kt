package com.vow.app.ui.format

import kotlin.math.absoluteValue
import kotlin.math.roundToLong

object InrFormat {
    const val RUPEE = "₹"
    private const val MINUS = "−"

    /**
     * Formats paise as Indian-grouped rupees: 12345678 → "₹1,23,456.78".
     * Negative values use a true minus sign: "−₹450.00".
     */
    fun format(amountInPaise: Long, showPaise: Boolean = true): String {
        val negative = amountInPaise < 0
        val abs = if (amountInPaise == Long.MIN_VALUE) Long.MAX_VALUE else amountInPaise.absoluteValue
        val rupees = abs / 100
        val paise = abs % 100

        val sb = StringBuilder()
        if (negative) sb.append(MINUS)
        sb.append(RUPEE).append(groupIndian(rupees))
        if (showPaise) sb.append('.').append(paise.toString().padStart(2, '0'))
        return sb.toString()
    }

    /** 1234567 → "12,34,567": the last three digits, then groups of two. */
    fun groupIndian(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val groups = ArrayDeque<String>()
        var rest = head
        while (rest.length > 2) {
            groups.addFirst(rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) groups.addFirst(rest)
        return groups.joinToString(",") + "," + digits.takeLast(3)
    }

    /** Exact Long interpolation (no Float precision loss for large paise values). */
    fun lerp(from: Long, to: Long, fraction: Float): Long =
        from + ((to - from).toDouble() * fraction.toDouble()).roundToLong()
}
