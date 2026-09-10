package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryInputPresentationTest {
    private val categories = listOf(
        Category(id = "video", name = "動画配信", color = "#EF5350"),
        Category(id = "ai", name = "AIアシスタント", color = "#9CCC65"),
        Category(id = "music", name = "音楽", color = "#5C6BC0"),
    )

    @Test
    fun `candidates are partial case insensitive matches in name order`() {
        val english = categories + Category(id = "tool", name = "AI Tools", color = "#42A5F5")

        assertEquals(
            listOf("AI Tools", "AIアシスタント"),
            filterCategoryCandidates(english, "ai").map(Category::name),
        )
        assertTrue(filterCategoryCandidates(categories, "").isEmpty())
    }

    @Test
    fun `exact existing name resolves to existing category and hides palette`() {
        val result = resolveCategoryInput(categories, "動画配信")

        assertEquals(CategoryInputResolution.Existing(categories.first()), result)
        assertFalse(result.showsNewCategoryPalette)
    }

    @Test
    fun `new non blank name always resolves using default color without palette`() {
        val result = resolveCategoryInput(categories, "仕事 ")

        assertEquals(CategoryInputResolution.New("仕事", DEFAULT_CATEGORY_COLOR), result)
        assertFalse(result.showsNewCategoryPalette)
    }

    @Test
    fun `blank input resolves to no category and standard palette is fixed`() {
        assertEquals(CategoryInputResolution.None, resolveCategoryInput(categories, "  "))
        assertEquals(12, CATEGORY_COLOR_OPTIONS.size)
        assertEquals(DEFAULT_CATEGORY_COLOR, CATEGORY_COLOR_OPTIONS.single { it.isDefault }.hex)
        assertEquals(CATEGORY_COLOR_OPTIONS.size, CATEGORY_COLOR_OPTIONS.map { it.hex }.distinct().size)
        assertTrue(CATEGORY_COLOR_OPTIONS.none { it.name.startsWith("パステル") })
    }
}
