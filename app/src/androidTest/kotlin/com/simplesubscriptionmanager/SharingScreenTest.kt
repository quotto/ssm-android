package com.simplesubscriptionmanager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingMemberEntity
import com.simplesubscriptionmanager.network.SharingInvitationPreview
import com.simplesubscriptionmanager.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharingScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sharingStartShowsTermsAndPrivacyPolicyLinks() {
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(MainViewModel.SharingUiState())
            }
        }

        compose.onNodeWithText("利用規約").assertIsDisplayed()
        compose.onNodeWithText("プライバシーポリシー").assertIsDisplayed()
    }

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

        compose.onNodeWithText("この端末だけで利用中").assertDoesNotExist()
        compose.onNodeWithTag("sharing_start_button").assertIsNotEnabled()
        compose.onNodeWithTag("sharing_consent_checkbox").performScrollTo().performClick()
        compose.onNodeWithTag("sharing_start_button").performScrollTo().performClick()
        compose.onNodeWithTag("sharing_start_error").assertIsDisplayed()
        compose.onNodeWithTag("sharing_start_button").performClick()
        compose.onNodeWithText("0人のユーザー").assertIsDisplayed()
        compose.onNodeWithText("共有中（オーナー）").assertDoesNotExist()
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
        compose.onNode(hasText("有効期限:", substring = true)).assertDoesNotExist()
        compose.onNodeWithText("参加すると、この端末のサブスクリプションとカテゴリは共有データに置き換わります。現在の端末データは元に戻せません。").assertIsDisplayed()
        assertEquals(0, calls)
        compose.onNodeWithTag("invite_accept").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun ownerCloudDeleteRequiresExactConfirmationAndExplainsLocalRetention() {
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

        compose.onNodeWithText("2人のユーザー").assertIsDisplayed()
        compose.onNodeWithTag("sharing_delete_cloud").performClick()
        compose.onNodeWithText("共有データと招待を削除します。登録サブスクリプション、カテゴリはクラウドから削除され、端末上のローカルデータとして保持されます。").assertIsDisplayed()
        compose.onNode(hasText("基盤のバックアップ", substring = true)).assertDoesNotExist()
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
        compose.onNodeWithText("共有サブスクリプションおよびカテゴリアクセスできなくなり、端末上のサブスクリプションとカテゴリはリセットされます。").assertIsDisplayed()
        assertEquals(0, leaves)
        compose.onNodeWithTag("sharing_confirm_action").performClick()
        compose.waitForIdle()
        assertEquals(1, leaves)
    }

    @Test
    fun memberRemovalExplainsRemoteAccessAndLocalReset() {
        val owner = SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "自分")
        val member = SharingMemberEntity("00000000-0000-4000-8000-000000000002", "MEMBER", "家族")
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(
                        role = SharingRole.OWNER,
                        selfMembershipId = owner.membership_id,
                        members = listOf(owner, member),
                    ),
                )
            }
        }

        compose.onNodeWithTag("sharing_remove_member_${member.membership_id}").performClick()
        compose.onNodeWithText("削除されたメンバーは共有サブスクリプションおよびカテゴリにアクセスできなくなり、端末上のサブスクリプションとカテゴリはリセットされます。").assertIsDisplayed()
    }

    @Test
    fun ownerAndMemberUseTheSameMemberCardsAndOwnerCanEditSelf() {
        val owner = SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "自分")
        val member = SharingMemberEntity("00000000-0000-4000-8000-000000000002", "MEMBER", "家族")
        var updatedId = ""
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(
                        role = SharingRole.OWNER,
                        selfMembershipId = owner.membership_id,
                        members = listOf(member, owner),
                    ),
                    onUpdateMemberLabel = { id, _ -> updatedId = id; Result.success(Unit) },
                )
            }
        }

        compose.onNodeWithTag("sharing_member_card_${owner.membership_id}").assertIsDisplayed()
        compose.onNodeWithTag("sharing_member_card_${member.membership_id}").assertIsDisplayed()
        compose.onNodeWithTag("sharing_member_container").assertIsDisplayed()
        compose.onNodeWithText("自分（あなた）").assertIsDisplayed()
        compose.onNodeWithText("オーナー").assertIsDisplayed()
        compose.onNodeWithText("メンバー").assertIsDisplayed()
        compose.onNodeWithText("+新規招待").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("参加者名を変更", useUnmergedTree = true).assertCountEquals(2)
        compose.onAllNodesWithContentDescription("メンバーを削除", useUnmergedTree = true).assertCountEquals(1)
        val ownerTop = compose.onNodeWithTag("sharing_member_card_${owner.membership_id}").fetchSemanticsNode().boundsInRoot.top
        val memberTop = compose.onNodeWithTag("sharing_member_card_${member.membership_id}").fetchSemanticsNode().boundsInRoot.top
        assertTrue(ownerTop < memberTop)
        compose.onNodeWithTag("sharing_edit_member_${owner.membership_id}").performClick()
        compose.onNodeWithTag("sharing_remove_member_${owner.membership_id}").assertDoesNotExist()
        compose.onNodeWithTag("sharing_member_label_input").performTextInput("更新")
        compose.onNodeWithText("保存").performClick()
        compose.waitForIdle()
        assertEquals(owner.membership_id, updatedId)
    }

    @Test
    fun memberAlsoSeesMemberCardsButNoManagementActions() {
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(
                        role = SharingRole.MEMBER,
                        selfMembershipId = "00000000-0000-4000-8000-000000000002",
                        members = listOf(
                            SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "オーナー"),
                            SharingMemberEntity("00000000-0000-4000-8000-000000000002", "MEMBER", "自分"),
                        ),
                    ),
                )
            }
        }

        compose.onNodeWithText("2人のユーザー").assertIsDisplayed()
        compose.onNodeWithText("自分（あなた）").assertIsDisplayed()
        compose.onNodeWithText("共有中（メンバー）").assertDoesNotExist()
        compose.onNodeWithTag("sharing_member_card_00000000-0000-4000-8000-000000000001").assertIsDisplayed()
        compose.onNodeWithTag("sharing_member_card_00000000-0000-4000-8000-000000000002").assertIsDisplayed()
        compose.onNodeWithTag("sharing_leave").assertIsDisplayed()
        compose.onNodeWithTag("sharing_create_invitation").assertDoesNotExist()
        compose.onNodeWithTag("sharing_delete_cloud").assertDoesNotExist()
        compose.onNodeWithTag("sharing_edit_member_00000000-0000-4000-8000-000000000001").assertDoesNotExist()
        compose.onNodeWithTag("sharing_remove_member_00000000-0000-4000-8000-000000000002").assertDoesNotExist()
    }

    @Test
    fun memberUsesRequesterMembershipWhenTwoMemberRowsExist() {
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = MainViewModel.SharingUiState(
                        role = SharingRole.MEMBER,
                        selfMembershipId = "00000000-0000-4000-8000-000000000003",
                        members = listOf(
                            SharingMemberEntity("00000000-0000-4000-8000-000000000003", "MEMBER", "家族B"),
                            SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "オーナー"),
                            SharingMemberEntity("00000000-0000-4000-8000-000000000002", "MEMBER", "家族A"),
                        ),
                    ),
                )
            }
        }

        compose.onNodeWithText("家族B（あなた）").assertIsDisplayed()
        compose.onAllNodes(hasText("（あなた）", substring = true)).assertCountEquals(1)
        val ownerTop = compose.onNodeWithTag("sharing_member_card_00000000-0000-4000-8000-000000000001").fetchSemanticsNode().boundsInRoot.top
        val memberTop = compose.onNodeWithTag("sharing_member_card_00000000-0000-4000-8000-000000000002").fetchSemanticsNode().boundsInRoot.top
        assertTrue(ownerTop < memberTop)
    }

    @Test
    fun invitationUsesOneModalThatTransitionsToGeneratedResult() {
        var state by mutableStateOf(MainViewModel.SharingUiState(
            role = SharingRole.OWNER,
            members = listOf(SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "自分")),
        ))
        compose.setContent {
            SubscriptionManagerTheme {
                SharingScreen(
                    state = state,
                    onCreateInvitation = {
                        state = state.copy(invitation = com.simplesubscriptionmanager.network.SharingInvitationCreated("https://example.test/invite", 1_786_838_400_000))
                        Result.success(Unit)
                    },
                )
            }
        }
        compose.onNodeWithTag("sharing_create_invitation").performClick()
        compose.onNodeWithText("新規招待").assertIsDisplayed()
        compose.onNodeWithTag("sharing_invitation_label").performTextInput("家族")
        compose.onNodeWithText("招待URLを作成").assertIsDisplayed()
        compose.onNodeWithTag("sharing_invitation_confirm").performClick()
        compose.onNodeWithTag("sharing_invitation_result").assertIsDisplayed()
        compose.onNodeWithText("新規招待").assertIsDisplayed()
        compose.onNodeWithText("以下のリンクまたはQRコードから参加できます").assertIsDisplayed()
        compose.onNodeWithContentDescription("24時間・1回限りの招待QRコード").assertDoesNotExist()
        compose.onNodeWithTag("sharing_show_qr").performClick()
        compose.onNodeWithContentDescription("24時間・1回限りの招待QRコード").assertIsDisplayed()
        compose.onNode(hasText("有効期限:", substring = true)).assertIsDisplayed()
    }

    @Test
    fun ownerActionsRemainReachableWithDarkThemeAndTwoHundredPercentText() {
        val ownerId = "00000000-0000-4000-8000-000000000001"
        val memberId = "00000000-0000-4000-8000-000000000002"
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                SubscriptionManagerTheme(darkTheme = true) {
                    SharingScreen(
                        state = MainViewModel.SharingUiState(
                            role = SharingRole.OWNER,
                            members = listOf(
                                SharingMemberEntity(ownerId, "OWNER", "😀オーナー"),
                                SharingMemberEntity(memberId, "MEMBER", "家族"),
                            ),
                        ),
                    )
                }
            }
        }

        compose.onNodeWithText("😀").assertIsDisplayed()
        compose.onNodeWithTag("sharing_edit_member_$ownerId").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("sharing_remove_member_$memberId").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun invitationResultRemainsReachableWithTwoHundredPercentText() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                SubscriptionManagerTheme {
                    SharingScreen(
                        state = MainViewModel.SharingUiState(
                            role = SharingRole.OWNER,
                            members = listOf(SharingMemberEntity("00000000-0000-4000-8000-000000000001", "OWNER", "自分")),
                            invitation = com.simplesubscriptionmanager.network.SharingInvitationCreated(
                                "https://example.test/invite",
                                1_786_838_400_000,
                            ),
                        ),
                    )
                }
            }
        }

        compose.onNodeWithTag("sharing_show_qr").performClick()
        compose.onNode(hasText("有効期限:", substring = true)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("閉じる").assertIsDisplayed()
    }
}
