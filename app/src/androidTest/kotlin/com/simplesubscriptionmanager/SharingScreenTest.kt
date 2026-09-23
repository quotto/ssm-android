package com.simplesubscriptionmanager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingMemberEntity
import com.simplesubscriptionmanager.network.SharingInvitationPreview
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
                SharingScreen(state, onStart = {
                    calls++
                    if (calls == 1) {
                        state = state.copy(errorKind = MainViewModel.SharingStartError.API_FAILED)
                        Result.failure(IllegalStateException("failed"))
                    } else {
                        state = state.copy(role = SharingRole.OWNER, errorKind = null)
                        Result.success(Unit)
                    }
                })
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

    @Test
    fun invitationExplainsReplacementAndRequiresExplicitJoin() {
        var calls = 0
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(),
                    inviteToken = "a".repeat(43),
                    invite = MainViewModel.InviteUiState(
                        preview = SharingInvitationPreview("家族", 1_786_838_400_000, true),
                    ),
                    onAcceptInvite = { calls++; Result.success(Unit) },
                )
            }
        }

        compose.onNodeWithText("参加者名: 家族").assertIsDisplayed()
        compose.onNodeWithText("参加すると、この端末のサブスクリプションとカテゴリは共有データに置き換わります。現在の端末データは元に戻せません。").assertIsDisplayed()
        assertEquals(0, calls)
        compose.onNodeWithTag("invite_accept").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun ownerCloudDeleteRequiresExactConfirmationAndMemberCountIsShown() {
        var deletes = 0
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(
                        role = SharingRole.OWNER,
                        members = listOf(
                            SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "自分"),
                            SharingMemberEntity("00000000-0000-4000-8000-000000000002", "MEMBER", "家族"),
                        ),
                    ),
                    onDeleteCloudData = { deletes++; Result.success(Unit) },
                )
            }
        }

        compose.onNodeWithText("参加者 2 / 3").assertIsDisplayed()
        compose.onNodeWithTag("sharing_delete_cloud").performClick()
        compose.onNodeWithTag("sharing_delete_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("sharing_delete_confirmation").performTextInput("削除")
        compose.onNodeWithTag("sharing_delete_confirm").assertIsEnabled().performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun memberLeaveRequiresConfirmation() {
        var leaves = 0
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(role = SharingRole.MEMBER),
                    onLeave = { leaves++; Result.success(Unit) },
                )
            }
        }

        compose.onNodeWithTag("sharing_leave").performClick()
        assertEquals(0, leaves)
        compose.onNodeWithTag("sharing_confirm_action").performClick()
        compose.waitForIdle()
        assertEquals(1, leaves)
    }
}
