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

    // テスト仕様ID: 00029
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

    // テスト仕様ID: 00030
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

    // テスト仕様ID: 00031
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

}
