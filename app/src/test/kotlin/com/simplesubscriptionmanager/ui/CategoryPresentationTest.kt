package com.simplesubscriptionmanager.ui

import androidx.compose.ui.graphics.Color
import com.simplesubscriptionmanager.domain.CATEGORY_COLORS
import com.simplesubscriptionmanager.domain.categoryListBackgroundColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPresentationTest {
    @Test
    fun `all palette colors choose black or white with WCAG contrast`() {
        CATEGORY_COLORS.forEach { hex ->
            val background = parseCategoryColor(hex)!!
            val foreground = categoryContentColor(background)
            assertTrue(foreground == Color.Black || foreground == Color.White)
            assertTrue("$hex contrast", contrastRatio(background, foreground) >= 4.5)
        }
    }

    @Test
    fun `all mapped pastel backgrounds choose black or white with WCAG contrast`() {
        CATEGORY_COLORS.mapNotNull(::categoryListBackgroundColor).forEach { hex ->
            val background = parseCategoryColor(hex)!!
            val foreground = categoryContentColor(background)

            assertTrue(foreground == Color.Black || foreground == Color.White)
            assertTrue("$hex contrast", contrastRatio(background, foreground) >= 4.5)
        }
    }

    @Test
    fun `invalid color does not parse`() {
        assertEquals(null, parseCategoryColor("#123"))
        assertEquals(null, parseCategoryColor("not-a-color"))
    }
}
