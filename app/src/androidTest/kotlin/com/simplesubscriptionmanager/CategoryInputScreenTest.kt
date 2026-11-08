package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        existing: Subscription? = null,
        categories: List<Category> = this.categories,
        categoriesLoaded: Boolean = true,
        categoryLoadError: Boolean = false,
        onCreateCategory: () -> Unit = {},
        onSave: suspend (Subscription, Category?) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    ) {
        composeRule.setContent {
            SubscriptionManagerTheme {
                EditScreen(
                    existing = existing,
                    categories = categories,
                    categoriesLoaded = categoriesLoaded,
                    categoryLoadError = categoryLoadError,
                    presetSelection = null,
                    onSave = onSave,
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                    onRetryCategories = {},
                    onCreateCategory = onCreateCategory,
                )
            }
        }
    }

    // テスト仕様ID: 00011
    @Test
    fun editingExistingSubscriptionCanExplicitlyClearItsCategory() {
        var saved: Subscription? = null
        showEditor(
            existing = Subscription(
                serviceName = "既存サービス",
                billingCycle = BillingCycle.MONTHLY,
                amount = 100,
                currency = Currency.JPY,
                categoryName = "動画配信",
                categoryId = "video",
                categoryColor = "#EF5350",
                id = "subscription-id",
            ),
            onSave = { subscription, _ -> saved = subscription; Result.success(Unit) },
        )
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_video").performClick()
        composeRule.onNodeWithTag("category_clear").performClick()
        composeRule.onNodeWithTag("service_name").performTextReplacement("更新サービス")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals("更新サービス", saved?.serviceName)
        assertNull(saved?.categoryId)
        assertNull(saved?.categoryName)
    }

    // テスト仕様ID: 00020
    @Test
    fun presetCategoryHydratesAfterFailedLoadIsRetried() {
        composeRule.setContent {
            val loadError = remember { mutableStateOf(true) }
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = if (loadError.value) emptyList() else categories,
                    categoriesLoaded = true,
                    categoryLoadError = loadError.value,
                    presetSelection = PresetSelection(
                        key = "retry-preset",
                        serviceName = "再試行サービス",
                        amount = 500,
                        billingCycle = BillingCycle.MONTHLY,
                        currency = Currency.JPY,
                        categoryName = "動画配信",
                    ),
                    onSave = { _, _ -> Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                    onRetryCategories = {},
                )
                TextButton(
                    onClick = { loadError.value = false },
                    modifier = androidx.compose.ui.Modifier.testTag("retry_categories_state"),
                ) { androidx.compose.material3.Text("再試行") }
            }
        }

        composeRule.onNodeWithTag("retry_categories_state").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("動画配信").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("カテゴリ、動画配信").assertIsDisplayed()
    }

    // テスト仕様ID: 00024
    @Test
    fun errorStateOffersRetryWithoutReplacingTheEditor() {
        showEditor(categoryLoadError = true)
        composeRule.onNodeWithTag("category_load_error").assertIsDisplayed()
        composeRule.onNodeWithText("再試行").assertIsDisplayed()
    }

    // テスト仕様ID: 00025
    @Test
    fun unresolvedExistingCategoryCannotBeOverwrittenWhenMasterOmitsIt() {
        showEditor(
            existing = Subscription(
                serviceName = "保護対象",
                billingCycle = BillingCycle.MONTHLY,
                amount = 100,
                currency = Currency.JPY,
                categoryName = "旧カテゴリ",
                categoryId = "missing",
                categoryColor = "#42A5F5",
            ),
            categories = listOf(Category(id = "other", name = "別カテゴリ", color = "#EF5350")),
        )

        composeRule.onNodeWithTag("service_name").performTextReplacement("更新後")
        composeRule.onNodeWithTag("save_subscription").assertIsNotEnabled()
    }
}
