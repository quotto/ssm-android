package com.simplesubscriptionmanager

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import java.net.URI
import java.time.LocalDate

/** ステージングの固定プリセットを実APIから取得し、登録まで確認する。 */
class PresetStagingE2ETest {
    @get:Rule(order = 0)
    val resetPresetCache = object : ExternalResource() {
        override fun before() {
            if (BuildConfig.FLAVOR != "staging") return
            val context = ApplicationProvider.getApplicationContext<Context>()
            val database = AppDatabase.getInstance(context)
            runBlocking {
                database.openHelper.writableDatabase.execSQL("DELETE FROM presets")
                database.openHelper.writableDatabase.execSQL("DELETE FROM preset_sync_state")
                database.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
                PreferencesRepository(context).markVersionCheckDate(LocalDate.now().minusDays(1))
            }
        }

        override fun after() {
            if (BuildConfig.FLAVOR != "staging") return
            val context = ApplicationProvider.getApplicationContext<Context>()
            AppDatabase.getInstance(context).openHelper.writableDatabase.execSQL("DELETE FROM subscriptions")
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    // テスト仕様ID: 00137
    @Test
    fun fixedPresetIsFetchedAndRegisteredThroughStagingApi() {
        assumeTrue("ステージングビルドだけで実APIを確認する", BuildConfig.FLAVOR == "staging")
        check(URI(BuildConfig.API_BASE_URL).host == "ssm-stg.wackwack.net")

        composeRule.waitUntil(90_000) {
            runBlocking { AppDatabase.getInstance(ApplicationProvider.getApplicationContext()).presetDao().search("1Password")
                .any { it.service_id == "1password" && it.plan_id == "families-annual" } } }

        composeRule.onNodeWithContentDescription("サブスクリプションを追加").performClick()
        composeRule.onNodeWithTag("preset_search_button").performClick()
        composeRule.onNodeWithTag("preset_search_field").performTextInput("1password")
        composeRule.waitUntil(10_000) { nodes("preset_card_1password_families-annual") > 0 }
        composeRule.onNodeWithTag("preset_card_1password_families-annual").performClick()

        composeRule.onNodeWithTag("service_name").assertTextEquals("1Password（Families（年額））")
        val enteredAmount = composeRule.onNodeWithTag("amount").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text
        assertEquals("53.88", enteredAmount)
        composeRule.onNodeWithTag("cycle_annual").assertIsSelected()
        composeRule.onNodeWithTag("currency_usd").assertIsSelected()
        val serviceName = composeRule.onNodeWithTag("service_name").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text
        composeRule.onNodeWithTag("save_subscription").performClick()
        composeRule.waitUntil(10_000) { nodes("list_heading") > 0 }
        composeRule.onNodeWithTag("search_service").performTextInput(serviceName)
        assertTrue(
            "登録したサービスが一覧カードに表示されること",
            composeRule.onAllNodesWithText(serviceName).fetchSemanticsNodes().any { node ->
                runCatching { node.config[SemanticsProperties.TestTag] }
                    .getOrNull()?.startsWith("subscription_card_") == true
            },
        )
    }

    private fun nodes(tag: String): Int = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size
}
