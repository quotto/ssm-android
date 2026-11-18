package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingLifecycleState
import com.simplesubscriptionmanager.data.SharingMemberSnapshot
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingInvitationCreated
import com.simplesubscriptionmanager.network.SharingLifecycleApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingLifecycleCoordinatorTest {
    @Test fun `leave failure keeps data and recovery reuses mutation then resets shared data`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.MEMBER)
            val api = LifecycleApi(failLeaveOnce = true)
            val coordinator = SharingLifecycleCoordinator(api, store)

            assertTrue(coordinator.leave().isFailure)
            val mutation = requireNotNull(store.operation?.delete_mutation_id)
            assertFalse(store.reset)

            assertTrue(coordinator.recover().isSuccess)
            assertEquals(listOf(mutation, mutation), api.leaveMutations)
            assertTrue(store.reset)
            assertNull(store.operation)
        }

    @Test fun `cloud delete snapshots first and recovery preserves local data`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.OWNER)
            val api = LifecycleApi(failDeleteOnce = true)
            val coordinator = SharingLifecycleCoordinator(api, store)

            assertTrue(coordinator.refreshBeforeCloudDelete().isSuccess)
            assertTrue(coordinator.deleteCloudData().isFailure)
            val operation = requireNotNull(store.operation)
            assertEquals(8L, operation.expected_workspace_revision)
            assertFalse(store.localOnly)

            assertTrue(coordinator.recover().isSuccess)
            assertEquals(listOf(operation.delete_mutation_id, operation.delete_mutation_id), api.deleteMutations)
            assertTrue(store.localOnly)
            assertFalse(store.reset)
        }

    @Test fun `explicit revocation initializes but ordinary api failure does not`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.MEMBER)
            val api = LifecycleApi(failLeaveOnce = true)
            val coordinator = SharingLifecycleCoordinator(api, store)

            assertTrue(coordinator.leave().isFailure)
            assertFalse(store.reset)
            assertTrue(coordinator.initializeAfterExplicitRevocation().isSuccess)
            assertTrue(store.reset)
        }

    @Test fun `member snapshot from another workspace is rejected and operation stays pending`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.OWNER)
            val api = LifecycleApi(snapshotWorkspace = "99999999-9999-4999-8999-999999999999")

            val result = SharingLifecycleCoordinator(api, store).removeMember(OWNER)

            assertTrue(result.isFailure)
            assertNotNull(store.operation)
        }

    @Test fun `cloud delete conflict clears pending operation so confirmation can be repeated`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.OWNER)
            val api = LifecycleApi(failDeleteWithConflict = true)
            val coordinator = SharingLifecycleCoordinator(api, store)
            assertTrue(coordinator.refreshBeforeCloudDelete().isSuccess)

            val result = coordinator.deleteCloudData()

            assertTrue(result.exceptionOrNull() is CloudDeleteConfirmationStaleException)
            assertNull(store.operation)
            assertFalse(store.localOnly)
        }

    @Test fun `cloud delete recovery clears pending conflict after snapshot retry`() =
        runBlocking {
            val store = LifecycleStore(role = SharingRole.OWNER)
            val api = LifecycleApi(alwaysDeleteConflict = true, failConflictSnapshotOnce = true)
            val coordinator = SharingLifecycleCoordinator(api, store)
            assertTrue(coordinator.refreshBeforeCloudDelete().isSuccess)

            assertTrue(coordinator.deleteCloudData().isFailure)
            assertNotNull(store.operation)
            assertTrue(coordinator.recover().exceptionOrNull() is CloudDeleteConfirmationStaleException)
            assertNull(store.operation)
        }
}

