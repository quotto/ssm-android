package com.simplesubscriptionmanager

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.data.CategoryEntity
import com.simplesubscriptionmanager.data.toEntity
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicInteger
import java.util.UUID
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class MainActivityTest {
    @get:Rule(order = 0)
    val presetSyncIsolation = PresetSyncIsolationRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()
    private val database = AppDatabase.getInstance(ApplicationProvider.getApplicationContext<Context>())

    @Before
    fun clearSubscriptions() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        composeRule.waitForIdle()
    }

    @After
    fun restoreData() = runBlocking {
        PreferencesRepository(ApplicationProvider.getApplicationContext<Context>()).setExchangeRate(160)
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
    }

    private fun insert(subscription: Subscription) = runBlocking {
        val categoryId = subscription.categoryName?.let { name ->
            database.categoryDao().findByName(name)?.id ?: UUID.nameUUIDFromBytes(name.toByteArray()).toString().also { id ->
                database.categoryDao().insert(CategoryEntity(id, name, "#42A5F5"))
            }
        }
        database.subscriptionDao().insert(subscription.copy(categoryId = categoryId).toEntity(now = 1_000, createdAt = 1_000))
    }

    private fun hideSoftwareKeyboard() {
        composeRule.activity.runOnUiThread {
            val inputMethodManager = composeRule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            inputMethodManager.hideSoftInputFromWindow(composeRule.activity.window.decorView.windowToken, 0)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `list is the initial destination and top level tabs navigate`() {
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("list_heading").assertTextEquals("一覧")
        composeRule.onNodeWithTag("tab_list").assertIsSelected()
        composeRule.onNodeWithTag("tab_summary").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_category").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_sharing").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_settings").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_category").performClick()
        composeRule.onNodeWithTag("category_add").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_category").assertIsSelected()
        composeRule.onNodeWithTag("tab_sharing").performClick()
        composeRule.onNodeWithTag("tab_sharing").assertIsSelected()
        composeRule.onNodeWithTag("sharing_start_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("sharing_consent_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("sharing_start_button").assertIsEnabled()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsSelected()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").assertIsSelected()
        composeRule.onNodeWithTag("tab_summary").assertIsNotSelected()
    }

    @Test
    fun `summary shows empty total and list has search and inactive toggle`() {
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithContentDescription("月額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("サービス名を検索").assertIsDisplayed()
        composeRule.onNodeWithText("無効も表示").assertIsDisplayed()
        composeRule.onNodeWithText("サブスクリプションはありません").assertIsDisplayed()
        composeRule.onAllNodesWithTag("list_empty_unregistered").assertCountEquals(0)
        composeRule.onAllNodesWithText("最初の登録を追加").assertCountEquals(0)
    }

    @Test
    fun `summary switches period and opens settings and add flow`() {
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithContentDescription("月額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithTag("summary_total_amount").performClick()
        composeRule.onNodeWithContentDescription("年額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithText("為替（1USDあたり）").assertIsDisplayed()
    }

    @Test
    fun `list initially shows active only and toggle reveals inactive`() {
        insert(Subscription("有効サービス", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440001"))
        insert(Subscription("無効サービス", BillingCycle.MONTHLY, 100, Currency.JPY, status = Status.INACTIVE, id = "550e8400-e29b-41d4-a716-446655440002"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("有効サービス").assertIsDisplayed()
        composeRule.onAllNodesWithText("無効サービス").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithText("無効サービス").assertIsDisplayed()
        composeRule.onNodeWithText("無効").assertIsDisplayed()
    }

    @Test
    fun `settings tab uses a settings icon and delete affordance is hidden until swiping`() {
        composeRule.onAllNodesWithContentDescription("設定").assertCountEquals(1)

        val id = "550e8400-e29b-41d4-a716-446655440002"
        insert(Subscription("スワイプ表示対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onAllNodesWithTag("subscription_dismiss_background_$id").assertCountEquals(0)

        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(80f, 0f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subscription_dismiss_background_$id").assertIsDisplayed()
        composeRule.onNodeWithText("削除").assertIsDisplayed()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { up() }
    }

    @Test
    fun `talkback delete action opens the same confirmation dialog`() {
        val id = "550e8400-e29b-41d4-a716-446655440003"
        insert(Subscription("アクセシビリティ削除", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        val row = composeRule.onNodeWithTag("subscription_card_$id")
        val deleteAction = row.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "削除" }
        assertTrue(deleteAction.action())
        composeRule.onNodeWithTag("delete_title").assertTextEquals("アクセシビリティ削除")
        composeRule.onNodeWithTag("delete_cancel").performClick()
    }

    @Test
    fun `list search matches service name partially without case`() {
        insert(Subscription("Netflix", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440003"))
        insert(Subscription("YouTube", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440004"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("search_service").performTextInput("tube")
        composeRule.onNodeWithText("YouTube").assertIsDisplayed()
        composeRule.onAllNodesWithText("Netflix").assertCountEquals(0)
    }

    @Test
    fun `list category filter supports multiple categories uncategorized and all reset`() {
        insert(Subscription("動画対象", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "動画", id = "550e8400-e29b-41d4-a716-446655440010"))
        insert(Subscription("音楽対象", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "音楽", id = "550e8400-e29b-41d4-a716-446655440011"))
        insert(Subscription("未分類対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440012"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("category_filter_toggle").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        val videoId = runBlocking { database.categoryDao().findByName("動画")!!.id }
        val musicId = runBlocking { database.categoryDao().findByName("音楽")!!.id }
        composeRule.onNodeWithTag("category_filter_option_$videoId").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_filter_option_$musicId").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithText("動画対象").assertIsDisplayed()
        composeRule.onNodeWithText("音楽対象").assertIsDisplayed()
        composeRule.onAllNodesWithText("未分類対象").assertCountEquals(0)
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithTag("category_filter_uncategorized").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithText("未分類対象").assertIsDisplayed()
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithTag("category_filter_all").performClick()
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithText("動画対象").assertIsDisplayed()
        composeRule.onNodeWithText("音楽対象").assertIsDisplayed()
        composeRule.onNodeWithText("未分類対象").assertIsDisplayed()
    }

    @Test
    fun `category filter selection and expansion survive activity recreation`() {
        insert(Subscription("復元対象", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "復元カテゴリ", id = "550e8400-e29b-41d4-a716-446655440013"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("category_filter_toggle").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        val categoryId = runBlocking { database.categoryDao().findByName("復元カテゴリ")!!.id }
        composeRule.onNodeWithTag("category_filter_option_$categoryId").performScrollTo().performClick()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_filter_toggle").assertIsSelected()
        composeRule.onNodeWithTag("category_filter_toggle").assertTextContains("カテゴリ（1）")
        composeRule.onNodeWithTag("category_filter_option_$categoryId").assertIsSelected()
    }

    @Test
    fun `period and list filters survive activity recreation`() {
        insert(Subscription("保存対象", BillingCycle.MONTHLY, 100, Currency.JPY, status = Status.INACTIVE, id = "550e8400-e29b-41d4-a716-446655440005"))
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithTag("summary_total_amount").performClick()
        composeRule.onNodeWithContentDescription("年額合計、0円").assertIsDisplayed()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("年額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("search_service").performTextInput("保存")
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_service").assertTextContains("保存")
        composeRule.onNodeWithContentDescription("無効も表示").assertIsSelected()
    }

    @Test
    fun `summary period and selected category survive a tab round trip`() {
        insert(Subscription("動画サービス", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "動画", id = "550e8400-e29b-41d4-a716-446655440051"))
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("summary_row_${UUID.nameUUIDFromBytes("動画".toByteArray())}").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("summary_row_${UUID.nameUUIDFromBytes("動画".toByteArray())}").performClick()
        composeRule.onNodeWithTag("summary_total_amount").performClick()
        composeRule.onNodeWithContentDescription("年額合計、1,200円").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("tab_summary").performClick()

        composeRule.onNodeWithTag("summary_heading").assertTextEquals("動画")
        composeRule.onNodeWithContentDescription("年額合計、1,200円").assertIsDisplayed()
    }

    @Test
    fun `summary displays capped total and cards display monthly pricing`() {
        runBlocking { PreferencesRepository(ApplicationProvider.getApplicationContext<Context>()).setExchangeRate(Long.MAX_VALUE) }
        insert(Subscription("最大額", BillingCycle.MONTHLY, 100_000_000, Currency.USD, id = "550e8400-e29b-41d4-a716-446655440006"))
        insert(Subscription("年額サービス", BillingCycle.ANNUAL, 1_000, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440007"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithContentDescription("月額合計、1000000000000+").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("9,223,372,036,854,775,807,000,000円/月").assertIsDisplayed()
        composeRule.onNodeWithText("1,000円/年").assertIsDisplayed()
    }

    @Test
    fun `right swipe opens cancellable confirmation and explicit confirmation removes row`() {
        val id = "550e8400-e29b-41d4-a716-446655440099"
        insert(Subscription("削除対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_title").assertTextEquals("削除対象")
        composeRule.onNodeWithText("完全に削除され、復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_cancel").performClick()
        composeRule.onNodeWithText("削除対象").assertIsDisplayed()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("削除対象").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("削除しました").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("削除しました").assertIsDisplayed()
    }

    @Test
    fun `delete waits for persistence and suppresses duplicate confirmation`() {
        val id = "550e8400-e29b-41d4-a716-446655440100"
        insert(Subscription("削除待機対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val deleteStarted = CompletableDeferred<Unit>()
        val releaseDelete = CompletableDeferred<Result<Unit>>()
        val deleteCalls = AtomicInteger()
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                deleteSubscription = { subscription ->
                    deleteCalls.incrementAndGet()
                    deleteStarted.complete(Unit)
                    val releaseResult = releaseDelete.await()
                    if (releaseResult.isFailure) {
                        releaseResult
                    } else {
                        runCatching { repository.delete(subscription) }
                    }
                },
            )
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) { deleteStarted.isCompleted }
        composeRule.onNodeWithTag("delete_confirm").assertIsNotEnabled()
        runCatching { composeRule.onNodeWithTag("delete_confirm").performClick() }
        assertEquals(1, deleteCalls.get())
        releaseDelete.complete(Result.success(Unit))
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("削除待機対象").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun `delete failure shows fixed message and keeps the old row`() {
        val id = "550e8400-e29b-41d4-a716-446655440101"
        insert(Subscription("削除失敗対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                deleteSubscription = { Result.failure(IllegalStateException("SQLite internal detail")) },
            )
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.onNodeWithTag("delete_error").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_title").assertIsDisplayed()
        composeRule.onAllNodesWithText("SQLite internal detail").assertCountEquals(0)
    }

    @Test
    fun `delete can be retried after activity recreation cancels the pending operation`() {
        val id = "550e8400-e29b-41d4-a716-446655440103"
        val subscription = Subscription("再試行削除", BillingCycle.MONTHLY, 100, Currency.JPY, id = id)
        insert(subscription)
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val deleteStarted = CompletableDeferred<Unit>()
        val pendingDelete = CompletableDeferred<Result<Unit>>()
        val deleteCalls = AtomicInteger()
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        val delete: suspend (Subscription) -> Result<Unit> = { value ->
            if (deleteCalls.incrementAndGet() == 1) {
                deleteStarted.complete(Unit)
                pendingDelete.await()
            } else {
                runCatching { repository.delete(value) }
            }
        }
        composeRule.activity.setContent {
            SubscriptionManagerApp(viewModel = testViewModel, deleteSubscription = delete)
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) { deleteStarted.isCompleted }

        composeRule.activityRule.scenario.recreate()
        pendingDelete.cancel()
        composeRule.activity.setContent {
            SubscriptionManagerApp(viewModel = testViewModel, deleteSubscription = delete)
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("再試行削除").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(2, deleteCalls.get())
    }

    @Test
    fun `right swipe opens delete confirmation with cancel focused`() {
        val id = "550e8400-e29b-41d4-a716-446655440098"
        insert(Subscription("スワイプ対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performTouchInput { swipeRight() }
        composeRule.onNodeWithTag("delete_title").assertIsDisplayed()
        composeRule.onNodeWithText("完全に削除され、復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_cancel").assertIsFocused()
        composeRule.onNodeWithTag("delete_cancel").performClick()
        composeRule.onNodeWithText("スワイプ対象").assertIsDisplayed()
    }

    @Test
    fun `new registration validates fields and saves then returns to summary`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").performTextInput("入力")
        composeRule.onNodeWithTag("amount").performTextInput("abc")
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
        composeRule.onAllNodesWithText("有効").assertCountEquals(0)
        composeRule.onAllNodesWithText("無効").assertCountEquals(0)

        composeRule.onNodeWithTag("service_name").performTextClearance()
        composeRule.onNodeWithTag("service_name").performTextInput("新しいサービス")
        composeRule.onNodeWithTag("amount").performTextClearance()
        composeRule.onNodeWithTag("amount").performTextInput("100")
        hideSoftwareKeyboard()
        composeRule.onNodeWithTag("cycle_monthly").assertIsSelected()
        composeRule.onNodeWithTag("cycle_annual").performClick()
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
        composeRule.onAllNodesWithText("保存しました").assertCountEquals(0)
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("新しいサービス、16,000円/年、編集可能").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("新しいサービス、16,000円/年、編集可能").assertIsDisplayed()
        composeRule.onNodeWithText("16,000円/年").assertIsDisplayed()
    }

    @Test
    fun `edit form hides supporting text until an input error exists`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onAllNodesWithText("必須、100文字以内").assertCountEquals(0)
        composeRule.onAllNodesWithText("0円以上、1億円以下の整数").assertCountEquals(0)
        composeRule.onAllNodesWithText("任意、100文字以内").assertCountEquals(0)
        composeRule.onNodeWithTag("amount").performTextInput("abc")
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
    }

    @Test
    fun `preset operation is inside the trailing edge of the service name field`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        val presetBounds = composeRule.onNodeWithTag("preset_search_button").fetchSemanticsNode().boundsInRoot
        val serviceBounds = composeRule.onNodeWithTag("service_name").fetchSemanticsNode().boundsInRoot
        assertTrue(presetBounds.left >= serviceBounds.center.x)
        assertTrue(presetBounds.right <= serviceBounds.right)
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
        composeRule.onNodeWithContentDescription("戻る").performClick()
    }

    @Test
    fun `currency choices are single selectable segmented semantics`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("currency_jpy").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").assertIsNotSelected()
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
    }

    @Test
    fun `USD fractional input remains invalid when currency switches to JPY`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("小数ドル")
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("amount").performTextInput("12.34")

        composeRule.onNodeWithTag("currency_jpy").performClick()

        composeRule.onNodeWithTag("amount").assertTextContains("12.34")
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").assertIsNotEnabled()
    }

    @Test
    fun `USD input accepts the server limit and rejects one cent above it`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("上限のドル登録")
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("amount").performTextInput("1000000.01")

        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").assertIsNotEnabled()

        composeRule.onNodeWithTag("amount").performTextClearance()
        composeRule.onNodeWithTag("amount").performTextInput("1000000.00")
        composeRule.onNodeWithTag("save_subscription").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
    }

    @Test
    fun `preset button opens placeholder after selecting a category from the dropdown`() {
        insert(Subscription("既存", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "仕事", id = "550e8400-e29b-41d4-a716-446655440010"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("既存").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithText("仕事").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("preset_search_button").performScrollTo().performClick()
        composeRule.onNodeWithText("プリセット検索").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
    }

    @Test
    fun `bottom navigation is shown only on top level destinations`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onAllNodesWithTag("tab_list").assertCountEquals(0)
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onAllNodesWithTag("tab_list").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onAllNodesWithTag("tab_list").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onNodeWithTag("tab_list").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithText("一覧").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("設定").assertIsDisplayed()
    }

    @Test
    fun `deleted edit target is not treated as a new registration`() {
        val id = "550e8400-e29b-41d4-a716-446655440096"
        insert(Subscription("対象なし", BillingCycle.MONTHLY, 200, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performClick()
        runBlocking {
            database.subscriptionDao().delete(
                Subscription("対象なし", BillingCycle.MONTHLY, 200, Currency.JPY, id = id).toEntity(),
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("対象の登録が見つかりません").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("対象の登録が見つかりません").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("保存").assertCountEquals(0)
    }

    @Test
    fun `repository save failure keeps the form and shows an error`() {
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                saveSubscription = { Result.failure(IllegalStateException("保存できません")) },
            )
        }
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("保存失敗")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithText("保存に失敗しました。もう一度お試しください。").assertIsDisplayed()
        composeRule.onNodeWithText("保存できません").assertDoesNotExist()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertTextContains("保存失敗")
        composeRule.onNodeWithTag("amount").assertTextContains("100")
    }

    @Test
    fun `edit save failure shows fixed message without persistence detail`() {
        val id = "550e8400-e29b-41d4-a716-446655440102"
        insert(Subscription("変更保存失敗", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                saveSubscription = { Result.failure(IllegalStateException("SQLite internal detail")) },
            )
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performClick()
        composeRule.onNodeWithTag("amount").performTextInput("1")
        hideSoftwareKeyboard()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithText("保存に失敗しました。もう一度お試しください。").assertIsDisplayed()
        val errorSemantics = composeRule.onNodeWithTag("save_error").fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, errorSemantics[SemanticsProperties.LiveRegion])
        assertTrue(errorSemantics.contains(SemanticsProperties.Error))
        composeRule.onAllNodesWithText("SQLite internal detail").assertCountEquals(0)
        composeRule.onNodeWithTag("service_name").assertTextContains("変更保存失敗")
    }

    @Test
    fun `save can be retried after activity recreation cancels the pending operation`() {
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val saveStarted = CompletableDeferred<Unit>()
        val pendingSave = CompletableDeferred<Result<Unit>>()
        val saveCalls = AtomicInteger()
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        val save: suspend (Subscription) -> Result<Unit> = {
            if (saveCalls.incrementAndGet() == 1) {
                saveStarted.complete(Unit)
                pendingSave.await()
            } else {
                Result.success(Unit)
            }
        }
        composeRule.activity.setContent {
            SubscriptionManagerApp(viewModel = testViewModel, saveSubscription = save)
        }
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("再試行保存")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitUntil(5_000) { saveStarted.isCompleted }

        composeRule.activityRule.scenario.recreate()
        pendingSave.cancel()
        composeRule.activity.setContent {
            SubscriptionManagerApp(viewModel = testViewModel, saveSubscription = save)
        }
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("再試行保存")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitUntil(5_000) { saveCalls.get() == 2 }
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
    }

    @Test
    fun `editing starts with saved values and saved status`() {
        val id = "550e8400-e29b-41d4-a716-446655440097"
        insert(Subscription("編集対象", BillingCycle.MONTHLY, 200, Currency.JPY, status = Status.INACTIVE, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertTextContains("編集対象")
        composeRule.onNodeWithTag("amount").assertTextContains("200")
        composeRule.onNodeWithTag("status_toggle").assertIsOff()
        composeRule.onNodeWithTag("service_name").performTextInput("変更")
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onNodeWithText("編集対象").assertIsDisplayed()
        composeRule.onAllNodesWithText("編集対象変更").assertCountEquals(0)
    }

    @Test
    fun `editing a saved USD amount displays two fractional digits`() {
        val id = "550e8400-e29b-41d4-a716-446655440096"
        insert(Subscription("ドル編集", BillingCycle.MONTHLY, 1230, Currency.USD, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performClick()

        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
        composeRule.onNodeWithTag("amount").assertTextContains("12.30")
    }

    @Test
    fun `editing an active subscription as inactive updates the list status`() {
        val id = "550e8400-e29b-41d4-a716-446655440011"
        insert(Subscription("状態変更対象", BillingCycle.MONTHLY, 200, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("subscription_card_$id").performClick()
        composeRule.onNodeWithTag("status_toggle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("status_toggle").assertIsOff()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("保存しました").assertCountEquals(0)
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("無効も表示").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("状態変更対象").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithText("状態変更対象").assertIsDisplayed()
        composeRule.onNodeWithText("無効").assertIsDisplayed()
    }

    @Test
    fun `edit form values survive activity recreation`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("再生成保持サービス")
        composeRule.onNodeWithTag("amount").performTextInput("1200")
        hideSoftwareKeyboard()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("category_loading").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("category_create_new").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("動画配信").performScrollTo().performClick()
        assertEquals(
            listOf("カテゴリ、動画配信"),
            composeRule.onNodeWithTag("category_name").fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )
        composeRule.onNodeWithTag("cycle_annual").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("currency_usd").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertTextContains("再生成保持サービス")
        composeRule.onNodeWithTag("amount").assertTextContains("1200")
        composeRule.onNodeWithTag("category_name").performScrollTo()
        assertEquals(
            listOf("カテゴリ、動画配信"),
            composeRule.onNodeWithTag("category_name").fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
    }

    @Test
    fun `edit screen remains operable with large font scale`() {
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                SubscriptionManagerApp(viewModel = testViewModel)
            }
        }
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertIsDisplayed()
        val currency = composeRule.onNodeWithTag("currency_jpy").fetchSemanticsNode().boundsInRoot
        val cycle = composeRule.onNodeWithTag("cycle_monthly").fetchSemanticsNode().boundsInRoot
        assertTrue("200%文字サイズでは支払周期を通貨の下へ配置", cycle.top >= currency.bottom)
        composeRule.onNodeWithTag("amount").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").assertIsDisplayed()
        composeRule.onNodeWithText("保存").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("保存").assertCountEquals(0)
    }

    @Test
    fun `edit fields expose one external label with editable semantics and save is at least 48dp`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onAllNodesWithText("サービス名").assertCountEquals(1)
        composeRule.onAllNodesWithText("課金額").assertCountEquals(1)
        composeRule.onAllNodesWithText("カテゴリ").assertCountEquals(1)
        listOf("service_name" to "サービス名", "amount" to "課金額", "category_name" to "カテゴリ").forEach { (tag, label) ->
            val config = composeRule.onNodeWithTag(tag).fetchSemanticsNode().config
            assertEquals(label, config[SemanticsProperties.ContentDescription].joinToString())
            if (tag == "category_name") {
                assertFalse(config.contains(SemanticsProperties.EditableText))
            } else {
                assertTrue(config.contains(SemanticsProperties.EditableText))
            }
        }
        val saveHeight = composeRule.onNodeWithTag("save_subscription").fetchSemanticsNode().boundsInRoot.height
        val density = composeRule.activity.resources.displayMetrics.density
        assertTrue(saveHeight >= 48f * density)
    }

    @Test
    fun `edit hides bottom navigation and keeps save reachable after IME input`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performClick().assertIsFocused()
        composeRule.activity.runOnUiThread {
            composeRule.activity.window.insetsController?.show(WindowInsets.Type.ime())
        }
        composeRule.onNodeWithTag("service_name").performTextInput("IME操作")
        composeRule.waitUntil(10_000) {
            composeRule.activity.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        }
        composeRule.onNodeWithTag("amount").performTextInput("100")
        fun visibleImeBottom(): Int {
            val rootInsets = composeRule.activity.window.decorView.rootWindowInsets
            val imeInset = rootInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
            if (imeInset > 0) return composeRule.activity.window.decorView.height - imeInset
            val visibleFrame = Rect()
            composeRule.activity.window.decorView.getWindowVisibleDisplayFrame(visibleFrame)
            return visibleFrame.bottom
        }
        composeRule.waitUntil(10_000) {
            val rootInsets = composeRule.activity.window.decorView.rootWindowInsets
            val imeVisible = rootInsets?.isVisible(WindowInsets.Type.ime()) == true
            if (!imeVisible) return@waitUntil false
            val unobscuredBottom = visibleImeBottom()
            val saveBounds = composeRule.onNodeWithTag("save_subscription").fetchSemanticsNode().boundsInRoot
            saveBounds.bottom <= unobscuredBottom
        }
        val rootInsets = composeRule.activity.window.decorView.rootWindowInsets
        val imeVisible = rootInsets?.isVisible(WindowInsets.Type.ime()) == true
        val saveBounds = composeRule.onNodeWithTag("save_subscription").fetchSemanticsNode().boundsInRoot
        assertTrue("IME must be visible", imeVisible)
        assertTrue("save must remain above the visible IME area", saveBounds.bottom <= visibleImeBottom())
        composeRule.onNodeWithTag("save_subscription").assertIsDisplayed()
        composeRule.onAllNodesWithTag("tab_list").assertCountEquals(0)
    }

    @Test
    fun `currency selector remains to the left of amount at large font scale`() {
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                SubscriptionManagerApp(viewModel = testViewModel)
            }
        }
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("currency_jpy").assertIsSelected()
        val currencyBounds = composeRule.onNodeWithTag("currency_jpy").fetchSemanticsNode().boundsInRoot
        val cycleBounds = composeRule.onNodeWithTag("cycle_monthly").fetchSemanticsNode().boundsInRoot
        val amountBounds = composeRule.onNodeWithTag("amount").fetchSemanticsNode().boundsInRoot
        assertTrue("currency must precede amount", currencyBounds.top < amountBounds.top)
        assertTrue("cycle must precede amount", cycleBounds.top < amountBounds.top)
        val controlsAreStacked = currencyBounds.bottom <= amountBounds.top && cycleBounds.bottom <= amountBounds.top
        if (!controlsAreStacked) {
            assertTrue("currency must be left of amount when sharing a row", currencyBounds.right <= amountBounds.left)
            assertTrue("cycle must be left of amount when sharing a row", cycleBounds.right <= amountBounds.left)
        }
    }
}
