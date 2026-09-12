package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CategoryInputScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val categories = listOf(
        Category(id = "video", name = "動画配信", color = "#EF5350"),
        Category(id = "ai", name = "AIアシスタント", color = "#9CCC65"),
    )

    private fun showEditor(
        categoriesLoaded: Boolean = true,
        categoryLoadError: Boolean = false,
        onSave: suspend (Subscription, Category?) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    ) {
        composeRule.setContent {
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = categories,
                    categoriesLoaded = categoriesLoaded,
                    categoryLoadError = categoryLoadError,
                    presetSelection = null,
                    onSave = onSave,
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                    onRetryCategories = {},
                )
            }
        }
    }

    @Test
    fun newSubscriptionCanBeSavedInactive() {
        var saved: Subscription? = null
        showEditor { subscription, _ -> saved = subscription; Result.success(Unit) }
        composeRule.onNodeWithTag("status_toggle").performScrollTo().assertIsOn().performClick().assertIsOff()
        composeRule.onNodeWithTag("service_name").performScrollTo().performTextInput("Inactive service")
        composeRule.onNodeWithTag("amount").performScrollTo().performTextInput("100")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()
        assertEquals(Status.INACTIVE, saved?.status)
    }

    @Test
    fun categoryDropdownSelectsAndClearsExistingCategory() {
        showEditor()
        composeRule.onNodeWithTag("category_dropdown").performClick()
        composeRule.onNodeWithText("動画配信").performClick()
        composeRule.onNodeWithTag("category_name").assertTextContains("動画配信")
        composeRule.onNodeWithTag("category_dropdown").performClick()
        composeRule.onNodeWithText("カテゴリなし").performClick()
        composeRule.onNodeWithTag("category_name").assertTextContains("")
        composeRule.onAllNodesWithTag("selected_category_color").assertCountEquals(0)
    }

    @Test
    fun existingCategoryCanBeSearchedAndShowsReadOnlyColorWithoutPalette() {
        showEditor()

        composeRule.onNodeWithTag("category_name").performTextInput("動画")
        composeRule.onNodeWithTag("category_candidate_video").performScrollTo().assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("category_name").assertTextContains("動画配信")
        composeRule.onNodeWithTag("selected_category_color").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("new_category_palette").assertCountEquals(0)
    }

    @Test
    fun newCategoryUsesBlueByDefaultWithoutShowingColorSelection() {
        showEditor()

        composeRule.onNodeWithTag("category_name").performTextInput("仕事")
        composeRule.onAllNodesWithTag("new_category_palette").assertCountEquals(0)
        composeRule.onAllNodesWithTag("category_color_$DEFAULT_CATEGORY_COLOR").assertCountEquals(0)
    }

    @Test
    fun newCategoryAndSubscriptionAreSubmittedThroughOneSaveRequest() {
        var savedSubscription: Subscription? = null
        var savedCategory: Category? = null
        showEditor { subscription, category ->
            savedSubscription = subscription
            savedCategory = category
            Result.success(Unit)
        }
        composeRule.onNodeWithTag("service_name").performTextInput("仕事サービス")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("category_name").performTextInput("仕事")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals("仕事サービス", savedSubscription?.serviceName)
        assertEquals(Category(name = "仕事", color = DEFAULT_CATEGORY_COLOR), savedCategory)
    }

    @Test
    fun unseenPresetCategoryUsesTheSameNewCategoryPath() {
        var savedCategory: Category? = null
        composeRule.setContent {
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = categories,
                    presetSelection = PresetSelection(
                        key = "preset",
                        serviceName = "Preset Service",
                        amount = 500,
                        billingCycle = BillingCycle.MONTHLY,
                        currency = Currency.JPY,
                        categoryName = "プリセット分類",
                    ),
                    onSave = { _, category -> savedCategory = category; Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("new_category_palette").assertCountEquals(0)
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals(Category(name = "プリセット分類", color = DEFAULT_CATEGORY_COLOR), savedCategory)
    }

    @Test
    fun categoryInputSurvivesStateRestorationWithoutColorSelection() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = categories,
                    categoriesLoaded = true,
                    categoryLoadError = false,
                    presetSelection = null,
                    onSave = { _, _ -> Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                    onRetryCategories = {},
                )
            }
        }
        composeRule.onNodeWithTag("category_name").performTextInput("仕事")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("category_name").assertTextContains("仕事")
        composeRule.onAllNodesWithTag("new_category_palette").assertCountEquals(0)
    }

    @Test
    fun loadingStateKeepsCategoryFieldSafe() {
        showEditor(categoriesLoaded = false)
        composeRule.onNodeWithTag("category_loading").assertIsDisplayed()
    }

    @Test
    fun errorStateOffersRetryWithoutReplacingTheEditor() {
        showEditor(categoryLoadError = true)
        composeRule.onNodeWithTag("category_load_error").assertIsDisplayed()
        composeRule.onNodeWithText("再試行").assertIsDisplayed()
    }
}