private class LifecycleStore(
    role: SharingRole,
) : SharingLifecycleStore {
    var state: SharingStateEntity? =
        SharingStateEntity(
            workspace_id = WORKSPACE,
            role = role.name,
            workspace_revision = 7,
            lifecycle_state =
                if (role ==
                    SharingRole.OWNER
                ) {
                    SharingLifecycleState.SHARED_OWNER.name
                } else {
                    SharingLifecycleState.SHARED_MEMBER.name
                },
            self_membership_id = "00000000-0000-4000-8000-000000000001",
        )
    var operation: SharingOperationEntity? = null
    var reset = false
    var localOnly = false

    override suspend fun currentState() = state

    override suspend fun pendingLifecycleOperation() = operation

    override suspend fun beginLifecycleOperation(
        type: String,
        targetMembershipId: String?,
        expectedRevision: Long?,
        requestBody: String?,
    ) = runCatching {
        check(operation == null)
        SharingOperationEntity(
            operation_type = type,
            workspace_id = WORKSPACE,
            target_item_id = targetMembershipId,
            expected_workspace_revision = expectedRevision,
            delete_mutation_id = MUTATION,
            request_body = requestBody,
            created_at = 1,
        ).also {
            operation =
                it
        }
    }

    override suspend fun clearLifecycleOperation(mutationId: String) = Result.success(Unit).also { operation = null }

    override suspend fun returnOwnerToLocalOnly() =
        Result.success(Unit).also {
            localOnly = true
            operation = null
            state = null
        }

    override suspend fun resetSharedDataAfterRevocation() =
        Result.success(Unit).also {
            reset = true
            operation = null
            state = null
        }

    override suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ) = Result.success(Unit).also {
        state = state?.copy(workspace_revision = snapshot.revision)
        if (completedOperation) operation = null
    }
}

private class LifecycleApi(
    private var failLeaveOnce: Boolean = false,
    private var failDeleteOnce: Boolean = false,
    private var failDeleteWithConflict: Boolean = false,
    private val alwaysDeleteConflict: Boolean = false,
    private val failConflictSnapshotOnce: Boolean = false,
    private val snapshotWorkspace: String = WORKSPACE,
) : SharingLifecycleApi {
    val leaveMutations = mutableListOf<String>()
    val deleteMutations = mutableListOf<String?>()
    private var conflictSnapshotFailurePending = false
    private var shouldFailConflictSnapshot = failConflictSnapshotOnce

    override suspend fun createInvitation(
        workspaceId: String,
        label: String,
    ) = SharingInvitationCreated("https://example.test/invite/${"a".repeat(43)}", 1000)

    override suspend fun updateMemberLabel(
        workspaceId: String,
        membershipId: String,
        label: String,
        mutationId: String,
    ) = 8L

    override suspend fun removeMember(
        workspaceId: String,
        membershipId: String,
        mutationId: String,
    ) = 8L

    override suspend fun leave(
        workspaceId: String,
        mutationId: String,
    ) {
        leaveMutations += mutationId
        if (failLeaveOnce) {
            failLeaveOnce = false
            throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
        }
    }

    override suspend fun deleteWorkspace(
        workspaceId: String,
        expectedWorkspaceRevision: Long,
        mutationId: String,
    ) {
        deleteMutations += mutationId
        if (failDeleteOnce) {
            failDeleteOnce = false
            throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
        }
        if (failDeleteWithConflict || alwaysDeleteConflict) {
            failDeleteWithConflict = false
            conflictSnapshotFailurePending = shouldFailConflictSnapshot
            shouldFailConflictSnapshot = false
            throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "conflict", 409, "WORKSPACE_CONFLICT")
        }
    }

    override suspend fun getSnapshot(workspaceId: String): SharingWorkspaceSnapshot {
        if (conflictSnapshotFailurePending) {
            conflictSnapshotFailurePending = false
            throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
        }
        return SharingWorkspaceSnapshot(
            snapshotWorkspace,
            8,
            SharingRole.OWNER,
            listOf(SharingMemberSnapshot(OWNER, SharingRole.OWNER)),
            emptyList(),
            emptyList(),
        )
    }
}

private const val WORKSPACE = "00000000-0000-4000-8000-000000000010"
private const val OWNER = "00000000-0000-4000-8000-000000000011"
private const val MUTATION = "00000000-0000-4000-8000-000000000020"
