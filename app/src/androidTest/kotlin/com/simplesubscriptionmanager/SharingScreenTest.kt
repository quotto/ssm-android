package com.simplesubscriptionmanager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharingScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun consentGatesStartAndFailureCanBeRetriedToOwnerState() {
        var state by mutableStateOf(MainViewModel.SharingUiState())
        var calls = 0
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(state) {
                    calls++
                    if (calls == 1) {
                        state = state.copy(errorKind = MainViewModel.SharingStartError.API_FAILED)
                        Result.failure(IllegalStateException("failed"))
                    } else {
                        state = state.copy(role = SharingRole.OWNER, errorKind = null)
                        Result.success(Unit)
                    }
                }
            }
        }

        compose.onNodeWithTag("sharing_start_button").assertIsNotEnabled()
        compose.onNodeWithTag("sharing_consent_checkbox").performScrollTo().performClick()
        compose.onNodeWithTag("sharing_start_button").performScrollTo().performClick()
        compose.onNodeWithTag("sharing_start_error").assertIsDisplayed()
        compose.onNodeWithTag("sharing_start_button").performClick()
        compose.onNodeWithText("共有中（オーナー）").assertIsDisplayed()
        assertEquals(2, calls)
    }
}
