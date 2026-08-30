package com.simplesubscriptionmanager

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.data.toEntity
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals

class MainActivityTest {
    @get:Rule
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
        database.subscriptionDao().insert(subscription.toEntity(now = 1_000, createdAt = 1_000))
    }

    @Test
    fun `summary is the initial destination and tabs navigate`() {
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_summary").assertIsSelected()
        composeRule.onNodeWithTag("tab_list").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").assertIsSelected()
        composeRule.onNodeWithTag("tab_summary").assertIsNotSelected()
    }

    @Test
    fun `summary shows empty total and list has search and inactive toggle`() {
        composeRule.onNodeWithText("0円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("サービス名を検索").assertIsDisplayed()
        composeRule.onNodeWithText("無効も表示").assertIsDisplayed()
        composeRule.onNodeWithText("登録されたサブスクリプションはありません").assertIsDisplayed()
    }

    @Test
    fun `summary switches period and opens settings and add flow`() {
        composeRule.onNodeWithText("月額合計").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("月額と年額を切り替える").performClick()
        composeRule.onNodeWithText("年額合計").assertIsDisplayed()
        composeRule.onNodeWithText("設定").performClick()
        composeRule.onNodeWithText("1 USDあたりの円").assertIsDisplayed()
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
    fun `list search matches service name partially without case`() {
        insert(Subscription("Netflix", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440003"))
        insert(Subscription("YouTube", BillingCycle.MONTHLY, 100, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440004"))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("search_service").performTextInput("tube")
        composeRule.onNodeWithText("YouTube").assertIsDisplayed()
        composeRule.onAllNodesWithText("Netflix").assertCountEquals(0)
    }

    @Test
    fun `period and list filters survive activity recreation`() {
        insert(Subscription("保存対象", BillingCycle.MONTHLY, 100, Currency.JPY, status = Status.INACTIVE, id = "550e8400-e29b-41d4-a716-446655440005"))
        composeRule.onNodeWithTag("period_switch").performClick()
        composeRule.onNodeWithText("年額合計").assertIsDisplayed()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("年額合計").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("search_service").performTextInput("保存")
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_service").assertTextContains("保存")
        composeRule.onNodeWithContentDescription("無効も表示").assertIsOn()
    }

    @Test
    fun `summary displays capped total and cards display monthly pricing`() {
        runBlocking { PreferencesRepository(ApplicationProvider.getApplicationContext<Context>()).setExchangeRate(Long.MAX_VALUE) }
        insert(Subscription("最大額", BillingCycle.MONTHLY, 100_000_000, Currency.USD, id = "550e8400-e29b-41d4-a716-446655440006"))
        insert(Subscription("年額サービス", BillingCycle.ANNUAL, 1_000, Currency.JPY, id = "550e8400-e29b-41d4-a716-446655440007"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1000000000000+").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("922,337,203,685,477,580,700,000,000円/月").assertIsDisplayed()
        composeRule.onNodeWithText("1,000円/年").assertIsDisplayed()
    }

    @Test
    fun `delete action opens cancellable confirmation and explicit confirmation removes card`() {
        val id = "550e8400-e29b-41d4-a716-446655440099"
        insert(Subscription("削除対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("delete_action_$id").performClick()
        composeRule.onNodeWithText("「削除対象」を削除します。削除後は復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_cancel").performClick()
        composeRule.onNodeWithText("削除対象").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_action_$id").performClick()
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("削除対象").fetchSemanticsNodes().isEmpty()
        }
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
        composeRule.onNodeWithTag("delete_action_$id").performClick()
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
        composeRule.onNodeWithTag("delete_action_$id").performClick()
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.onNodeWithTag("delete_error").assertIsDisplayed()
        composeRule.onNodeWithText("削除失敗対象").assertIsDisplayed()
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
        composeRule.onNodeWithTag("delete_action_$id").performClick()
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.waitUntil(5_000) { deleteStarted.isCompleted }

        composeRule.activityRule.scenario.recreate()
        pendingDelete.cancel()
        composeRule.activity.setContent {
            SubscriptionManagerApp(viewModel = testViewModel, deleteSubscription = delete)
        }
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("delete_action_$id").performClick()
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
        composeRule.onNodeWithText("「スワイプ対象」を削除します。削除後は復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_cancel").assertIsFocused()
        composeRule.onNodeWithTag("delete_cancel").performClick()
        composeRule.onNodeWithText("スワイプ対象").assertIsDisplayed()
    }

    @Test
    fun `new registration validates fields and saves then returns to summary`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithTag("service_name_error").assertIsDisplayed()
        composeRule.onNodeWithTag("amount_error").assertIsDisplayed()
        composeRule.onAllNodesWithText("有効").assertCountEquals(0)
        composeRule.onAllNodesWithText("無効").assertCountEquals(0)

        composeRule.onNodeWithTag("service_name").performTextInput("新しいサービス")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("cycle_monthly").assertIsSelected()
        composeRule.onNodeWithTag("cycle_annual").performClick()
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").performClick()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
        composeRule.onNodeWithTag("category_name").performTextInput("娯楽")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("新しいサービス").assertIsDisplayed()
        composeRule.onNodeWithText("16,000円/年").assertIsDisplayed()
    }

    @Test
    fun `preset button opens placeholder and category candidates can be selected`() {
        insert(Subscription("既存", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "仕事", id = "550e8400-e29b-41d4-a716-446655440010"))
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithText("仕事").assertIsDisplayed()
        composeRule.onNodeWithTag("category_candidate_仕事").performClick()
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onNodeWithText("プリセット検索").assertIsDisplayed()
        composeRule.onNodeWithText("戻る").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
    }

    @Test
    fun `bottom navigation is only shown on top level destinations`() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onAllNodesWithText("一覧").assertCountEquals(0)
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onAllNodesWithText("一覧").assertCountEquals(0)
        composeRule.onNodeWithText("戻る").performClick()
        composeRule.onNodeWithTag("cancel_edit").performClick()
        composeRule.onNodeWithText("設定").performClick()
        composeRule.onAllNodesWithText("一覧").assertCountEquals(0)
        composeRule.onNodeWithText("戻る").performClick()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onAllNodesWithText("設定").assertCountEquals(0)
    }

    @Test
    fun `deleted edit target is not treated as a new registration`() {
        val id = "550e8400-e29b-41d4-a716-446655440096"
        insert(Subscription("対象なし", BillingCycle.MONTHLY, 200, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("edit_action_$id").performClick()
        runBlocking {
            database.subscriptionDao().delete(
                Subscription("対象なし", BillingCycle.MONTHLY, 200, Currency.JPY, id = id).toEntity(),
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("対象の登録が見つかりません").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("対象の登録が見つかりません").assertIsDisplayed()
        composeRule.onAllNodesWithText("保存").assertCountEquals(0)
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
        composeRule.onNodeWithTag("edit_action_$id").performClick()
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.onNodeWithText("保存に失敗しました。もう一度お試しください。").assertIsDisplayed()
        composeRule.onAllNodesWithText("SQLite internal detail").assertCountEquals(0)
        composeRule.onNodeWithText("変更保存失敗").assertIsDisplayed()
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
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
    }

    @Test
    fun `editing starts with saved values and status controls only appear for editing`() {
        val id = "550e8400-e29b-41d4-a716-446655440097"
        insert(Subscription("編集対象", BillingCycle.MONTHLY, 200, Currency.JPY, status = Status.INACTIVE, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithTag("edit_action_$id").performClick()
        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertTextContains("編集対象")
        composeRule.onNodeWithTag("amount").assertTextContains("200")
        composeRule.onNodeWithTag("status_inactive").assertIsSelected()
        composeRule.onNodeWithTag("service_name").performTextInput("変更")
        composeRule.onNodeWithTag("cancel_edit").performClick()
        composeRule.onNodeWithText("編集対象").assertIsDisplayed()
        composeRule.onAllNodesWithText("編集対象変更").assertCountEquals(0)
    }

    @Test
    fun `editing an active subscription as inactive updates the list status`() {
        val id = "550e8400-e29b-41d4-a716-446655440011"
        insert(Subscription("状態変更対象", BillingCycle.MONTHLY, 200, Currency.JPY, id = id))
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithTag("edit_action_$id").performClick()
        composeRule.onNodeWithTag("status_inactive").performClick()
        composeRule.onNodeWithTag("save_subscription").performClick()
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
        composeRule.onNodeWithTag("category_name").performTextInput("保持カテゴリ")
        composeRule.onNodeWithTag("cycle_annual").performClick()
        composeRule.onNodeWithTag("currency_usd").performClick()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("edit_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("service_name").assertTextContains("再生成保持サービス")
        composeRule.onNodeWithTag("amount").assertTextContains("1200")
        composeRule.onNodeWithTag("category_name").assertTextContains("保持カテゴリ")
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
        composeRule.onNodeWithTag("amount").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").performScrollTo().assertIsDisplayed()
    }
}
