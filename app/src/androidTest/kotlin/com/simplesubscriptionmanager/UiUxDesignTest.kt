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

    @Test
    fun summaryCenterTapSwitchesTheWholePeriod() {
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onAllNodesWithText("有効な登録のみ").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("月額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithText("0円/月", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("summary_total_amount").performClick()
        composeRule.onNodeWithContentDescription("年額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithText("0円/年", useUnmergedTree = true).assertIsDisplayed()
    }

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

    @Test
    fun summaryBackLeavesCategoryEvenWhenSubscriptionIsSelected() {
        val category = Category("動画", "#EF5350", "video")
        val subscription = Subscription("Netflix", BillingCycle.MONTHLY, 1_490, Currency.JPY, categoryName = category.name, categoryId = category.id, id = "netflix")
        showSummary(listOf(subscription), listOf(category))

        composeRule.onNodeWithTag("summary_row_video").performClick()
        composeRule.onNodeWithTag("summary_row_netflix").performClick()
        composeRule.onNodeWithTag("summary_back").performClick()
        composeRule.onNodeWithText("サマリー").assertIsDisplayed()
        composeRule.onAllNodesWithTag("summary_back").assertCountEquals(0)
    }

    @Test
    fun systemBackLeavesCategoryEvenWhenSubscriptionIsSelected() {
        val category = Category("動画", "#EF5350", "video")
        val subscription = Subscription("Netflix", BillingCycle.MONTHLY, 1_490, Currency.JPY, categoryName = category.name, categoryId = category.id, id = "netflix")
        showSummary(listOf(subscription), listOf(category))

        composeRule.onNodeWithTag("summary_row_video").performClick()
        composeRule.onNodeWithTag("summary_row_netflix").performClick()
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("サマリー").assertIsDisplayed()
        composeRule.onAllNodesWithTag("summary_back").assertCountEquals(0)
    }

    @Test
    fun summaryEighthSubscriptionSelectsOtherAggregate() {
        val category = Category("ツール", "#42A5F5", "tools")
        val subscriptions = (1..9).map { rank ->
            Subscription("サービス$rank", BillingCycle.MONTHLY, (10 - rank).toLong() * 100, Currency.JPY, categoryName = category.name, categoryId = category.id, id = "service-$rank")
        }
        showSummary(subscriptions, listOf(category))

        composeRule.onNodeWithTag("summary_row_tools").performClick()
        composeRule.onNodeWithTag("summary_row_service-8").performClick()
        composeRule.onNodeWithContentDescription("その他、300円").assertIsDisplayed()
        composeRule.onNodeWithTag("summary_row_service-9").performClick()
        composeRule.onNodeWithContentDescription("月額合計、4,500円").assertIsDisplayed()
    }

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

    @Test
    fun emptySummaryUsesTheStandardFloatingActionWithoutInlineButton() {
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
    }

    @Test
    fun listUsesFilterChipAndIndependentSearchField() {
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("search_service").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("無効も表示").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithContentDescription("無効も表示").assertIsSelected()
    }

    @Test
    fun settingsIsOnlyReachableFromTopLevelNavigationBar() {
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onAllNodesWithContentDescription("設定").assertCountEquals(1)
        composeRule.onAllNodesWithText("設定").assertCountEquals(1)
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
    }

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

    @Test
    fun lightAndDarkColorSchemesUseTheDocumentedRoles() {
        var observedLight = Color.Unspecified
        var observedBackground = Color.Unspecified
        composeRule.activity.setContent {
            SubscriptionManagerTheme(darkTheme = false) {
                val primary = MaterialTheme.colorScheme.primary
                val background = MaterialTheme.colorScheme.background
                SideEffect {
                    observedLight = primary
                    observedBackground = background
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(AppLightColorScheme.primary, observedLight)
        assertEquals(Color(0xFF007A5A), observedLight)
        assertEquals(Color(0xFFF8FAFB), observedBackground)

        var observedDark = Color.Unspecified
        composeRule.activity.setContent {
            SubscriptionManagerTheme(darkTheme = true) {
                val primary = MaterialTheme.colorScheme.primary
                SideEffect { observedDark = primary }
            }
        }
        composeRule.waitForIdle()
        assertEquals(AppDarkColorScheme.primary, observedDark)
        assertTrue(observedLight != observedDark)
    }

    @Test
    fun subscriptionAmountIsReadableAndRowFocusOrderIsExplicit() {
        val id = "550e8400-e29b-41d4-a716-446655440210"
        insert(Subscription("読み上げサービス", BillingCycle.MONTHLY, 1200, Currency.JPY, categoryName = "動画", id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        val row = composeRule.onNodeWithTag("subscription_card_$id")
        composeRule.onNodeWithTag("subscription_avatar_$id", useUnmergedTree = true).assertIsDisplayed()
        val semantics = row.fetchSemanticsNode().config
        val description = semantics[SemanticsProperties.ContentDescription].joinToString()
        assertTrue(description.startsWith("読み上げサービス"))
        assertTrue(description.contains("1,200円/月"))
        assertEquals(Role.Button, semantics[SemanticsProperties.Role])
    }

    @Test
    fun invalidAmountPublishesAnErrorLiveRegion() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("amount").performTextInput("abc")
        val semantics = composeRule.onNodeWithTag("amount").fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, semantics[SemanticsProperties.LiveRegion])
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
    }

    @Test
    fun editFormUsesExternalLabelsTogglesCurrencySuffixesAndFixedSaveAction() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        val maximumButtonBottomGapPx = 16 * composeRule.activity.resources.displayMetrics.density
        composeRule.onNodeWithText("サービス名").assertIsDisplayed()
        composeRule.onNodeWithText("通貨").assertIsDisplayed()
        composeRule.onNodeWithText("支払周期").assertIsDisplayed()
        composeRule.onNodeWithText("費用").assertIsDisplayed()
        composeRule.onNodeWithText("カテゴリ名（任意）").assertIsDisplayed()
        composeRule.onNodeWithTag("currency_jpy").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").assertIsDisplayed()
        composeRule.onNodeWithTag("cycle_monthly").assertIsSelected()
        composeRule.onNodeWithText("￥").assertIsDisplayed()
        composeRule.onNodeWithText("/月").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").assertIsDisplayed()
        composeRule.onAllNodesWithTag("tab_list").assertCountEquals(0)
        assertEquals("rounded", composeRule.onNodeWithTag("service_name").fetchSemanticsNode().config[UiDesignSemantics.Shape])
        assertEquals("rounded", composeRule.onNodeWithTag("amount").fetchSemanticsNode().config[UiDesignSemantics.Shape])
        assertEquals("surface", composeRule.onNodeWithTag("service_name").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        assertEquals("surface", composeRule.onNodeWithTag("amount").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        assertEquals("background", composeRule.onNodeWithTag("edit_top_bar").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        assertEquals("background", composeRule.onNodeWithTag("edit_save_footer").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        assertEquals("background", composeRule.onNodeWithTag("app_scaffold").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        val footerBottom = composeRule.onNodeWithTag("edit_save_footer").fetchSemanticsNode().boundsInRoot.bottom
        val buttonBottom = composeRule.onNodeWithTag("save_subscription").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("save button bottom gap=${footerBottom - buttonBottom}px", footerBottom - buttonBottom <= maximumButtonBottomGapPx)
        composeRule.onAllNodesWithText("キャンセル").assertCountEquals(0)
    }

    @Test
    fun openingRegistrationRemovesTheSourceFabWithoutAnIntermediateRelayout() {
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("list_fab").performClick()
        composeRule.onAllNodesWithTag("list_fab").assertCountEquals(0)
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
    }

    @Test
    fun currentCurrencyAndCycleChoicesToggleImmediatelyWithAccessibleRectangles() {
        var minimumTouchTargetPx = 0f
        composeRule.activity.setContent {
            val density = LocalDensity.current
            SideEffect { minimumTouchTargetPx = with(density) { 48.dp.toPx() } }
            SubscriptionManagerTheme {
                EditScreen(
                    existing = null,
                    categories = emptyList(),
                    presetSelection = null,
                    onSave = { _, _ -> Result.success(Unit) },
                    onSaveSuccess = {},
                    onPreset = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        val initialCurrency = composeRule.onNodeWithTag("currency_jpy")
        val currencySemantics = initialCurrency.fetchSemanticsNode()
        assertEquals(Role.RadioButton, currencySemantics.config[SemanticsProperties.Role])
        assertEquals("rectangle", currencySemantics.config[UiDesignSemantics.Shape])
        assertTrue(initialCurrency.fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        assertTrue(composeRule.onNodeWithTag("currency_usd").fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        assertTrue(composeRule.onNodeWithTag("cycle_monthly").fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        assertTrue(composeRule.onNodeWithTag("cycle_annual").fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        initialCurrency.assertIsSelected()
        assertTrue(initialCurrency.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString().contains("選択中"))
        assertTrue(composeRule.onNodeWithTag("currency_usd").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString().contains("未選択"))
        initialCurrency.performClick()
        val usd = composeRule.onNodeWithTag("currency_usd")
        usd.assertIsSelected()
        assertTrue(usd.fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        composeRule.onNodeWithTag("currency_jpy").assertIsNotSelected()
        assertTrue(usd.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString().contains("USD、選択中"))

        val cycle = composeRule.onNodeWithTag("cycle_monthly")
        val cycleSemantics = cycle.fetchSemanticsNode()
        assertEquals(Role.RadioButton, cycleSemantics.config[SemanticsProperties.Role])
        assertTrue(cycleSemantics.boundsInRoot.height >= minimumTouchTargetPx)
        cycle.assertIsSelected().performClick()
        val annual = composeRule.onNodeWithTag("cycle_annual")
        annual.assertIsSelected()
        assertTrue(annual.fetchSemanticsNode().boundsInRoot.height >= minimumTouchTargetPx)
        composeRule.onNodeWithTag("cycle_monthly").assertIsNotSelected()
    }

    @Test
    fun listAndPresetSearchUseAppBackgroundAndListFabIsCircular() {
        composeRule.onNodeWithTag("tab_list").performClick()
        val serviceSearch = composeRule.onNodeWithTag("search_service").fetchSemanticsNode().config
        assertEquals("background", serviceSearch[UiDesignSemantics.ContainerColorRole])
        assertEquals("rounded", serviceSearch[UiDesignSemantics.Shape])
        assertEquals("background", composeRule.onNodeWithTag("list_top_bar").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
        assertEquals("circle", composeRule.onNodeWithTag("list_fab").fetchSemanticsNode().config[UiDesignSemantics.Shape])

        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithTag("summary_fab").performClick()
        composeRule.onNodeWithTag("preset_search_button").performClick()
        val presetSearch = composeRule.onNodeWithTag("preset_search_field").fetchSemanticsNode().config
        assertEquals("background", presetSearch[UiDesignSemantics.ContainerColorRole])
    }

    @Test
    fun listAndSummaryFabsAreCircularAndSitDirectlyAboveBottomNavigation() {
        val id = "550e8400-e29b-41d4-a716-446655440299"
        insert(Subscription("FAB確認", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("subscription_card_$id").fetchSemanticsNodes().isNotEmpty() }
        val listFab = composeRule.onNodeWithTag("list_fab").fetchSemanticsNode()
        val listTabTop = composeRule.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot.top
        assertEquals("circle", listFab.config[UiDesignSemantics.Shape])
        assertEquals(8, listFab.config[UiDesignSemantics.VerticalOffsetDp])
        assertTrue(listFab.boundsInRoot.bottom <= listTabTop)

        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("summary_fab").fetchSemanticsNodes().isNotEmpty() }
        val summaryFab = composeRule.onNodeWithTag("summary_fab").fetchSemanticsNode()
        val summaryTabTop = composeRule.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot.top
        assertEquals("circle", summaryFab.config[UiDesignSemantics.Shape])
        assertEquals(8, summaryFab.config[UiDesignSemantics.VerticalOffsetDp])
        assertTrue(summaryFab.boundsInRoot.bottom <= summaryTabTop)
    }

    @Test
    fun listCardsAndSettingsInputShareTheRegistrationFieldCornerRadius() {
        val id = "550e8400-e29b-41d4-a716-446655440297"
        insert(Subscription("角丸確認", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("subscription_card_$id").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("rounded", composeRule.onNodeWithTag("subscription_card_$id").fetchSemanticsNode().config[UiDesignSemantics.Shape])

        composeRule.onNodeWithTag("tab_settings").performClick()
        assertEquals("rounded", composeRule.onNodeWithTag("exchange_rate_input").fetchSemanticsNode().config[UiDesignSemantics.Shape])
        assertEquals("background", composeRule.onNodeWithTag("settings_top_bar").fetchSemanticsNode().config[UiDesignSemantics.ContainerColorRole])
    }

    @Test
    fun uncategorizedSubscriptionUsesTheNeutralAvatarRole() {
        val id = "550e8400-e29b-41d4-a716-446655440298"
        insert(Subscription("カテゴリなし", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("subscription_avatar_$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val avatar = composeRule.onNodeWithTag("subscription_avatar_$id", useUnmergedTree = true).fetchSemanticsNode().config
        assertEquals("uncategorized-neutral", avatar[UiDesignSemantics.AvatarColorRole])
    }

    @Test
    fun summaryHasOneHeadingAndReadsTotalAsLabelScopeAndValue() {
        showSummary(listOf(Subscription("合計対象", BillingCycle.MONTHLY, 1_200, Currency.JPY, id = "summary-total")))
        composeRule.onAllNodesWithText("サマリー").assertCountEquals(1)
        val totalSemantics = composeRule.onNodeWithTag("summary_total_amount").fetchSemanticsNode().config
        assertEquals("月額合計、1,200円", totalSemantics[SemanticsProperties.ContentDescription].joinToString())
    }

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

    @Test
    fun exchangeRateUsesExplicitUsdToJpyStructure() {
        composeRule.onNodeWithTag("tab_settings").performClick()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.assertIsDisplayed()
        val semantics = input.fetchSemanticsNode().config
        val description = semantics[SemanticsProperties.ContentDescription].joinToString()
        assertEquals("為替（1USDあたり）、円換算レート", description)
        assertFalse(description.contains("160"))
        assertEquals("160", semantics[SemanticsProperties.EditableText].text)
        composeRule.onNodeWithContentDescription("為替（1USDあたり）、円換算レート").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("為替（1USDあたり）、円換算レート").assertCountEquals(1)
        composeRule.onAllNodesWithText("1 USD =").assertCountEquals(0)
        composeRule.onAllNodesWithText("JPY").assertCountEquals(0)
    }
}
