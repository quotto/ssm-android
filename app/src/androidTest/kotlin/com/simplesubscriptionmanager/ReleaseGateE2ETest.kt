package com.simplesubscriptionmanager

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = AppDatabase.getInstance(context)
    private val preferences = PreferencesRepository(context)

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
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("service_name").performTextInput("E2Eサービス")
        composeRule.onNodeWithTag("amount").performTextInput("120")
        composeRule.onNodeWithTag("category_name").performTextInput("エンタメ")
        composeRule.onNodeWithTag("save_subscription").performClick()

        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_list").performClick()
        composeRule.onNodeWithText("E2Eサービス").assertIsDisplayed()
        composeRule.onNodeWithText("120円/月").assertIsDisplayed()

        composeRule.onNodeWithText("編集").performClick()
        composeRule.onNodeWithTag("status_inactive").performClick()
        composeRule.onNodeWithTag("save_subscription").performClick()

        composeRule.onAllNodesWithText("E2Eサービス").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("無効も表示").performClick()
        composeRule.onNodeWithText("E2Eサービス").assertIsDisplayed()
        composeRule.onNodeWithText("無効").assertIsDisplayed()

        composeRule.onNodeWithTag("search_service").performTextInput("e2e")
        composeRule.onNodeWithText("E2Eサービス").assertIsDisplayed()
        composeRule.onAllNodesWithText("削除").get(1).performClick()
        composeRule.onNodeWithText("「E2Eサービス」を削除します。削除後は復元できません。").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm").performClick()
        composeRule.onNodeWithText("登録されたサブスクリプションはありません").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_summary").performClick()
        composeRule.onNodeWithText("0円").assertIsDisplayed()
        composeRule.onNodeWithText("設定").performClick()
        composeRule.onNodeWithTag("exchange_rate_input").performTextClearance()
        composeRule.onNodeWithTag("exchange_rate_input").performTextInput("200")
        composeRule.onNodeWithTag("save_exchange_rate").performClick()
        composeRule.onNodeWithTag("summary_heading").assertIsDisplayed()
    }

    @Test
    fun backupIsDisabledAndNoPersistentLogFileIsCreated() {
        val applicationInfo = context.applicationInfo
        assertEquals(0, applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertTrue(context.fileList().none { it.endsWith(".log") })
        assertTrue(context.databaseList().none { it.endsWith(".log") })
    }
}
