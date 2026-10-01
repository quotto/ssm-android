package com.simplesubscriptionmanager

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.ui.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.Assert.assertEquals

class PresetSearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()
    @get:Rule
    val testName = TestName()
    private val database = AppDatabase.getInstance(ApplicationProvider.getApplicationContext<Context>())

    @Before
    fun clearPresets() {
        runBlocking { database.openHelper.writableDatabase.execSQL("DELETE FROM presets") }
        runBlocking { database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions") }
        val repository = SubscriptionRepository(database.subscriptionDao())
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val presetRepository = PresetRepository(database)
        val viewModel = MainViewModel(repository, preferences, presetReader = presetRepository)
        composeRule.setContent {
            if (testName.methodName == "saving a preset selection clears it before the next new registration") {
                val selection = remember {
                    mutableStateOf<PresetSelection?>(
                        PresetSelection(
                            key = "video:free",
                            serviceName = "StreamBox（Free）",
                            amount = 0,
                            billingCycle = BillingCycle.MONTHLY,
                            currency = Currency.JPY,
                            categoryName = "動画",
                        ),
                    )
                }
                SubscriptionManagerTheme {
                    EditScreen(
                        existing = null,
                        categories = emptyList(),
                        presetSelection = selection.value,
                        onSave = { _, _ -> Result.success(Unit) },
                        onSaveSuccess = { selection.value = null },
                        onPreset = {},
                        onBack = {},
                    )
                }
            } else if (testName.methodName == "preset search remains operable at double font scale") {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                    SubscriptionManagerApp(viewModel = viewModel)
                }
            } else {
                SubscriptionManagerApp(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()
    }

    @After
    fun restorePresets() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM presets")
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
    }

    @Test
    fun `search and category filter are independent and combined`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        insert("music", "family", "SoundTown", "Family", "音楽", null, 24000)
        openPresetSearch()

        composeRule.onNodeWithTag("preset_search_field").performTextInput("box")
        composeRule.onNodeWithText("StreamBox").assertIsDisplayed()
        composeRule.onAllNodesWithText("SoundTown").assertCountEquals(0)
        composeRule.onNodeWithTag("preset_search_field").performTextReplacement("")
        composeRule.onNodeWithTag("preset_category_toggle").performClick()
        composeRule.onNodeWithTag("preset_category_音楽").performClick()
        composeRule.onNodeWithText("SoundTown").assertIsDisplayed()
        composeRule.onAllNodesWithText("StreamBox").assertCountEquals(0)
    }

    @Test
    fun `category chips are collapsed until the filter toggle is opened`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        openPresetSearch()
        composeRule.onNodeWithTag("preset_category_toggle").assertIsNotSelected()
        composeRule.onAllNodesWithTag("preset_category_filter").assertCountEquals(0)
        composeRule.onNodeWithTag("preset_category_toggle").performClick()
        composeRule.onNodeWithTag("preset_category_toggle").assertIsSelected()
        composeRule.onNodeWithTag("preset_category_filter").assertIsDisplayed()
        composeRule.onNodeWithTag("preset_category_動画").performClick()
        composeRule.onNodeWithTag("preset_category_toggle").performClick()
        composeRule.onNodeWithContentDescription("カテゴリで絞り込み、動画、折りたたみ済み").assertIsDisplayed()
        composeRule.onNodeWithText("カテゴリ: 動画").assertIsDisplayed()
        composeRule.onNodeWithTag("preset_category_toggle").performClick()
        composeRule.onNodeWithTag("preset_category_動画").assertIsSelected()
    }

    @Test
    fun `preset search hides navigation and keeps information notice visible`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        openPresetSearch()

        composeRule.onAllNodesWithTag("bottom_navigation").assertCountEquals(0)
        composeRule.onNodeWithTag("preset_information_notice").assertIsDisplayed()
        composeRule.onNodeWithText("掲載情報には誤りが含まれる可能性があります。").assertIsDisplayed()
    }

    @Test
    fun `one available price is applied immediately to the editor`() {
        insert("video", "free", "StreamBox", "Free", "動画", 0, null)
        openPresetSearch()
        composeRule.onNodeWithTag("preset_card_video_free").performClick()
        composeRule.onNodeWithTag("service_name").assertTextContains("StreamBox（Free）")
        composeRule.onNodeWithTag("amount").assertTextContains("0")
        composeRule.onNodeWithTag("cycle_monthly").assertIsSelected()
        composeRule.onNodeWithText("動画").assertDoesNotExist()
    }

    @Test
    fun `saving a preset selection clears it before the next new registration`() {
        composeRule.onNodeWithTag("service_name").assertTextContains("StreamBox（Free）")
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitUntil(5_000) {
            val service = composeRule.onNodeWithTag("service_name").fetchSemanticsNode()
            service.config[SemanticsProperties.EditableText].text.isEmpty()
        }
        val serviceField = composeRule.onNodeWithTag("service_name").fetchSemanticsNode()
        val amountField = composeRule.onNodeWithTag("amount").fetchSemanticsNode()
        assertEquals("", serviceField.config[SemanticsProperties.EditableText].text)
        assertEquals("", amountField.config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun `both available prices require cycle choice before applying`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        openPresetSearch()
        composeRule.onNodeWithTag("preset_card_video_standard").performClick()
        composeRule.onNodeWithText("支払周期を選択").assertIsDisplayed()
        composeRule.onNodeWithTag("preset_choose_annual").performClick()
        composeRule.onNodeWithTag("preset_choose_confirm").performClick()
        composeRule.onNodeWithTag("amount").assertTextContains("12000")
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
    }

    @Test
    fun `cancelling cycle choice does not apply a preset`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        openPresetSearch()
        composeRule.onNodeWithTag("preset_card_video_standard").performClick()
        composeRule.onNodeWithText("支払周期を選択").assertIsDisplayed()

        composeRule.onNodeWithTag("preset_choose_cancel").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("支払周期を選択").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("サービス名").assertIsDisplayed()
        composeRule.onNodeWithText("課金額").assertIsDisplayed()
        composeRule.onNodeWithTag("cycle_monthly").assertIsSelected()
    }

    @Test
    fun `empty plan is omitted from a preset card`() {
        insert("video", "free", "StreamBox", "", "動画", 0, null)
        openPresetSearch()
        composeRule.onNodeWithText("StreamBox").assertIsDisplayed()
        composeRule.onAllNodesWithText("プラン: ").assertCountEquals(0)
    }

    @Test
    fun `search and category filters together show zero results`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)
        insert("music", "family", "SoundTown", "Family", "音楽", null, 24000)
        openPresetSearch()

        composeRule.onNodeWithTag("preset_category_toggle").performClick()
        composeRule.onNodeWithTag("preset_category_音楽").performClick()
        composeRule.onNodeWithTag("preset_search_field").performTextInput("box")

        composeRule.onNodeWithTag("preset_empty").assertIsDisplayed()
        composeRule.onAllNodesWithText("StreamBox").assertCountEquals(0)
        composeRule.onAllNodesWithText("SoundTown").assertCountEquals(0)
    }

    @Test
    fun `preset service name is truncated to 100 code points in the editor`() {
        val serviceName = "😀".repeat(99)
        insert("emoji", "long", serviceName, "A", "その他", 100, null)
        openPresetSearch()

        composeRule.onNodeWithTag("preset_card_emoji_long").performClick()

        val serviceNameField = composeRule.onNodeWithTag("service_name").fetchSemanticsNode()
        val actual = serviceNameField.config[SemanticsProperties.EditableText].text
        val expected = serviceName + "（"
        assertEquals(expected, actual)
        assertEquals(100, actual.codePointCount(0, actual.length))
    }

    @Test
    fun `preset search remains operable at double font scale`() {
        insert("video", "standard", "StreamBox", "Standard", "動画", 1200, 12000)

        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onNodeWithTag("preset_search_field").assertIsDisplayed().performTextInput("stream")
        composeRule.onNodeWithText("StreamBox").assertIsDisplayed()
        composeRule.onNodeWithTag("preset_card_video_standard").performClick()
        composeRule.onNodeWithTag("preset_choose_monthly").performClick()
        composeRule.onNodeWithTag("preset_choose_confirm").performClick()
        composeRule.onNodeWithTag("amount").assertTextContains("1200")
    }

    @Test
    fun `leaving the editor with back discards an unapplied preset`() {
        insert("video", "free", "StreamBox", "Free", "動画", 0, null)
        openPresetSearch()
        composeRule.onNodeWithTag("preset_card_video_free").performClick()
        composeRule.onNodeWithTag("service_name").assertTextContains("StreamBox（Free）")
        composeRule.onNodeWithContentDescription("戻る").performClick()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        assertEquals("", composeRule.onNodeWithTag("service_name").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals("", composeRule.onNodeWithTag("amount").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    private fun openPresetSearch() {
        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onNodeWithText("プリセット検索").assertIsDisplayed()
    }

    private fun insert(
        serviceId: String,
        planId: String,
        serviceName: String,
        planName: String,
        category: String,
        monthlyPrice: Long?,
        annualPrice: Long?,
    ) = runBlocking {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO presets(service_id, plan_id, service_name, plan_name, category, monthly_price, annual_price, currency) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>(serviceId, planId, serviceName, planName, category, monthlyPrice, annualPrice, "JPY"),
        )
        database.invalidationTracker.refreshVersionsAsync()
    }
}
