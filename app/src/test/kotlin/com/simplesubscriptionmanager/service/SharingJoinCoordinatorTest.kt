package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingMemberSnapshot
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingInvitationApi
import com.simplesubscriptionmanager.network.SharingInvitationPreview
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingJoinCoordinatorTest {
    private val mutationId = "00000000-0000-4000-8000-000000000011"
    private val token = "A".repeat(43)

    @Test
    fun acceptUsesPersistedMutationIdAndAppliesSnapshotOnlyAfterSuccess() =
        runTest {
            val store = FakeJoinStore()
            val api = FakeJoinApi(snapshot())
            val result = SharingJoinCoordinator(api, api, store).join(token)

            assertTrue(result.isSuccess)
            assertEquals(mutationId, api.acceptMutationId)
            assertEquals(SharingRole.MEMBER, store.applied?.role)
            assertTrue(store.completed)
        }

    @Test
    fun acceptFailureKeepsLocalStateAndJoinOperationForRetry() =
        runTest {
            val store = FakeJoinStore()
            val api = FakeJoinApi(snapshot(), failAcceptOnce = true)
            val coordinator = SharingJoinCoordinator(api, api, store)

            assertFalse(coordinator.join(token).isSuccess)
            assertEquals(null, store.applied)
            assertEquals(SharingOperationType.JOIN.name, store.operation?.operation_type)
            assertTrue(coordinator.join(token).isSuccess)
            assertEquals(listOf(mutationId, mutationId), api.acceptMutationIds)
        }

    @Test
    fun restartRecoversBySnapshotLookupWithoutPersistedToken() =
        runTest {
            val store = FakeJoinStore()
            store.operation =
                SharingOperationEntity(operation_type = SharingOperationType.JOIN.name, item_mutation_id = mutationId, created_at = 1)
            val api = FakeJoinApi(snapshot())

            assertTrue(SharingJoinCoordinator(api, api, store).recover().isSuccess)
            assertEquals(null, api.lastToken)
            assertEquals(SharingRole.MEMBER, store.applied?.role)
        }

    @Test
    fun existingMembershipBlocksJoinWithoutNetwork() =
        runTest {
            val store =
                FakeJoinStore().also {
                    it.state =
                        SharingStateEntity(
                            workspace_id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                            role = "MEMBER",
                            workspace_revision = 1,
                            lifecycle_state = "SHARED_MEMBER",
                            self_membership_id = "00000000-0000-4000-8000-000000000001",
                        )
                }
            val api = FakeJoinApi(snapshot())

            assertFalse(SharingJoinCoordinator(api, api, store).join(token).isSuccess)
            assertEquals(null, api.lastToken)
        }

    @Test
    fun unavailableRecoversAcceptedMembershipBeforeClearingJoin() =
        runTest {
            val unavailableStore = FakeJoinStore()
            val unavailableApi =
                FakeJoinApi(
                    snapshot(),
                    acceptError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "unavailable",
                            errorCode = "INVITATION_UNAVAILABLE",
                        ),
                )
            assertTrue(SharingJoinCoordinator(unavailableApi, unavailableApi, unavailableStore).join(token).isSuccess)
            assertEquals(SharingRole.MEMBER, unavailableStore.applied?.role)
            assertEquals(null, unavailableStore.operation)
        }

    @Test
    fun fullAndUnavailableWithoutMembershipClearJoinButRetryableFailureKeepsIt() =
        runTest {
            val fullStore = FakeJoinStore()
            val fullApi =
                FakeJoinApi(
                    snapshot(),
                    acceptError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "full",
                            errorCode = "WORKSPACE_FULL",
                        ),
                )
            assertFalse(SharingJoinCoordinator(fullApi, fullApi, fullStore).join(token).isSuccess)
            assertEquals(null, fullStore.operation)

            val unavailableStore = FakeJoinStore()
            val unavailableApi =
                FakeJoinApi(
                    snapshot(),
                    acceptError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "unavailable",
                            errorCode = "INVITATION_UNAVAILABLE",
                        ),
                    snapshotError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "not found",
                            errorCode = "NOT_FOUND",
                        ),
                )
            assertFalse(SharingJoinCoordinator(unavailableApi, unavailableApi, unavailableStore).join(token).isSuccess)
            assertEquals(null, unavailableStore.operation)

            val retryableStore = FakeJoinStore()
            val retryableApi =
                FakeJoinApi(
                    snapshot(),
                    acceptError = SharingApiException(SharingApiFailureKind.RETRYABLE, "timeout"),
                )
            assertFalse(SharingJoinCoordinator(retryableApi, retryableApi, retryableStore).join(token).isSuccess)
            assertEquals(SharingOperationType.JOIN.name, retryableStore.operation?.operation_type)
        }

    @Test
    fun invalidSnapshotClearsJoinSoRecoverDoesNotRetryIt() =
        runTest {
            val store = FakeJoinStore()
            val api =
                FakeJoinApi(
                    snapshot(),
                    acceptError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "invalid snapshot",
                            errorCode = "INVALID_SNAPSHOT",
                        ),
                )
            val coordinator = SharingJoinCoordinator(api, api, store)

            assertFalse(coordinator.join(token).isSuccess)
            assertEquals(null, store.operation)
            assertTrue(coordinator.recover().isSuccess)
            assertEquals(1, api.acceptMutationIds.size)
        }

    private fun snapshot() =
        SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.MEMBER,
            selfMembershipId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
            members =
                listOf(
                    SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER, "所有者"),
                    SharingMemberSnapshot("cccccccc-cccc-4ccc-8ccc-cccccccccccc", SharingRole.MEMBER, "参加者"),
                ),
            categories = emptyList(),
            subscriptions = emptyList(),
        )
}

