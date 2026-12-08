package com.vow.app.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test

class InrFormatTest {

    @Test
    fun indianGrouping() {
        assertEquals("0", InrFormat.groupIndian(0))
        assertEquals("999", InrFormat.groupIndian(999))
        assertEquals("1,000", InrFormat.groupIndian(1_000))
        assertEquals("12,345", InrFormat.groupIndian(12_345))
        assertEquals("1,23,456", InrFormat.groupIndian(123_456))
        assertEquals("12,34,567", InrFormat.groupIndian(1_234_567))
        assertEquals("1,23,45,67,890", InrFormat.groupIndian(1_234_567_890))
    }

    @Test
    fun formatsPaise() {
        assertEquals("₹0.00", InrFormat.format(0))
        assertEquals("₹0.05", InrFormat.format(5))
        assertEquals("₹45.00", InrFormat.format(4_500))
        assertEquals("₹1,23,456.78", InrFormat.format(12_345_678))
        assertEquals("₹1,23,456", InrFormat.format(12_345_678, showPaise = false))
        assertEquals("−₹450.00", InrFormat.format(-45_000))
    }

    @Test
    fun lerpIsExactOnLargeValues() {
        val big = 9_876_543_210_99L
        assertEquals(big, InrFormat.lerp(0, big, 1f))
        assertEquals(0L, InrFormat.lerp(0, big, 0f))
        assertEquals(15_000L, InrFormat.lerp(10_000, 20_000, 0.5f))
    }
}
