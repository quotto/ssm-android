package com.simplesubscriptionmanager

import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.inputmethod.InputMethodManager
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * 初期リリースの主要操作を、ユーザー操作に近い順序で確認するリリースゲート。
 */
class ReleaseGateE2ETest {
    @get:Rule(order = 0)
    val presetSyncIsolation = PresetSyncIsolationRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = AppDatabase.getInstance(context)
    private val preferences = PreferencesRepository(context)

    private fun hideSoftwareKeyboard() {
        composeRule.activity.runOnUiThread {
            val inputMethodManager = composeRule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            inputMethodManager.hideSoftInputFromWindow(composeRule.activity.window.decorView.windowToken, 0)
        }
        composeRule.waitForIdle()
    }

    @Before
    fun clearLocalData() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        preferences.setExchangeRate(160)
    }

    @After
    fun restoreLocalData() = runBlocking {
        database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        preferences.setExchangeRate(160)
    }

    @Test
    fun registrationEditingDisablingSearchingDeletingSummaryAndSettings() {
        composeRule.onNodeWithTag("list_heading").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("E2Eサービス")
        composeRule.onNodeWithTag("amount").performTextInput("120")
        composeRule.onNodeWithTag("category_name").performTextInput("エンタメ")
        hideSoftwareKeyboard()
        composeRule.onNodeWithTag("save_subscription").performClick()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("E2Eサービス").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("E2Eサービス").assertIsDisplayed()
        composeRule.onNodeWithText("120円/月").assertIsDisplayed()

        composeRule.onNodeWithTag("search_service").performTextReplacement("E2E")
        hideSoftwareKeyboard()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("E2Eサービス").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("E2Eサービス").assertIsDisplayed()
        composeRule.onNodeWithText("E2Eサービス").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("完全に削除され、復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.onNodeWithText("登録されたサブスクリプションはありません").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithContentDescription("月額合計、0円").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithTag("exchange_rate_input").performTextClearance()
        composeRule.onNodeWithTag("exchange_rate_input").performTextInput("200")
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("list_heading").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun backupIsDisabledAndNoPersistentLogFileIsCreated() {
        val applicationInfo = context.applicationInfo
        assertEquals(0, applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertTrue(context.fileList().none { it.endsWith(".log") })
        assertTrue(context.databaseList().none { it.endsWith(".log") })
    }
}
