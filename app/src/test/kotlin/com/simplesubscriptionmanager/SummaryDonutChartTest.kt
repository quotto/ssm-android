package com.simplesubscriptionmanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SummaryDonutChartTest {
    @Test
    fun `finds clockwise segment from twelve oclock`() {
        val values = listOf(50L, 30L, 20L)

        assertEquals(0, findDonutSegment(0f, 0.8f, values))
        assertEquals(0, findDonutSegment(179f, 0.8f, values))
        assertEquals(1, findDonutSegment(181f, 0.8f, values))
        assertEquals(2, findDonutSegment(300f, 0.8f, values))
    }

    @Test
    fun `ignores zero value segments`() {
        assertEquals(1, findDonutSegment(10f, 0.8f, listOf(0L, 100L)))
    }

    @Test
    fun `does not select hole outside ring or empty total`() {
        assertNull(findDonutSegment(90f, 0.4f, listOf(100L)))
        assertNull(findDonutSegment(90f, 1.1f, listOf(100L)))
        assertNull(findDonutSegment(90f, 0.8f, listOf(0L, 0L)))
    }

    @Test
    fun `normalizes negative and wrapped angles`() {
        val values = listOf(25L, 75L)

        assertEquals(1, findDonutSegment(-1f, 0.8f, values))
        assertEquals(0, findDonutSegment(361f, 0.8f, values))
    }

    @Test
    fun `shrinks center amount font as the formatted value grows`() {
        assertEquals(18f, summaryCenterAmountFontSizeSp("9,999円/月"), 0f)
        assertEquals(18f, summaryCenterAmountFontSizeSp("10,000円/月"), 0f)
        assertEquals(15f, summaryCenterAmountFontSizeSp("199,200円/年"), 0f)
        assertEquals(15f, summaryCenterAmountFontSizeSp("1,000,000円/年"), 0f)
        assertEquals(12f, summaryCenterAmountFontSizeSp("1000000000000+/年"), 0f)
    }

    @Test
    fun `formats center amount with the selected period suffix`() {
        assertEquals("79,200円/月", summaryCenterAmountText("79,200円", annual = false))
        assertEquals("79,200円/年", summaryCenterAmountText("79,200円", annual = true))
    }

    @Test
    fun `includes the twelve oclock boundary in separator angles`() {
        assertEquals(listOf(-90f, 90f, 198f), donutSeparatorAngles(listOf(50, 30, 20)))
    }
}
