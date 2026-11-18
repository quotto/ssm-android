package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingInvitationApi
import com.simplesubscriptionmanager.network.SharingInvitationPreview
import com.simplesubscriptionmanager.network.SharingSnapshotApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SharingJoinStore {
    suspend fun currentState(): SharingStateEntity?

    suspend fun pendingJoinOperation(): SharingOperationEntity?

    suspend fun beginJoin(): Result<SharingOperationEntity>

    suspend fun clearJoin(): Result<Unit>

    suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit>
}

/** 招待tokenをメモリ内の引数としてだけ扱い、参加確定後の完全snapshotだけをRoomへ反映する。 */
class SharingJoinCoordinator(
    private val invitations: SharingInvitationApi,
    private val snapshots: SharingSnapshotApi,
    private val store: SharingJoinStore,
) {
    private val mutex = Mutex()

    suspend fun preview(token: String): Result<SharingInvitationPreview> =
        try {
            check(store.currentState() == null) { "すでに別の共有へ参加しています" }
            Result.success(invitations.preview(token))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }

    suspend fun join(token: String): Result<Unit> =
        mutex.withLock {
            try {
                check(store.currentState() == null) { "すでに別の共有へ参加しています" }
                val pending = store.pendingJoinOperation()
                check(pending == null || pending.operation_type == SharingOperationType.JOIN.name) { "別の共有操作が進行中です" }
                val operation = pending ?: store.beginJoin().getOrThrow()
                val mutationId = requireNotNull(operation.item_mutation_id)
                val snapshot = invitations.accept(token, mutationId)
                applyMemberSnapshot(snapshot)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error is SharingApiException && error.errorCode == "INVALID_SNAPSHOT") {
                    store.clearJoin().getOrElse { return@withLock Result.failure(it) }
                    return@withLock Result.failure(error)
                }
                if (error is SharingApiException && error.errorCode == "INVITATION_UNAVAILABLE") {
                    return@withLock resolveUnavailable(error)
                }
                if (error is SharingApiException && error.errorCode == "WORKSPACE_FULL") {
                    store.clearJoin().getOrElse { return@withLock Result.failure(it) }
                }
                Result.failure(error)
            }
        }

    suspend fun recover(): Result<Unit> =
        mutex.withLock {
            try {
                val operation =
                    store.pendingJoinOperation()
                        ?: return@withLock Result.success(Unit)
                check(operation.operation_type == SharingOperationType.JOIN.name) { "参加操作ではありません" }
                if (store.currentState() != null) return@withLock Result.success(Unit)
                applyMemberSnapshot(snapshots.getWorkspaceSnapshot(null))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    private suspend fun applyMemberSnapshot(snapshot: SharingWorkspaceSnapshot): Result<Unit> {
        SharingSnapshotValidator.validate(snapshot).getOrThrow()
        check(snapshot.role == SharingRole.MEMBER) { "参加応答が不正です" }
        return store.applySnapshot(snapshot, completedOperation = true)
    }

    private suspend fun resolveUnavailable(acceptError: SharingApiException): Result<Unit> =
        try {
            applyMemberSnapshot(snapshots.getWorkspaceSnapshot(null))
        } catch (error: CancellationException) {
            throw error
        } catch (lookupError: Exception) {
            if (lookupError is SharingApiException && lookupError.errorCode == "NOT_FOUND") {
                store.clearJoin().getOrElse { return Result.failure(it) }
                Result.failure(acceptError)
            } else {
                Result.failure(lookupError)
            }
        }
}
