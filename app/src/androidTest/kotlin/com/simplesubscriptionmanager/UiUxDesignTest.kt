package com.simplesubscriptionmanager

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.toEntity
import com.simplesubscriptionmanager.data.CategoryEntity
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.SummaryPeriod
import com.simplesubscriptionmanager.domain.summarizeCategories
import kotlinx.coroutines.runBlocking
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class UiUxDesignTest {
    @get:Rule(order = 0)
    val presetSyncIsolation = PresetSyncIsolationRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearSubscriptions() = runBlocking {
        AppDatabase.getInstance(ApplicationProvider.getApplicationContext<Context>())
            .openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        composeRule.waitForIdle()
    }

    private fun insert(subscription: Subscription) = runBlocking {
        val database = AppDatabase.getInstance(ApplicationProvider.getApplicationContext<Context>())
        val categoryId = subscription.categoryName?.let { name ->
            database.categoryDao().findByName(name)?.id ?: UUID.nameUUIDFromBytes(name.toByteArray()).toString().also { id ->
                database.categoryDao().insert(CategoryEntity(id, name, "#42A5F5"))
            }
        }
        database.subscriptionDao().insert(subscription.copy(categoryId = categoryId).toEntity(now = 1_000, createdAt = 1_000))
    }

    // テスト仕様ID: 00113
    @Test
    fun summaryCategoryRowOpensDetailAndSubscriptionSelectionToggles() {
        val category = Category("動画", "#EF5350", "video")
        val netflix = Subscription("Netflix", BillingCycle.MONTHLY, 1_490, Currency.JPY, categoryName = category.name, categoryId = category.id, id = "netflix")
        val youtube = Subscription("YouTube", BillingCycle.MONTHLY, 1_280, Currency.JPY, categoryName = category.name, categoryId = category.id, id = "youtube")
        showSummary(listOf(netflix, youtube), listOf(category))

        composeRule.onNodeWithTag("summary_row_video").performClick()
        composeRule.onNodeWithText("動画").assertIsDisplayed()
        composeRule.onNodeWithTag("summary_row_netflix").performClick()
        composeRule.onNodeWithContentDescription("Netflix、1,490円").assertIsDisplayed()

        composeRule.onNodeWithTag("summary_row_netflix").performClick()
        composeRule.onNodeWithContentDescription("月額合計、2,770円").assertIsDisplayed()
    }

    // テスト仕様ID: 00117
    @Test
    fun summaryShowsNoActiveStateSeparatelyFromZeroAmount() {
        val inactive = Subscription("休止中", BillingCycle.MONTHLY, 500, Currency.JPY, status = Status.INACTIVE, id = "inactive")
        showSummary(listOf(inactive))
        composeRule.onNodeWithText("集計対象のサブスクリプションがありません").assertIsDisplayed()

        val free = Subscription("無料", BillingCycle.MONTHLY, 0, Currency.JPY, id = "free")
        showSummary(listOf(free))
        composeRule.onNodeWithTag("summary_donut").assertIsDisplayed()
        composeRule.onNodeWithTag("summary_row___uncategorized__").performClick()
        composeRule.onNodeWithTag("summary_row_free").performClick()
        composeRule.onNodeWithContentDescription("無料、0円").assertIsDisplayed()
    }

    private fun showSummary(
        subscriptions: List<Subscription>,
        categories: List<Category> = emptyList(),
    ) {
        val monthly = summarizeCategories(subscriptions, 160, SummaryPeriod.MONTHLY, categories)
        val annual = summarizeCategories(subscriptions, 160, SummaryPeriod.ANNUAL, categories)
        composeRule.activity.setContent {
            SubscriptionManagerTheme {
                SummaryScreen(
                    state = com.simplesubscriptionmanager.ui.MainUiState(
                        subscriptions = subscriptions,
                        categories = categories,
                        subscriptionsLoaded = true,
                        categoriesLoaded = true,
                        monthlySummary = monthly,
                        annualSummary = annual,
                    ),
                    onAdd = {},
                )
            }
        }
    }

    // テスト仕様ID: 00121
    @Test
    fun summarySeparatesLoadingFromUnregisteredState() {
        composeRule.activity.setContent {
            SubscriptionManagerTheme {
                SummaryScreen(
                    state = com.simplesubscriptionmanager.ui.MainUiState(subscriptionsLoaded = false),
                    onAdd = {},
                )
            }
        }
        composeRule.onNodeWithTag("summary_loading").assertIsDisplayed()
        composeRule.onAllNodesWithTag("empty_add_subscription").assertCountEquals(0)

        composeRule.activity.setContent {
            SubscriptionManagerTheme {
                SummaryScreen(
                    state = com.simplesubscriptionmanager.ui.MainUiState(subscriptionsLoaded = true),
                    onAdd = {},
                )
            }
        }
        composeRule.onNodeWithTag("summary_fab").assertIsDisplayed()
        composeRule.onAllNodesWithTag("empty_add_subscription").assertCountEquals(0)
        composeRule.onAllNodesWithTag("summary_loading").assertCountEquals(0)
    }

    // テスト仕様ID: 00124
    @Test
    fun invalidAmountPublishesAnErrorLiveRegion() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("amount").performTextInput("abc")
        val semantics = composeRule.onNodeWithTag("amount").fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, semantics[SemanticsProperties.LiveRegion])
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
    }

    // テスト仕様ID: 00133
    @Test
    fun longServiceNameIsEllipsizedVisuallyButRetainedForTalkBack() {
        val id = "550e8400-e29b-41d4-a716-446655440211"
        val fullName = "非常に長いサービス名称".repeat(8)
        insert(Subscription(fullName, BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("subscription_card_$id").fetchSemanticsNodes().isNotEmpty()
        }
        val rowSemantics = composeRule.onNodeWithTag("subscription_card_$id").fetchSemanticsNode().config
        assertTrue(rowSemantics[SemanticsProperties.ContentDescription].joinToString().contains(fullName))
    }

    // テスト仕様ID: 00134
    @Test
    fun longCategoryKeepsAmountVisibleAsThePrimaryValue() {
        val id = "550e8400-e29b-41d4-a716-446655440212"
        val longCategory = "カテゴリ".repeat(25)
        insert(Subscription("長カテゴリサービス", BillingCycle.MONTHLY, 1000, Currency.JPY, categoryName = longCategory, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("subscription_card_$id").fetchSemanticsNodes().isNotEmpty()
        }
        val row = composeRule.onNodeWithTag("subscription_card_$id").fetchSemanticsNode().boundsInRoot
        val category = composeRule.onNodeWithTag("subscription_meta_$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val amount = composeRule.onNodeWithTag("subscription_amount_$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(amount.width > 0f)
        assertTrue(amount.right <= row.right)
        assertTrue(category.right <= amount.left)
    }

}
