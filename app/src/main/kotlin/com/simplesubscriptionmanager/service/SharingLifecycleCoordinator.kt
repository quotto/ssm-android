package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingLifecycleState
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingInvitationCreated
import com.simplesubscriptionmanager.network.SharingLifecycleApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SharingLifecycleStore {
    suspend fun currentState(): com.simplesubscriptionmanager.data.SharingStateEntity?

    suspend fun pendingLifecycleOperation(): SharingOperationEntity?

    suspend fun beginLifecycleOperation(
        type: String,
        targetMembershipId: String?,
        expectedRevision: Long?,
        requestBody: String? = null,
    ): Result<SharingOperationEntity>

    suspend fun clearLifecycleOperation(mutationId: String): Result<Unit>

    suspend fun returnOwnerToLocalOnly(): Result<Unit>

    suspend fun resetSharedDataAfterRevocation(): Result<Unit>

    suspend fun applySnapshot(
        snapshot: com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit>
}

sealed interface SharingLifecycleResult {
    data object Succeeded : SharingLifecycleResult

    data class Failed(
        val error: Throwable,
    ) : SharingLifecycleResult
}

class CloudDeleteConfirmationStaleException : IllegalStateException("参加者情報が更新されました。内容を確認して、もう一度実行してください")

/** メンバー管理・自主解除・OWNERのクラウド削除を、操作行を先に保存して再送可能にする。 */
class SharingLifecycleCoordinator(
    private val api: SharingLifecycleApi,
    private val store: SharingLifecycleStore,
) {
    private val mutex = Mutex()

    suspend fun createInvitation(label: String): Result<SharingInvitationCreated> =
        runCatching {
            val state = requireOwner()
            api.createInvitation(state.workspace_id, label)
        }

    suspend fun removeMember(membershipId: String): Result<Unit> =
        mutex.withLock {
            runCatching {
                val state = requireOwner()
                val op = store.beginLifecycleOperation("REMOVE_MEMBER", membershipId, state.workspace_revision).getOrThrow()
                val revision = api.removeMember(state.workspace_id, membershipId, mutationId(op))
                val snapshot = api.getSnapshot(state.workspace_id)
                validateSnapshot(snapshot, state.workspace_id, revision)
                store.applySnapshot(snapshot, completedOperation = true).getOrThrow()
            }.preserveCancellation()
        }

    suspend fun updateMemberLabel(
        membershipId: String,
        label: String,
    ): Result<Unit> =
        mutex.withLock {
            runCatching {
                val state = requireOwner()
                val normalized = label.trim()
                require(
                    normalized == label && normalized.codePointCount(0, normalized.length) in 1..30 &&
                        normalized.codePoints().noneMatch { Character.isISOControl(it) },
                )
                val op = store.beginLifecycleOperation("UPDATE_MEMBER", membershipId, state.workspace_revision, normalized).getOrThrow()
                val revision = api.updateMemberLabel(state.workspace_id, membershipId, normalized, mutationId(op))
                val snapshot = api.getSnapshot(state.workspace_id)
                validateSnapshot(snapshot, state.workspace_id, revision)
                store.applySnapshot(snapshot, completedOperation = true).getOrThrow()
            }.preserveCancellation()
        }

    suspend fun leave(): Result<Unit> =
        mutex.withLock {
            runCatching {
                val state = requireMember()
                val op = store.beginLifecycleOperation("LEAVE", null, state.workspace_revision).getOrThrow()
                api.leave(state.workspace_id, mutationId(op))
                store.resetSharedDataAfterRevocation().getOrThrow()
            }.preserveCancellation()
        }

    suspend fun deleteCloudData(): Result<Unit> =
        mutex.withLock {
            runCatching {
                val state = requireOwner()
                val latest = api.getSnapshot(state.workspace_id)
                validateSnapshot(latest, state.workspace_id)
                store.applySnapshot(latest, completedOperation = false).getOrThrow()
                if (latest.revision != state.workspace_revision) throw CloudDeleteConfirmationStaleException()
                val refreshed = store.currentState() ?: error("共有状態がありません")
                val op = store.beginLifecycleOperation("CLOUD_DELETE", null, refreshed.workspace_revision).getOrThrow()
                try {
                    api.deleteWorkspace(refreshed.workspace_id, refreshed.workspace_revision, mutationId(op))
                } catch (error: SharingApiException) {
                    if (error.errorCode == "WORKSPACE_CONFLICT") {
                        resolveCloudDeleteConflict(refreshed.workspace_id)
                        throw CloudDeleteConfirmationStaleException()
                    }
                    if (error.errorCode != "WORKSPACE_DELETED") throw error
                }
                store.returnOwnerToLocalOnly().getOrThrow()
            }.preserveCancellation()
        }

    suspend fun refreshBeforeCloudDelete(): Result<Unit> =
        mutex.withLock {
            runCatching {
                val state = requireOwner()
                val latest = api.getSnapshot(state.workspace_id)
                validateSnapshot(latest, state.workspace_id)
                store.applySnapshot(latest, completedOperation = false).getOrThrow()
            }.preserveCancellation()
        }

    /** 応答喪失後やプロセス再生成後も、保存済みID・本文だけで同じ要求を再送する。 */
    suspend fun recover(): Result<Unit> =
        mutex.withLock {
            runCatching {
                val op = store.pendingLifecycleOperation() ?: return@runCatching
                val workspace = op.workspace_id ?: error("workspace IDがありません")
                when (op.operation_type) {
                    "REMOVE_MEMBER" -> {
                        val revision = api.removeMember(workspace, op.target_item_id ?: error("membership IDがありません"), mutationId(op))
                        val snapshot = api.getSnapshot(workspace)
                        validateSnapshot(snapshot, workspace, revision)
                        store.applySnapshot(snapshot, true).getOrThrow()
                    }

                    "UPDATE_MEMBER" -> {
                        val revision =
                            api.updateMemberLabel(
                                workspace,
                                op.target_item_id ?: error("membership IDがありません"),
                                op.request_body ?: error("labelがありません"),
                                mutationId(op),
                            )
                        val snapshot = api.getSnapshot(workspace)
                        validateSnapshot(snapshot, workspace, revision)
                        store.applySnapshot(snapshot, true).getOrThrow()
                    }

                    "LEAVE" -> {
                        api.leave(workspace, mutationId(op))
                        store.resetSharedDataAfterRevocation().getOrThrow()
                    }

                    "CLOUD_DELETE" -> {
                        try {
                            api.deleteWorkspace(workspace, op.expected_workspace_revision ?: error("revisionがありません"), mutationId(op))
                        } catch (error: SharingApiException) {
                            if (error.errorCode == "WORKSPACE_CONFLICT") {
                                resolveCloudDeleteConflict(workspace)
                                throw CloudDeleteConfirmationStaleException()
                            }
                            if (error.errorCode != "WORKSPACE_DELETED") throw error
                        }
                        store.returnOwnerToLocalOnly().getOrThrow()
                    }

                    else -> {
                        error("未対応の共有操作です")
                    }
                }
            }.preserveCancellation()
        }

    suspend fun initializeAfterExplicitRevocation(): Result<Unit> = store.resetSharedDataAfterRevocation()

    private suspend fun requireOwner() =
        store.currentState()?.also {
            check(it.role == SharingRole.OWNER.name && it.lifecycle_state == SharingLifecycleState.SHARED_OWNER.name) { "OWNER操作ではありません" }
        }
            ?: error("共有中ではありません")

    private suspend fun requireMember() =
        store.currentState()?.also {
            check(
                it.role == SharingRole.MEMBER.name && it.lifecycle_state == SharingLifecycleState.SHARED_MEMBER.name,
            ) { "MEMBER操作ではありません" }
        }
            ?: error("共有中ではありません")

    private fun mutationId(op: SharingOperationEntity) = op.delete_mutation_id ?: op.item_mutation_id ?: error("mutation IDがありません")

    private suspend fun resolveCloudDeleteConflict(workspaceId: String) {
        val changed = api.getSnapshot(workspaceId)
        validateSnapshot(changed, workspaceId)
        store.applySnapshot(changed, completedOperation = true).getOrThrow()
    }

    private fun validateSnapshot(
        snapshot: com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot,
        workspaceId: String,
        minimumRevision: Long? = null,
    ) {
        com.simplesubscriptionmanager.data.SharingSnapshotValidator
            .validate(snapshot)
            .getOrThrow()
        require(snapshot.id == workspaceId) { "workspace IDが一致しません" }
        minimumRevision?.let { require(snapshot.revision >= it) { "古いsnapshotです" } }
    }

    private fun <T> Result<T>.preserveCancellation(): Result<T> =
        fold({ Result.success(it) }, { error ->
            if (error is CancellationException) throw error
            Result.failure(error)
        })
}
