package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingConflictItem
import com.simplesubscriptionmanager.network.SharingCrudApi
import com.simplesubscriptionmanager.network.SharingCrudBodies
import com.simplesubscriptionmanager.network.SharingItemConflictException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SharingCrudStore {
    suspend fun currentState(): com.simplesubscriptionmanager.data.SharingStateEntity?

    suspend fun pendingCrudOperation(): SharingOperationEntity?

    suspend fun beginCrudOperation(
        type: SharingOperationType,
        targetItemId: String?,
        expectedRevision: Long?,
        requestBody: String,
    ): Result<SharingOperationEntity>

    suspend fun clearCrudOperation(mutationId: String): Result<Unit>

    suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit>
}

class SharingCrudCoordinator(
    private val api: SharingCrudApi,
    private val store: SharingCrudStore,
) {
    private val operationMutex = Mutex()

    suspend fun createCategory(value: SharingCategorySnapshot) =
        executeNew(
            SharingOperationType.CRUD_CATEGORY_CREATE,
            value.id,
            null,
            SharingCrudBodies.categoryCreate(value),
        )

    suspend fun updateCategory(
        value: SharingCategorySnapshot,
        expectedRevision: Long,
    ) = executeNew(
        SharingOperationType.CRUD_CATEGORY_UPDATE,
        value.id,
        expectedRevision,
        SharingCrudBodies.categoryUpdate(value, expectedRevision),
    )

    suspend fun deleteCategory(
        id: String,
        expectedRevision: Long,
    ) = executeNew(
        SharingOperationType.CRUD_CATEGORY_DELETE,
        id,
        expectedRevision,
        SharingCrudBodies.delete(expectedRevision),
    )

    suspend fun createSubscription(value: SharingSubscriptionSnapshot) =
        executeNew(
            SharingOperationType.CRUD_SUBSCRIPTION_CREATE,
            value.id,
            null,
            SharingCrudBodies.subscriptionCreate(value),
        )

    suspend fun updateSubscription(
        value: SharingSubscriptionSnapshot,
        expectedRevision: Long,
    ) = executeNew(
        SharingOperationType.CRUD_SUBSCRIPTION_UPDATE,
        value.id,
        expectedRevision,
        SharingCrudBodies.subscriptionUpdate(value, expectedRevision),
    )

    suspend fun deleteSubscription(
        id: String,
        expectedRevision: Long,
    ) = executeNew(
        SharingOperationType.CRUD_SUBSCRIPTION_DELETE,
        id,
        expectedRevision,
        SharingCrudBodies.delete(expectedRevision),
    )

    /** 起動後は保存済みの本文・mutation ID・revisionだけを使って再送する。 */
    suspend fun recover(): Result<Unit> =
        operationMutex.withLock {
            runCatchingPreservingCancellation {
                val operation = store.pendingCrudOperation() ?: return@runCatchingPreservingCancellation
                executeSaved(operation).getOrThrow()
            }
        }

    private suspend fun executeNew(
        type: SharingOperationType,
        targetId: String,
        revision: Long?,
        body: String,
    ): Result<Unit> =
        operationMutex.withLock {
            runCatchingPreservingCancellation {
                SharingSnapshotValidator.requireUuid(targetId, "item ID")
                revision?.let { SharingSnapshotValidator.requireRevision(it, "expected revision") }
                val operation = store.beginCrudOperation(type, targetId, revision, body).getOrThrow()
                executeSaved(operation).getOrThrow()
            }
        }

    private suspend fun executeSaved(operation: SharingOperationEntity): Result<Unit> =
        try {
            api.mutate(operation)
            val snapshot = api.getSnapshot(requireNotNull(operation.workspace_id))
            store.applySnapshot(snapshot, completedOperation = true)
        } catch (error: SharingApiException) {
            if (error.errorCode == "ITEM_CONFLICT") {
                val current = api.conflictItem(operation, error)
                store.clearCrudOperation(requireNotNull(operation.item_mutation_id)).getOrThrow()
                Result.failure(SharingItemConflictException(current))
            } else if (error.kind == com.simplesubscriptionmanager.network.SharingApiFailureKind.NON_RETRYABLE) {
                store.clearCrudOperation(requireNotNull(operation.item_mutation_id)).getOrThrow()
                if (error.errorCode == "LIMIT_EXCEEDED") {
                    val snapshot = api.getSnapshot(requireNotNull(operation.workspace_id))
                    store.applySnapshot(snapshot, completedOperation = false).getOrThrow()
                }
                Result.failure(error)
            } else {
                Result.failure(error)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }

    private inline fun <T> runCatchingPreservingCancellation(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
}
