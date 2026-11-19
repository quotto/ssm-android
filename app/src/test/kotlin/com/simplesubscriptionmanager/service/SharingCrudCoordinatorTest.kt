package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingMemberSnapshot
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingConflictItem
import com.simplesubscriptionmanager.network.SharingCrudApi
import com.simplesubscriptionmanager.network.SharingItemConflictException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingCrudCoordinatorTest {
    @Test fun `retry reuses persisted mutation body and expected revision then applies full snapshot`() =
        runBlocking {
            val store = FakeCrudStore()
            val api = FakeCrudApi(failures = 1)
            val coordinator = SharingCrudCoordinator(api, store)
            val item = category(revision = 7)

            assertTrue(coordinator.updateCategory(item, 7).isFailure)
            val saved = requireNotNull(store.operation)
            assertEquals(7L, saved.expected_item_revision)
            assertEquals("{\"expectedRevision\":7,\"name\":\"Food\",\"color\":\"#EF5350\"}", saved.request_body)

            assertTrue(coordinator.recover().isSuccess)
            assertEquals(listOf(saved.item_mutation_id, saved.item_mutation_id), api.operations.map { it.item_mutation_id })
            assertEquals(listOf(saved.request_body, saved.request_body), api.operations.map { it.request_body })
            assertNull(store.operation)
            assertEquals(9L, store.applied?.revision)
        }

    @Test fun `item conflict clears operation and exposes validated current item`() =
        runBlocking {
            val current = category(revision = 8)
            val store = FakeCrudStore()
            val api = FakeCrudApi(conflict = SharingConflictItem.Category(current))

            val error = SharingCrudCoordinator(api, store).updateCategory(category(revision = 7), 7).exceptionOrNull()

            assertTrue(error is SharingItemConflictException)
            assertEquals(current, ((error as SharingItemConflictException).currentItem as SharingConflictItem.Category).value)
            assertNull(store.operation)
        }

    @Test fun `deleted item conflict clears operation and exposes absent current item`() =
        runBlocking {
            val store = FakeCrudStore()
            val error =
                SharingCrudCoordinator(FakeCrudApi(deletedConflict = true), store)
                    .updateCategory(category(revision = 7), 7)
                    .exceptionOrNull()

            assertTrue(error is SharingItemConflictException)
            assertNull((error as SharingItemConflictException).currentItem)
            assertNull(store.operation)
        }

    @Test fun `retryable failure keeps operation and snapshot failure does not modify local data`() =
        runBlocking {
            val store = FakeCrudStore()
            val api = FakeCrudApi(snapshotFailure = true)
            val result = SharingCrudCoordinator(api, store).createSubscription(subscription())
            assertTrue(result.isFailure)
            assertNotNull(store.operation)
            assertNull(store.applied)
        }

    @Test fun `definitive non retryable response clears operation so later edits are not blocked`() =
        runBlocking {
            val store = FakeCrudStore()
            val api =
                FakeCrudApi(
                    mutationError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "duplicate",
                            409,
                            "DUPLICATE_CATEGORY_NAME",
                        ),
                )

            val result = SharingCrudCoordinator(api, store).createCategory(category(revision = 1))

            assertTrue(result.isFailure)
            assertNull(store.operation)
            assertNull(store.applied)
        }

    @Test fun `invalid success response retains operation because server outcome cannot be trusted`() =
        runBlocking {
            val store = FakeCrudStore()
            val api =
                FakeCrudApi(
                    mutationError = SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "invalid"),
                )

            assertTrue(SharingCrudCoordinator(api, store).createCategory(category(revision = 1)).isFailure)
            assertNotNull(store.operation)
        }

    @Test fun `limit response clears operation and refreshes complete snapshot`() =
        runBlocking {
            val store = FakeCrudStore()
            val api =
                FakeCrudApi(
                    mutationError =
                        SharingApiException(
                            SharingApiFailureKind.NON_RETRYABLE,
                            "limit",
                            409,
                            "LIMIT_EXCEEDED",
                        ),
                )

            assertTrue(SharingCrudCoordinator(api, store).createCategory(category(revision = 1)).isFailure)
            assertNull(store.operation)
            assertEquals(9L, store.applied?.revision)
        }
}

private class FakeCrudApi(
    private var failures: Int = 0,
    private val conflict: SharingConflictItem? = null,
    private val deletedConflict: Boolean = false,
    private val snapshotFailure: Boolean = false,
    private val mutationError: SharingApiException? = null,
) : SharingCrudApi {
    val operations = mutableListOf<SharingOperationEntity>()

    override suspend fun mutate(operation: SharingOperationEntity) {
        operations += operation
        mutationError?.let { throw it }
        if (conflict != null ||
            deletedConflict
        ) {
            throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "conflict", 409, "ITEM_CONFLICT")
        }
        if (failures-- > 0) throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
    }

    override suspend fun getSnapshot(workspaceId: String): SharingWorkspaceSnapshot {
        if (snapshotFailure) throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
        return workspace(revision = 9)
    }

    override fun conflictItem(
        operation: SharingOperationEntity,
        error: SharingApiException,
    ) = conflict
}

private class FakeCrudStore : SharingCrudStore {
    var operation: SharingOperationEntity? = null
    var applied: SharingWorkspaceSnapshot? = null
    private var sequence = 20

    override suspend fun currentState() =
        SharingStateEntity(
            workspace_id = WORKSPACE_ID,
            role = "OWNER",
            workspace_revision = 1,
            lifecycle_state = "SHARED_OWNER",
            self_membership_id = "00000000-0000-4000-8000-000000000001",
        )

    override suspend fun pendingCrudOperation() = operation

    override suspend fun beginCrudOperation(
        type: SharingOperationType,
        targetItemId: String?,
        expectedRevision: Long?,
        requestBody: String,
    ): Result<SharingOperationEntity> =
        runCatching {
            check(operation == null)
            SharingOperationEntity(
                operation_type = type.name,
                workspace_id = WORKSPACE_ID,
                target_item_id = targetItemId,
                item_mutation_id = "00000000-0000-4000-8000-${sequence++.toString().padStart(12, '0')}",
                expected_item_revision = expectedRevision,
                request_body = requestBody,
                created_at = 1,
            ).also { operation = it }
        }

    override suspend fun clearCrudOperation(mutationId: String): Result<Unit> =
        runCatching {
            check(operation?.item_mutation_id == mutationId)
            ; operation = null
        }

    override suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit> =
        runCatching {
            applied =
                snapshot
            ; if (completedOperation) operation = null
        }
}

private const val WORKSPACE_ID = "00000000-0000-4000-8000-000000000010"

private fun category(revision: Long) = SharingCategorySnapshot("00000000-0000-4000-8000-000000000030", "Food", "#EF5350", revision, 1, 1)

private fun subscription() =
    SharingSubscriptionSnapshot(
        "00000000-0000-4000-8000-000000000040",
        "Video",
        BillingCycle.MONTHLY,
        100,
        Currency.JPY,
        null,
        Status.ACTIVE,
        1,
        1,
        1,
    )

private fun workspace(revision: Long) =
    SharingWorkspaceSnapshot(
        WORKSPACE_ID,
        revision,
        SharingRole.OWNER,
        listOf(SharingMemberSnapshot("00000000-0000-4000-8000-000000000011", SharingRole.OWNER)),
        listOf(category(1)),
        emptyList(),
    )
