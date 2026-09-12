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
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_video").performClick()
        composeRule.onNodeWithText("動画配信").assertIsDisplayed()
        composeRule.onNodeWithTag("category_clear").performClick()
        composeRule.onAllNodesWithTag("category_clear").assertCountEquals(0)
    }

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

    @Test
    fun categoryOptionsShowColorsWithoutFreeInput() {
        showEditor()
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_create_new").assertIsDisplayed()
        composeRule.onNodeWithTag("category_option_ai").assertIsDisplayed()
        composeRule.onNodeWithTag("category_option_video").assertIsDisplayed()
        composeRule.onNodeWithTag("category_option_ai").performClick()
        composeRule.onNodeWithText("AIアシスタント").assertIsDisplayed()
    }

    @Test
    fun categoryDropdownUsesTheSameSurfaceColorRoleAsTheField() {
        showEditor()

        composeRule.onNodeWithTag("category_name").performClick()

        val menu = composeRule.onNodeWithTag("category_menu").fetchSemanticsNode()
        assertEquals("surface", menu.config[UiDesignSemantics.ContainerColorRole])
    }

    @Test
    fun categoryDropdownScrollsThroughManyOptions() {
        val manyCategories = (1..40).map { index ->
            Category(id = "category-$index", name = "カテゴリ%02d".format(index), color = "#42A5F5")
        }
        showEditor(categories = manyCategories)

        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_category-40").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun categoryFieldHasNoDropdownIconBecauseTheWholeFieldOpensIt() {
        showEditor()

        composeRule.onAllNodesWithTag("category_dropdown").assertCountEquals(0)
    }

    @Test
    fun newCategoryStartsCreationFlowWithoutImplicitSave() {
        var createRequested = false
        showEditor(onCreateCategory = { createRequested = true })
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_create_new").performClick()
        assertEquals(true, createRequested)
    }

    @Test
    fun selectedCategoryAndSubscriptionAreSubmittedThroughOneSaveRequest() {
        var savedSubscription: Subscription? = null
        var savedCategory: Category? = null
        showEditor { subscription, category ->
            savedSubscription = subscription
            savedCategory = category
            Result.success(Unit)
        }
        composeRule.onNodeWithTag("service_name").performTextInput("仕事サービス")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_video").performClick()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals("仕事サービス", savedSubscription?.serviceName)
        assertEquals(categories.first(), savedCategory)
    }

    @Test
    fun unseenPresetCategoryRemainsUnselected() {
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

        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals(null, savedCategory)
    }

    @Test
    fun unmatchedPresetCanClearExistingCategoryWithoutReusingIt() {
        var saved: Subscription? = null
        composeRule.setContent {
            SubscriptionManagerTheme {
                EditScreen(
                    existing = Subscription(
                        serviceName = "既存サービス",
                        billingCycle = BillingCycle.MONTHLY,
                        amount = 100,
                        currency = Currency.JPY,
                        categoryName = "動画配信",
                        categoryId = "video",
                        categoryColor = "#EF5350",
                        id = "existing-subscription",
                    ),
                    categories = categories,
                    presetSelection = PresetSelection(
                        key = "unmatched-existing",
                        serviceName = "プリセットサービス",
                        amount = 500,
                        billingCycle = BillingCycle.MONTHLY,
                        currency = Currency.JPY,
                        categoryName = "未登録分類",
                    ),
                    onSave = { subscription, _ -> saved = subscription; Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitForIdle()

        assertEquals("プリセットサービス", saved?.serviceName)
        assertNull(saved?.categoryId)
    }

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

    @Test
    fun createdCategoryResultIsConsumedAfterCategoryMasterEmits() {
        var consumed = 0
        composeRule.setContent {
            val emittedCategories = remember { mutableStateOf<List<Category>>(emptyList()) }
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = emittedCategories.value,
                    categoriesLoaded = true,
                    categoryLoadError = false,
                    presetSelection = null,
                    createdCategoryId = "created-id",
                    onCreatedCategoryConsumed = { consumed++ },
                    onSave = { _, _ -> Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                )
                TextButton(
                    onClick = {
                        emittedCategories.value = listOf(
                            Category(id = "created-id", name = "遅延カテゴリ", color = "#42A5F5"),
                        )
                    },
                    modifier = androidx.compose.ui.Modifier.testTag("emit_created_category"),
                ) { androidx.compose.material3.Text("カテゴリ反映") }
            }
        }

        assertEquals(0, consumed)
        composeRule.onNodeWithTag("emit_created_category").performClick()
        composeRule.waitUntil(5_000) { consumed == 1 }
        composeRule.onNodeWithContentDescription("カテゴリ、遅延カテゴリ").assertIsDisplayed()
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
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_video").performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("動画配信").assertIsDisplayed()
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
