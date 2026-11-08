package com.simplesubscriptionmanager

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import com.simplesubscriptionmanager.ui.MainViewModel
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class SharingPolicyLinkE2ETest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun requireExplicitNetworkTest() {
        // 実配信ページと初期設定済みブラウザーが必要なため、通常の端末試験からは除外する。
        assumeTrue(
            "runSharingPolicyE2E=true を指定して実環境のリンクを検証する",
            InstrumentationRegistry.getArguments().getString("runSharingPolicyE2E") == "true",
        )
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(MainViewModel.SharingUiState())
            }
        }
    }

    // テスト仕様ID: 00007
    @Test
    fun sharingStartOpensConfiguredTermsInBrowser() {
        openAndVerifyPolicy(BuildConfig.SHARING_TERMS_URL, "利用規約", "1. 適用", "本利用規約は")
    }

    // テスト仕様ID: 00008
    @Test
    fun sharingStartOpensConfiguredPrivacyPolicyInBrowser() {
        openAndVerifyPolicy(BuildConfig.SHARING_PRIVACY_URL, "プライバシーポリシー", "1. 基本方針", "プライバシーを尊重し")
    }

    private fun openAndVerifyPolicy(url: String, linkText: String, firstSection: String, bodyExcerpt: String) {
        val uri = Uri.parse(url)
        val host = uri.host.orEmpty()
        assertTrue(
            "実環境のHTTPSポリシーURLをビルド時に設定する",
            uri.scheme == "https" && host.isNotBlank() && host != "example.com" &&
                !host.endsWith(".invalid") && !host.endsWith(".test"),
        )
        // キャッシュ済みページだけで成功しないよう、今回の配信応答も確認する。
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            assertEquals("設定URLがリダイレクトせず成功する", 200, connection.responseCode)
            assertTrue("HTMLページが配信される", connection.contentType.orEmpty().startsWith("text/html"))
            val html = connection.inputStream.bufferedReader().use { it.readText() }
            assertTrue("文書に想定する見出しと本文がある", listOf(linkText, firstSection, bodyExcerpt).all(html::contains))
        } finally {
            connection.disconnect()
        }

        val openedUrl = AtomicReference<String?>()
        val callback = IntentCallback { intent ->
            if (intent.action == Intent.ACTION_VIEW) openedUrl.set(intent.dataString)
        }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        try {
            compose.onNodeWithText(linkText).performScrollTo().performClick()
            assertEquals("リンクがビルド設定のURLを開く", url, openedUrl.get())

            awaitCondition("外部ブラウザーに$linkText の文書タイトルと設定URLが表示される") {
                val root = instrumentation.uiAutomation.rootInActiveWindow
                val texts = root?.let(::visibleTexts).orEmpty()
                root != null && root.packageName?.toString() != instrumentation.targetContext.packageName &&
                    texts.contains(linkText) && texts.any { it == url || it == url.removePrefix("https://") }
            }
        } finally {
            monitor.removeIntentCallback(callback)
            if (openedUrl.get() != null) {
                val foregroundPackage = instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()
                if (foregroundPackage != null && foregroundPackage != instrumentation.targetContext.packageName) {
                    instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                }
                awaitCondition("ブラウザーから共有開始画面へ戻れる") {
                    instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() ==
                        instrumentation.targetContext.packageName
                }
            }
        }
        compose.onNodeWithText(linkText).assertExists()
    }

    private fun visibleTexts(root: AccessibilityNodeInfo): List<String> {
        val pending = ArrayDeque<AccessibilityNodeInfo>()
        val texts = mutableListOf<String>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            val node = pending.removeFirst()
            if (node.isVisibleToUser) node.text?.toString()?.let(texts::add)
            for (index in 0 until node.childCount) node.getChild(index)?.let(pending::add)
        }
        return texts
    }

    private fun awaitCondition(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        throw AssertionError("$message（30秒以内）。ブラウザーの初期設定とネット接続を確認する。")
    }
}
