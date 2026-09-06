package com.simplesubscriptionmanager.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryDomainTest {
    @Test
    fun `category name uses existing name normalization and color is stored uppercase`() {
        val result = validateCategory(Category(name = "動画配信  ", color = "#ef5350"))

        assertEquals("動画配信", result.getOrThrow().name)
        assertEquals("#EF5350", result.getOrThrow().color)
    }

    @Test
    fun `category rejects invalid name and colors outside fixed palette`() {
        assertTrue(validateCategory(Category(name = "  ", color = "#EF5350")).isFailure)
        assertTrue(validateCategory(Category(name = "動画\u0000", color = "#EF5350")).isFailure)
        assertTrue(validateCategory(Category(name = "動画", color = "EF5350")).isFailure)
        assertTrue(validateCategory(Category(name = "動画", color = "#80EF5350")).isFailure)
        assertTrue(validateCategory(Category(name = "動画", color = "#123456")).isFailure)
    }

    @Test
    fun `all twenty four fixed standard and pastel colors are accepted`() {
        assertEquals(24, CATEGORY_COLORS.size)
        assertTrue("#FFCDD2" in CATEGORY_COLORS)
        assertTrue("#D7CCC8" in CATEGORY_COLORS)
        CATEGORY_COLORS.forEach { color ->
            assertEquals(color, validateCategory(Category(name = color, color = color)).getOrThrow().color)
        }
    }
}
