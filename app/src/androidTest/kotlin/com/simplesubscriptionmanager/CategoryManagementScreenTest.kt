package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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
    fun sharedCategoryListProvidesManualRefresh() {
        var refreshes = 0
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryManagementScreen(
                    categories, true, false, {}, {}, { Result.success(Unit) }, {}, {},
                    shared = true,
                    onRefresh = { refreshes++ },
                )
            }
        }

        composeRule.onNodeWithTag("category_refresh").assertIsDisplayed().performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun conflictKeepsEditedCategoryAndOffersLatestVersion() {
        var reviewed = false
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryEditorScreen(
                    existing = categories.first(), categories = categories,
                    onSave = {
                        Result.failure(com.simplesubscriptionmanager.network.SharingItemConflictException(
                            com.simplesubscriptionmanager.network.SharingConflictItem.Category(
                                com.simplesubscriptionmanager.data.SharingCategorySnapshot(
                                    id = "123e4567-e89b-42d3-a456-426614174000",
                                    name = "最新版", color = "#EF5350", createdAt = 1, updatedAt = 2,
                                ),
                            ),
                        ))
                    },
                    onSaved = {}, onBack = {}, onReviewLatest = { reviewed = true },
                )
            }
        }

        composeRule.onNodeWithTag("category_editor_name").performTextInput("変更")
        composeRule.onNodeWithTag("category_editor_save").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_conflict").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_conflict").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("category_editor_name").assertTextContains("変更", substring = true)
        composeRule.onNodeWithTag("category_review_latest").performScrollTo().performClick()
        assertTrue(reviewed)
        composeRule.onNodeWithTag("category_editor_name").assertTextContains("最新版")
    }

    @Test
    fun deletedConflictReturnsFromEditor() {
        var deleted = false
        composeRule.setContent {
            SubscriptionManagerTheme {
                CategoryEditorScreen(
                    existing = categories.first(), categories = categories,
                    onSave = { Result.failure(com.simplesubscriptionmanager.network.SharingItemConflictException(null)) },
                    onSaved = {}, onBack = {}, onDeletedConflict = { deleted = true },
                )
            }
        }

        composeRule.onNodeWithTag("category_editor_name").performTextInput("変更")
        composeRule.onNodeWithTag("category_editor_save").performClick()
        composeRule.waitForIdle()
        assertTrue(deleted)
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
        val first = composeRule.onNodeWithTag("category_editor_color_#78909C").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("category_editor_color_#29B6F6").fetchSemanticsNode().boundsInRoot
        val fourth = composeRule.onNodeWithTag("category_editor_color_#26C6DA").fetchSemanticsNode().boundsInRoot
        val leftSpace = first.left - palette.left
        val betweenSpace = second.left - first.right
        val rightSpace = palette.right - fourth.right

        assertTrue(kotlin.math.abs(leftSpace - betweenSpace) <= 1f)
        assertTrue(kotlin.math.abs(leftSpace - rightSpace) <= 1f)
    }
}