private class FakeJoinStore : SharingJoinStore {
    var state: SharingStateEntity? = null
    var operation: SharingOperationEntity? = null
    var applied: SharingWorkspaceSnapshot? = null
    var completed = false

    override suspend fun currentState() = state

    override suspend fun pendingJoinOperation() = operation

    override suspend fun beginJoin(): Result<SharingOperationEntity> {
        operation =
            SharingOperationEntity(
                operation_type = SharingOperationType.JOIN.name,
                item_mutation_id = "00000000-0000-4000-8000-000000000011",
                created_at = 1,
            )
        return Result.success(operation!!)
    }

    override suspend fun clearJoin(): Result<Unit> {
        operation = null
        return Result.success(Unit)
    }

    override suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit> {
        applied = snapshot
        completed = completedOperation
        if (completedOperation) operation = null
        state =
            SharingStateEntity(
                workspace_id = snapshot.id,
                role = snapshot.role.name,
                workspace_revision = snapshot.revision,
                lifecycle_state = "SHARED_MEMBER",
                self_membership_id = "00000000-0000-4000-8000-000000000001",
            )
        return Result.success(Unit)
    }
}

private class FakeJoinApi(
    private val snapshot: SharingWorkspaceSnapshot,
    private val failAcceptOnce: Boolean = false,
    private val acceptError: Exception? = null,
    private val snapshotError: Exception? = null,
) : SharingInvitationApi,
    com.simplesubscriptionmanager.network.SharingSnapshotApi {
    var lastToken: String? = null
    var acceptMutationId: String? = null
    val acceptMutationIds = mutableListOf<String>()
    private var acceptCount = 0

    override suspend fun preview(token: String) = SharingInvitationPreview("招待", 1_786_838_400_000, true)

    override suspend fun accept(
        token: String,
        mutationId: String,
    ): SharingWorkspaceSnapshot {
        lastToken = token
        acceptMutationId = mutationId
        acceptMutationIds += mutationId
        acceptCount++
        acceptError?.let { throw it }
        if (failAcceptOnce && acceptCount == 1) error("response lost")
        return snapshot
    }

    override suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot {
        snapshotError?.let { throw it }
        return snapshot
    }
}
