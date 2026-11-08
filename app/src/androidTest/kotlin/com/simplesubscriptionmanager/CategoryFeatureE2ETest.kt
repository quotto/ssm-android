package com.simplesubscriptionmanager

import android.content.Context
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.SemanticsActions
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.ui.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Navigation, Room relations, edit propagation and ON DELETE SET NULL as one user flow. */
class CategoryFeatureE2ETest {
    @get:Rule val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStoreFile: File
    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.initialDataCallback)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStoreFile = File(context.cacheDir, "category-e2e-${System.nanoTime()}.preferences_pb")
        val preferences = PreferencesRepository(
            PreferenceDataStoreFactory.create(scope = dataStoreScope, produceFile = { dataStoreFile }),
        )
        viewModel = MainViewModel(
            subscriptionsRepository = SubscriptionRepository(database),
            preferencesRepository = preferences,
            presetReader = PresetRepository(database),
            categoryRepository = CategoryRepository(database.categoryDao()),
        )
        composeRule.setContent {
            SubscriptionManagerTheme {
                SubscriptionManagerApp(viewModel = viewModel)
            }
        }
        composeRule.waitUntil(5_000) { viewModel.uiState.value.categoriesLoaded }
        composeRule.waitForIdle()
    }

    @After
    fun tearDown() {
        database.close()
        dataStoreScope.cancel()
        dataStoreFile.delete()
    }

    // テスト仕様ID: 00001
    @Test
    fun addAssignEditAndDeleteCategoryUpdatesSubscriptionCard() {
        composeRule.onNodeWithTag("tab_category").performSemanticsAction(SemanticsActions.OnClick)
        scrollToCategory("動画配信")
        composeRule.onNodeWithText("動画配信").assertIsDisplayed()

        composeRule.onNodeWithTag("category_add").performClick()
        composeRule.onAllNodesWithTag("bottom_navigation").assertCountEquals(0)
        composeRule.onNodeWithTag("category_editor_name").performTextInput("開発")
        composeRule.onNodeWithTag("category_editor_color_#FFA726").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_editor_color_#FFA726").assertIsSelected()
        composeRule.onNodeWithTag("category_editor_save").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { runBlocking { database.categoryDao().findByName("開発") != null } }
        assertEquals("#FFA726", runBlocking { database.categoryDao().findByName("開発")!!.color })
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_add").fetchSemanticsNodes().isNotEmpty() }
        scrollToCategory("開発")
        composeRule.onNodeWithText("開発").assertIsDisplayed()
        composeRule.onAllNodesWithText("保存しました").assertCountEquals(0)

        composeRule.onNodeWithTag("tab_list").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("list_fab").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("service_name").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("service_name").performTextInput("IDE")
        composeRule.onNodeWithTag("amount").performTextInput("1200")
        val assignedCategoryId = runBlocking { database.categoryDao().findByName("開発")!!.id }
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.onNodeWithTag("category_option_$assignedCategoryId").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("カテゴリ、開発").assertIsDisplayed()
        composeRule.onNodeWithTag("save_subscription").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { subscriptionCount() == 1 }
        val subscriptionCount = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM subscriptions").use { cursor ->
            check(cursor.moveToFirst()); cursor.getInt(0)
        }
        assertEquals(1, subscriptionCount)
        composeRule.onNodeWithText("IDE").assertIsDisplayed()
        assertCardCategoryColor("#FFA726")

        composeRule.onNodeWithTag("tab_category").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_add").fetchSemanticsNodes().isNotEmpty() }
        val categoryId = runBlocking { database.categoryDao().findByName("開発")!!.id }
        scrollToCategory("開発")
        composeRule.onNodeWithTag("category_edit_$categoryId").performClick()
        composeRule.onAllNodesWithTag("bottom_navigation").assertCountEquals(0)
        composeRule.onNodeWithTag("category_editor_name").performTextReplacement("開発ツール")
        composeRule.onNodeWithTag("category_editor_color_#5C6BC0").performScrollTo().performClick()
        composeRule.onNodeWithTag("category_editor_save").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { runBlocking { database.categoryDao().findByName("開発ツール") != null } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("開発ツール").fetchSemanticsNodes().isNotEmpty() }
        scrollToCategory("開発ツール")
        composeRule.onNodeWithText("開発ツール").assertIsDisplayed()
        composeRule.onAllNodesWithText("保存しました").assertCountEquals(0)

        composeRule.onNodeWithTag("tab_list").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("開発ツール").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("開発ツール").assertIsDisplayed()
        assertCardCategoryColor("#5C6BC0")

        composeRule.onNodeWithTag("tab_category").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_add").fetchSemanticsNodes().isNotEmpty() }
        scrollToCategory("開発ツール")
        composeRule.onNodeWithText("開発ツール").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("削除").performClick()
        composeRule.onNodeWithTag("tab_list").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("カテゴリなし").assertDoesNotExist()
        assertCardCategoryColor("none")
    }

    // テスト仕様ID: 00002
    @Test
    fun editOriginCanCreateCategoryAndReturnWithSelection() {
        composeRule.onNodeWithTag("tab_list").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("list_fab").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("service_name").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("service_name").performTextInput("編集起点サービス")
        composeRule.onNodeWithTag("amount").performTextInput("100")
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_create_new").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_create_new").performClick()
        composeRule.onAllNodesWithTag("bottom_navigation").assertCountEquals(0)
        composeRule.onNodeWithTag("category_editor_name").performTextInput("編集起点カテゴリ")
        composeRule.onNodeWithTag("category_editor_save").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("編集起点カテゴリ").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("編集起点カテゴリ").assertIsDisplayed()
        composeRule.onAllNodesWithText("保存しました").assertCountEquals(0)
        composeRule.onNodeWithTag("save_subscription").assertIsEnabled()
        composeRule.onNodeWithTag("save_subscription").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("編集起点サービス").fetchSemanticsNodes().isNotEmpty() }
    }

    // テスト仕様ID: 00003
    @Test
    fun editOriginCategoryCreationCancelPreservesForm() {
        composeRule.onNodeWithTag("list_fab").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("service_name").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("service_name").performTextInput("キャンセル保持サービス")
        composeRule.onNodeWithTag("amount").performTextInput("250")
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_create_new").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_create_new").performClick()
        composeRule.onNodeWithTag("category_editor_name").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onNodeWithTag("service_name").assertTextContains("キャンセル保持サービス")
        composeRule.onNodeWithTag("amount").assertTextContains("250")
    }

    // テスト仕様ID: 00004
    @Test
    fun presetManualCategoryChoiceSurvivesCategoryCreationRoundTrip() {
        insertPreset(
            serviceId = "roundtrip",
            planId = "monthly",
            serviceName = "プリセットサービス",
            planName = "標準",
            category = "動画配信",
        )
        composeRule.onNodeWithTag("list_fab").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("preset_search_button").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("preset_card_roundtrip_monthly").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("preset_card_roundtrip_monthly").performClick()
        composeRule.onNodeWithTag("category_name").performClick()
        val aiCategoryId = runBlocking { database.categoryDao().findByName("AIアシスタント")!!.id }
        composeRule.onNodeWithTag("category_option_$aiCategoryId").performClick()
        composeRule.onNodeWithTag("category_name").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_create_new").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_create_new").performClick()
        composeRule.onNodeWithContentDescription("戻る").performClick()

        composeRule.onNodeWithContentDescription("カテゴリ、AIアシスタント").assertIsDisplayed()
    }

    private fun assertCardCategoryColor(expected: String) {
        val subscriptionId = database.openHelper.readableDatabase
            .query("SELECT id FROM subscriptions LIMIT 1")
            .use { cursor -> check(cursor.moveToFirst()); cursor.getString(0) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("subscription_card_$subscriptionId").fetchSemanticsNodes().isNotEmpty()
        }
        val configuration = composeRule.onNodeWithTag("subscription_card_$subscriptionId").fetchSemanticsNode().config
        assertEquals(expected, configuration[UiDesignSemantics.CategoryColorHex])
    }

    private fun scrollToCategory(name: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("category_management_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("category_management_list").performScrollToNode(hasText(name))
    }

    private fun subscriptionCount(): Int = database.openHelper.readableDatabase
        .query("SELECT COUNT(*) FROM subscriptions")
        .use { cursor -> check(cursor.moveToFirst()); cursor.getInt(0) }

    private fun insertPreset(
        serviceId: String,
        planId: String,
        serviceName: String,
        planName: String,
        category: String,
    ) = runBlocking {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO presets(service_id, plan_id, service_name, plan_name, category, monthly_price, annual_price, currency) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>(serviceId, planId, serviceName, planName, category, 500, null, "JPY"),
        )
        database.invalidationTracker.refreshVersionsAsync()
    }
}
