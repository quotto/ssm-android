package com.simplesubscriptionmanager.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `exactly sixteen standard colors are accepted and pastel colors are not storable`() {
        assertEquals(16, CATEGORY_COLORS.size)
        assertTrue("#FFCDD2" !in CATEGORY_COLORS)
        assertTrue("#D7CCC8" !in CATEGORY_COLORS)
        CATEGORY_COLORS.forEach { color ->
            assertEquals(color, validateCategory(Category(name = color, color = color)).getOrThrow().color)
        }
        assertTrue(validateCategory(Category(name = "動画", color = "#FFCDD2")).isFailure)
    }

    @Test
    fun `standard color maps deterministically to its pastel list background`() {
        val storedColor = validateCategory(Category(name = "動画", color = "#42a5f5")).getOrThrow().color

        assertEquals("#42A5F5", storedColor)
        assertEquals("#BBDEFB", categoryListBackgroundColor(storedColor))
        assertEquals("#FFCDD2", categoryListBackgroundColor("#EF5350"))
        assertEquals("#F8BBD0", categoryListBackgroundColor("#EC407A"))
        assertEquals("#E1BEE7", categoryListBackgroundColor("#AB47BC"))
        assertEquals("#C5CAE9", categoryListBackgroundColor("#5C6BC0"))
        assertEquals("#BBDEFB", categoryListBackgroundColor("#42A5F5"))
        assertEquals("#B2EBF2", categoryListBackgroundColor("#26C6DA"))
        assertEquals("#B2DFDB", categoryListBackgroundColor("#26A69A"))
        assertEquals("#C8E6C9", categoryListBackgroundColor("#66BB6A"))
        assertEquals("#DDEFCB", categoryListBackgroundColor("#9CCC65"))
        assertEquals("#FFF9C4", categoryListBackgroundColor("#FFCA28"))
        assertEquals("#FFE0B2", categoryListBackgroundColor("#FFA726"))
        assertEquals("#D7CCC8", categoryListBackgroundColor("#8D6E63"))
        assertEquals("#D1C4E9", categoryListBackgroundColor("#7E57C2"))
        assertEquals("#B3E5FC", categoryListBackgroundColor("#29B6F6"))
        assertEquals("#A5D6A7", categoryListBackgroundColor("#43A047"))
        assertEquals("#CFD8DC", categoryListBackgroundColor("#78909C"))
        assertEquals("#BBDEFB", categoryListBackgroundColor("#42a5f5"))
    }

    @Test
    fun `unknown or malformed color has no list background`() {
        assertNull(categoryListBackgroundColor("#123456"))
        assertNull(categoryListBackgroundColor("#EF5350FF"))
        assertNull(categoryListBackgroundColor("EF5350"))
    }
}
