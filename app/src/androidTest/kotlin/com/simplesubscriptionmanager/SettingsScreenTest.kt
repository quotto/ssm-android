package com.simplesubscriptionmanager

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.data.toEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SettingsScreenTest {
    @get:Rule(order = 0)
    val presetSyncIsolation = PresetSyncIsolationRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = AppDatabase.getInstance(context)
    private val preferences = PreferencesRepository(context)

    @Before
    fun setUp() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        preferences.setExchangeRate(160)
    }

    @After
    fun tearDown() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        preferences.setExchangeRate(160)
    }

    private fun openSettings() {
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
    }

    @Test
    fun openSourceLicensesCanBeReadAndReturnToSettings() {
        openSettings()
        composeRule.onNodeWithTag("open_source_licenses_link").performClick()
        composeRule.onNodeWithTag("licenses_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").assertIsDisplayed()
        composeRule.onNodeWithTag("license_item_androidx.activity:activity").performClick()
        composeRule.onNodeWithTag("licenses_detail").assertIsDisplayed()
        composeRule.onNodeWithText("Apache License 2.0").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_back").performClick()
        composeRule.onNodeWithTag("licenses_list").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_back").performClick()
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
    }

    @Test
    fun invalidExchangeRatesShowFieldErrorAndDoNotLeaveSettings() {
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        listOf("0", "-1", "1.5", "9223372036854775808").forEach { value ->
            input.performTextClearance()
            input.performTextInput(value)
            composeRule.onNodeWithTag("save_exchange_rate").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("exchange_rate_error").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("exchange_rate_error").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
        }
    }

    @Test
    fun maximumLongExchangeRatePersistsAndCanBeRestored() {
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput(Long.MAX_VALUE.toString())
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("一覧").fetchSemanticsNodes().isNotEmpty()
        }
        assertExchangeRate(Long.MAX_VALUE.toString())

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        openSettings()
        composeRule.onNodeWithTag("exchange_rate_input").assertTextContains(Long.MAX_VALUE.toString())
    }

    @Test
    fun savingRateRecalculatesSummaryWithoutChangingRegisteredAmount() {
        runBlocking {
            database.subscriptionDao().insert(
                Subscription(
                    serviceName = "設定再計算",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 200,
                    currency = Currency.USD,
                    id = "550e8400-e29b-41d4-a716-446655440121",
                ).toEntity(now = 1_000, createdAt = 1_000),
            )
        }
        composeRule.waitForIdle()
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("200")
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(200L, runBlocking { preferences.exchangeRate.first() })
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("月額合計、400円").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("月額合計、400円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("400円/月").assertIsDisplayed()
        composeRule.onNodeWithText("設定再計算").assertIsDisplayed()
    }

    @Test
    fun backLeavesPersistedRateUnchanged() {
        runBlocking { preferences.setExchangeRate(320) }
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("200")
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        openSettings()
        assertEquals(320L, runBlocking { preferences.exchangeRate.first() })
    }

    @Test
    fun saveFailureKeepsInputAndShowsFixedMessage() {
        val repository = com.simplesubscriptionmanager.data.SubscriptionRepository(database.subscriptionDao())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                saveExchangeRate = { Result.failure(IllegalStateException("secret backend detail")) },
            )
        }
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("200")
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.onNodeWithTag("settings_save_error").assertIsDisplayed()
        val errorSemantics = composeRule.onNodeWithTag("settings_save_error").fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, errorSemantics[SemanticsProperties.LiveRegion])
        assertTrue(errorSemantics.contains(SemanticsProperties.Error))
        composeRule.onNodeWithText("換算レートを保存できませんでした。もう一度お試しください。").assertIsDisplayed()
        input.assertTextContains("200")
        composeRule.onAllNodesWithText("secret backend detail").assertCountEquals(0)
    }

    @Test
    fun settingsSaveRemainsReachableWithLargeFont() {
        val repository = com.simplesubscriptionmanager.data.SubscriptionRepository(database.subscriptionDao())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                SubscriptionManagerApp(viewModel = testViewModel)
            }
        }
        openSettings()
        composeRule.onNodeWithTag("save_exchange_rate").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsSelected()
        composeRule.onNodeWithTag("exchange_rate_label").assertIsDisplayed()
        composeRule.onNodeWithTag("exchange_rate_input").assertIsDisplayed()
        composeRule.onNodeWithText("円").assertIsDisplayed()
    }

    @Test
    fun settingsUsesInlineExchangeRateLayoutAtNormalFontScale() {
        openSettings()
        composeRule.onNodeWithTag("exchange_rate_label").assertIsDisplayed()
        composeRule.onNodeWithText("為替（1USDあたり）").assertIsDisplayed()
        composeRule.onNodeWithText("円").assertIsDisplayed()
        composeRule.onAllNodesWithText("1以上の整数を入力してください").assertCountEquals(0)
    }

    @Test
    fun saveAndBackAreDisabledWhileSaveIsSuspendedAndOnlyOneRequestRuns() {
        val repository = com.simplesubscriptionmanager.data.SubscriptionRepository(database.subscriptionDao())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        val saveStarted = AtomicBoolean(false)
        val saveCalls = AtomicInteger(0)
        val releaseSave = CompletableDeferred<Unit>()
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                saveExchangeRate = {
                    saveCalls.incrementAndGet()
                    saveStarted.set(true)
                    releaseSave.await()
                    Result.success(Unit)
                },
            )
        }
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("200")
        val save = composeRule.onNodeWithTag("save_exchange_rate")
        save.performClick()
        composeRule.waitUntil(5_000) { saveStarted.get() }
        save.assertIsNotEnabled()
        runCatching { save.performClick() }
        assertEquals(1, saveCalls.get())
        composeRule.onNodeWithTag("settings_heading").assertIsDisplayed()
        releaseSave.complete(Unit)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("サマリー").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, saveCalls.get())
    }

    @Test
    fun saveFailureDoesNotChangePersistedRate() {
        runBlocking { preferences.setExchangeRate(320) }
        val repository = com.simplesubscriptionmanager.data.SubscriptionRepository(database.subscriptionDao())
        val testViewModel = com.simplesubscriptionmanager.ui.MainViewModel(repository, preferences)
        composeRule.activity.setContent {
            SubscriptionManagerApp(
                viewModel = testViewModel,
                saveExchangeRate = { Result.failure(IllegalStateException("not shown")) },
            )
        }
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("200")
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.onNodeWithTag("settings_save_error").assertIsDisplayed()
        assertEquals(320L, runBlocking { preferences.exchangeRate.first() })
    }

    @Test
    fun settingsControlsExposeAccessibleNamesAndAreOperable() {
        openSettings()
        val input = composeRule.onNodeWithTag("exchange_rate_input")
        input.performTextClearance()
        input.performTextInput("161")
        composeRule.onNodeWithContentDescription("為替（1USDあたり）、円換算レート").assertIsDisplayed()
        val semantics = input.fetchSemanticsNode().config
        val description = semantics[SemanticsProperties.ContentDescription].joinToString()
        assertEquals("為替（1USDあたり）、円換算レート", description)
        assertFalse(description.contains("161"))
        assertEquals("161", semantics[SemanticsProperties.EditableText].text)
        composeRule.onAllNodesWithContentDescription("為替（1USDあたり）、円換算レート").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("保存").assertIsDisplayed().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("一覧").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("保存しました").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
    }

    private fun assertExchangeRate(value: String) {
        openSettings()
        composeRule.onNodeWithTag("exchange_rate_input").assertTextContains(value)
        composeRule.onNodeWithTag("tab_summary").performClick()
    }
}
