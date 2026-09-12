package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.SemanticsMatcher
import com.simplesubscriptionmanager.domain.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CategoryManagementScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val categories = listOf(
        Category(id = "video", name = "動画配信", color = "#EF5350"),
        Category(id = "ai", name = "AIアシスタント", color = "#9CCC65"),
    )

    @Test
    fun listShowsCategoriesAndLeftSwipeOpensMandatoryWarning() {
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryManagementScreen(categories, true, false, {}, {}, { Result.success(Unit) }, {}, {})
            }
        }

        composeRule.onNodeWithText("AIアシスタント").assertIsDisplayed()
        composeRule.onNodeWithText("動画配信").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("このカテゴリを削除すると、紐づくサブスクリプションはカテゴリなしになります。元に戻せません。").assertIsDisplayed()
        composeRule.onNodeWithText("キャンセル").performClick()
    }

    @Test
    fun emptyCategoryStateUsesOnlyTheCircularFloatingActionButton() {
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryManagementScreen(emptyList(), true, false, {}, {}, { Result.success(Unit) }, {}, {})
            }
        }

        composeRule.onAllNodesWithTag("category_add").assertCountEquals(1)
        composeRule.onNodeWithText("カテゴリを追加").assertDoesNotExist()
        val fab = composeRule.onNodeWithTag("category_add").fetchSemanticsNode()
        assertEquals("circle", fab.config[UiDesignSemantics.Shape])
        assertEquals(8, fab.config[UiDesignSemantics.VerticalOffsetDp])
    }

    @Test
    fun editorRejectsDuplicateAndSavesSelectedColor() {
        var saved: Category? = null
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryEditorScreen(null, categories, { saved = it; Result.success(it) }, {}, {})
            }
        }

        composeRule.onNodeWithTag("category_editor_name").performTextInput("動画配信")
        composeRule.onNodeWithTag("category_editor_save").assertIsNotEnabled()
        composeRule.onNodeWithTag("category_editor_name").performTextInput("追加")
        composeRule.onNodeWithTag("category_editor_save").assertIsEnabled()
        composeRule.onNodeWithTag("category_editor_color_#FFA726").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_editor_save").performClick()
        composeRule.waitForIdle()

        assertEquals("動画配信追加", saved?.name)
        assertEquals("#FFA726", saved?.color)
    }

    @Test
    fun editorUsesSurfaceForInputAndDoesNotDisplayColorCodes() {
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryEditorScreen(null, categories, { Result.success(Category("追加", "#42A5F5", "new")) }, {}, {})
            }
        }

        composeRule.onNodeWithTag("category_editor_name").assert(
            SemanticsMatcher.expectValue(UiDesignSemantics.ContainerColorRole, "surface"),
        )
        composeRule.onNodeWithText("ブルー").assertDoesNotExist()
        composeRule.onNodeWithText("#42A5F5").assertDoesNotExist()
        composeRule.onNodeWithTag("category_editor_color_#42A5F5").assertIsDisplayed()
        composeRule.onNodeWithTag("category_editor_color_#BBDEFB").assertDoesNotExist()
    }

    @Test
    fun editorDistributesColorSwatchesWithEqualHorizontalSpacing() {
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryEditorScreen(null, categories, { Result.success(Category("追加", "#42A5F5", "new")) }, {}, {})
            }
        }

        val palette = composeRule.onNodeWithTag("category_editor_color_palette").fetchSemanticsNode().boundsInRoot
        val first = composeRule.onNodeWithTag("category_editor_color_#EF5350").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("category_editor_color_#EC407A").fetchSemanticsNode().boundsInRoot
        val fourth = composeRule.onNodeWithTag("category_editor_color_#5C6BC0").fetchSemanticsNode().boundsInRoot
        val leftSpace = first.left - palette.left
        val betweenSpace = second.left - first.right
        val rightSpace = palette.right - fourth.right

        assertTrue(kotlin.math.abs(leftSpace - betweenSpace) <= 1f)
        assertTrue(kotlin.math.abs(leftSpace - rightSpace) <= 1f)
    }
}
