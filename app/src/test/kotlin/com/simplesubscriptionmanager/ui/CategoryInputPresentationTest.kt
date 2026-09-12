package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.domain.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryInputPresentationTest {
    private val categories = listOf(
        Category(id = "video", name = "動画配信", color = "#EF5350"),
        Category(id = "ai", name = "AIアシスタント", color = "#9CCC65"),
        Category(id = "music", name = "音楽", color = "#5C6BC0"),
    )

    @Test
    fun `standard palette contains twelve unique colors`() {
        assertEquals(12, CATEGORY_COLOR_OPTIONS.size)
        assertTrue(CATEGORY_COLOR_OPTIONS.single { it.isDefault }.isDefault)
        assertEquals(CATEGORY_COLOR_OPTIONS.size, CATEGORY_COLOR_OPTIONS.map { it.hex }.distinct().size)
        assertTrue(CATEGORY_COLOR_OPTIONS.none { it.name.startsWith("パステル") })
    }

    @Test
    fun `selection options are sorted by name and do not contain an uncategorized option`() {
        assertEquals(
            listOf("AIアシスタント", "動画配信", "音楽"),
            categorySelectionOptions(categories).map { it.name },
        )
        assertTrue(categorySelectionOptions(categories).all { it.id.isNotBlank() })
    }

    @Test
    fun `preset category resolves only an exact existing name`() {
        assertEquals("video", resolvePresetCategoryId(categories, "動画配信"))
        assertEquals(null, resolvePresetCategoryId(categories, "動画"))
        assertEquals(null, resolvePresetCategoryId(categories, ""))
    }

    @Test
    fun `unmatched preset does not fall back to existing category`() {
        assertEquals(null, resolveInitialCategoryId(categories, "unknown", "video", "動画配信"))
        assertEquals("video", resolveInitialCategoryId(categories, null, "video", "動画配信"))
    }

    @Test
    fun `existing category ID is retained while category master is delayed or missing`() {
        assertEquals("stale-id", resolveInitialCategoryId(categories, null, "stale-id", "旧カテゴリ"))
    }
}
