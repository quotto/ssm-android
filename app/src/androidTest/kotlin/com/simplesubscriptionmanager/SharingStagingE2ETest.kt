package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.net.URI

/** ステージングの実APIと匿名認証を通して共有の開始・削除を検証する。 */
class SharingStagingE2ETest {
    @get:Rule(order = 0) val presetSyncIsolation = PresetSyncIsolationRule()
    @get:Rule(order = 1) val composeRule = createAndroidComposeRule<MainActivity>()

    // テスト仕様ID: 00136
    @Test
    fun startSharingAndDeleteCloudDataThroughStagingApi() {
        assumeTrue("ステージングビルドだけで実APIの破壊的操作を行う", BuildConfig.FLAVOR == "staging")
        check(URI(BuildConfig.API_BASE_URL).host == "ssm-stg.wackwack.net") {
            "共有の破壊的操作は指定したステージングAPIでのみ実行する"
        }
        composeRule.onNodeWithTag("tab_sharing").performClick()
        composeRule.waitUntil(10_000) { nodes("sharing_start_button") > 0 }
        composeRule.onNodeWithTag("sharing_start_button").assertIsNotEnabled()

        try {
            composeRule.onNodeWithTag("sharing_consent_checkbox").performScrollTo().performClick()
            composeRule.onNodeWithTag("sharing_start_button").performScrollTo().performClick()
            composeRule.waitUntil(90_000) { nodes("sharing_delete_cloud") > 0 }
            refreshByButtonAndPull("sharing_refresh", "sharing_pull_refresh")

            composeRule.onNodeWithTag("tab_list").performClick()
            composeRule.waitUntil(10_000) { nodes("subscription_refresh") > 0 }
            refreshByButtonAndPull("subscription_refresh", "subscription_pull_refresh")

            composeRule.onNodeWithTag("tab_summary").performClick()
            composeRule.waitUntil(10_000) { nodes("summary_refresh") > 0 }
            refreshByButtonAndPull("summary_refresh", "summary_pull_refresh")

            composeRule.onNodeWithTag("tab_sharing").performClick()
            composeRule.waitUntil(10_000) { nodes("sharing_delete_cloud") > 0 }
            composeRule.onNodeWithTag("sharing_create_invitation").performScrollTo().assertIsDisplayed()
        } finally {
            // 開始後の検証が失敗しても、作成した共有データをUIから削除する。
            if (nodes("sharing_delete_cloud") == 0 &&
                (nodes("subscription_refresh") > 0 || nodes("summary_refresh") > 0)
            ) {
                composeRule.onNodeWithTag("tab_sharing").performClick()
                composeRule.waitUntil(10_000) { nodes("sharing_delete_cloud") > 0 }
            }
            if (nodes("sharing_delete_cloud") > 0) {
                composeRule.onNodeWithTag("sharing_delete_cloud").performScrollTo().performClick()
                composeRule.waitUntil(30_000) { nodes("sharing_delete_confirmation") > 0 }
                composeRule.onNodeWithTag("sharing_delete_confirmation").performTextInput("削除")
                composeRule.onNodeWithTag("sharing_delete_confirm").performClick()
                composeRule.waitUntil(90_000) { nodes("sharing_start_button") > 0 }
                assertTrue("共有削除後に開始画面へ戻る", nodes("sharing_start_button") > 0)
                composeRule.onNodeWithTag("sharing_refresh").assertDoesNotExist()
            }
        }
    }

    private fun refreshByButtonAndPull(buttonTag: String, pullTag: String) {
        composeRule.onNodeWithTag(buttonTag).assertIsEnabled().performClick()
        waitForRefresh(buttonTag)
        composeRule.onNodeWithTag(pullTag).performTouchInput { swipeDown() }
        waitForRefresh(buttonTag)
    }

    private fun waitForRefresh(buttonTag: String) {
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithTag(buttonTag).fetchSemanticsNodes().singleOrNull()
                ?.config?.contains(SemanticsProperties.Disabled) == false
        }
        composeRule.onNodeWithTag(buttonTag).assertIsEnabled()
    }

    private fun nodes(tag: String): Int = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size
}
