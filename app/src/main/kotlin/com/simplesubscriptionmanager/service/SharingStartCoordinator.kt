package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingLimits
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SharingUploadCategoryEntity
import com.simplesubscriptionmanager.data.SharingUploadChunkEntity
import com.simplesubscriptionmanager.data.SharingUploadChunkState
import com.simplesubscriptionmanager.data.SharingUploadKind
import com.simplesubscriptionmanager.data.SharingUploadSubscriptionEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingSnapshotApi
import com.simplesubscriptionmanager.network.SharingStartApi
import com.simplesubscriptionmanager.network.SharingUploadClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SharingConsent(
    val version: String,
    val atEpochMillis: Long,
)

interface SharingStartStore {
    suspend fun currentState(): com.simplesubscriptionmanager.data.SharingStateEntity?

    suspend fun pendingOperation(): SharingOperationEntity?

    suspend fun beginStartUpload(): Result<SharingOperationEntity>

    suspend fun recordStartUploadResponse(
        workspaceId: String,
        uploadId: String,
        expiresAt: Long,
    ): Result<Unit>

    suspend fun uploadCategories(): List<SharingUploadCategoryEntity>

    suspend fun uploadSubscriptions(): List<SharingUploadSubscriptionEntity>

    suspend fun uploadChunks(): List<SharingUploadChunkEntity>

    suspend fun markUploadChunk(
        kind: String,
        index: Int,
        state: SharingUploadChunkState,
    ): Result<Unit>

    suspend fun clearExpiredStartUpload(createMutationId: String): Result<Unit>

    suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit>
}

/** 保存済みupload表だけを送信する。失敗後の再実行でもmutation IDと本文を固定する。 */
class SharingStartCoordinator(
    private val api: SharingStartApi,
    private val store: SharingStartStore,
    private val consentWriter: suspend (SharingConsent) -> Unit = {},
    private val snapshotApi: SharingSnapshotApi? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    suspend fun start(consent: SharingConsent): Result<Unit> =
        mutex.withLock {
            var activeOperation: SharingOperationEntity? = null
            try {
                require(consent.version == "sharing-consent-v1") { "共有同意版が不正です" }
                SharingSnapshotValidator.requireEpochMillis(consent.atEpochMillis, "同意日時")
                check(store.currentState() == null) { "すでに共有中です" }
                val pending = store.pendingOperation()
                check(pending == null || pending.operation_type == SharingOperationType.START_UPLOAD.name) { "別の共有操作が進行中です" }
                consentWriter(consent)
                val operation = pending ?: store.beginStartUpload().getOrThrow()
                activeOperation = operation
                val categories = store.uploadCategories().map { it.toSnapshot() }
                val subscriptions = store.uploadSubscriptions().map { it.toSnapshot() }
                SharingLimits.validateCounts(subscriptions.size, categories.size).getOrThrow()
                check(operation.category_chunk_count == categories.chunked(100).size)
                check(operation.subscription_chunk_count == subscriptions.chunked(100).size)
                val chunks = store.uploadChunks()
                check(chunks.size == operation.category_chunk_count + operation.subscription_chunk_count)
                val createId = requireNotNull(operation.create_mutation_id)
                val activateId = requireNotNull(operation.activate_mutation_id)
                val checksum = requireNotNull(operation.checksum)
                val workspaceId: String
                val uploadId: String
                if (operation.workspace_id == null || operation.upload_id == null) {
                    val response =
                        try {
                            api.startWorkspace(categories.size, subscriptions.size, checksum, createId)
                        } catch (error: SharingApiException) {
                            if (error.errorCode != "ALREADY_MEMBER" || snapshotApi == null) throw error
                            val active = snapshotApi.getWorkspaceSnapshot(null)
                            verifyActivatedSnapshot(active, active.id, categories, subscriptions)
                            store.applySnapshot(active, completedOperation = true).getOrThrow()
                            return@withLock Result.success(Unit)
                        }
                    store.recordStartUploadResponse(response.workspaceId, response.uploadId, response.expiresAt).getOrThrow()
                    activeOperation =
                        operation.copy(workspace_id = response.workspaceId, upload_id = response.uploadId, expires_at = response.expiresAt)
                    workspaceId = response.workspaceId
                    uploadId = response.uploadId
                } else {
                    workspaceId = operation.workspace_id
                    uploadId = operation.upload_id
                }
                for (chunk in chunks) {
                    if (chunk.state == SharingUploadChunkState.ACCEPTED.name) continue
                    store.markUploadChunk(chunk.kind, chunk.chunk_index, SharingUploadChunkState.SENDING).getOrThrow()
                    val start = chunk.chunk_index * 100
                    when (chunk.kind) {
                        SharingUploadKind.CATEGORY.name -> {
                            api.uploadCategoryChunk(
                                workspaceId,
                                uploadId,
                                chunk.chunk_index,
                                SharingUploadClient.categoryBody(categories.drop(start).take(100)),
                                chunk.mutation_id,
                            )
                        }

                        SharingUploadKind.SUBSCRIPTION.name -> {
                            api.uploadSubscriptionChunk(
                                workspaceId,
                                uploadId,
                                chunk.chunk_index,
                                SharingUploadClient.subscriptionBody(subscriptions.drop(start).take(100)),
                                chunk.mutation_id,
                            )
                        }

                        else -> {
                            error("アップロード種別が不正です")
                        }
                    }
                    store.markUploadChunk(chunk.kind, chunk.chunk_index, SharingUploadChunkState.ACCEPTED).getOrThrow()
                }
                val snapshot =
                    try {
                        api.activate(workspaceId, uploadId, activateId)
                    } catch (error: SharingApiException) {
                        if (error.errorCode == "ALREADY_MEMBER" &&
                            snapshotApi != null
                        ) {
                            snapshotApi.getWorkspaceSnapshot(workspaceId)
                        } else {
                            throw error
                        }
                    }
                verifyActivatedSnapshot(snapshot, workspaceId, categories, subscriptions)
                store.applySnapshot(snapshot, completedOperation = true).getOrThrow()
                Result.success(Unit)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val operation = activeOperation
                if (error is SharingApiException && error.errorCode == "INVALID_SNAPSHOT") {
                    operation?.create_mutation_id?.let { createId ->
                        store.clearExpiredStartUpload(createId).getOrElse { return@withLock Result.failure(it) }
                    }
                    return@withLock Result.failure(error)
                }
                if (error is SharingApiException && error.errorCode == "UPLOAD_INCOMPLETE" &&
                    operation?.expires_at != null && clock() - operation.expires_at >= 10 * 60 * 1_000L
                ) {
                    val workspaceId = operation.workspace_id ?: return@withLock Result.failure(error)
                    val lookup = snapshotApi ?: return@withLock Result.failure(error)
                    val active =
                        try {
                            lookup.getWorkspaceSnapshot(workspaceId)
                        } catch (lookupError: SharingApiException) {
                            if (lookupError.errorCode != "NOT_FOUND") return@withLock Result.failure(error)
                            null
                        } catch (_: Exception) {
                            return@withLock Result.failure(error)
                        }
                    if (active != null) {
                        try {
                            verifyActivatedSnapshot(
                                active,
                                workspaceId,
                                store.uploadCategories().map { it.toSnapshot() },
                                store.uploadSubscriptions().map { it.toSnapshot() },
                            )
                            store.applySnapshot(active, completedOperation = true).getOrThrow()
                            return@withLock Result.success(Unit)
                        } catch (recoveryError: Exception) {
                            return@withLock Result.failure(recoveryError)
                        }
                    }
                    val createId = operation.create_mutation_id
                    if (createId != null) store.clearExpiredStartUpload(createId).getOrElse { return@withLock Result.failure(it) }
                }
                Result.failure(error)
            }
        }
}

private fun verifyActivatedSnapshot(
    snapshot: SharingWorkspaceSnapshot,
    workspaceId: String,
    categories: List<SharingCategorySnapshot>,
    subscriptions: List<SharingSubscriptionSnapshot>,
) {
    check(snapshot.id == workspaceId && snapshot.role == SharingRole.OWNER) { "共有開始応答が不正です" }
    check(snapshot.categories.size == categories.size && snapshot.subscriptions.size == subscriptions.size) {
        "共有開始応答の件数が一致しません"
    }
    val savedCategories = snapshot.categories.associateBy { it.id }
    val savedSubscriptions = snapshot.subscriptions.associateBy { it.id }
    check(categories.all { local -> savedCategories[local.id]?.let { it.name == local.name && it.color == local.color } == true }) {
        "共有開始応答のカテゴリが一致しません"
    }
    check(
        subscriptions.all { local ->
            savedSubscriptions[local.id]?.let {
                it.serviceName == local.serviceName && it.billingCycle == local.billingCycle &&
                    it.amount == local.amount && it.currency == local.currency &&
                    it.categoryId == local.categoryId && it.status == local.status
            } == true
        },
    ) { "共有開始応答のサブスクリプションが一致しません" }
}

private fun SharingUploadCategoryEntity.toSnapshot() =
    SharingCategorySnapshot(
        id,
        name,
        color,
        server_revision ?: 1,
        created_at ?: 0,
        updated_at ?: 0,
    )

private fun SharingUploadSubscriptionEntity.toSnapshot() =
    SharingSubscriptionSnapshot(
        id,
        service_name,
        BillingCycle.valueOf(billing_cycle),
        amount,
        Currency.valueOf(currency),
        category_id,
        Status.valueOf(status),
        server_revision ?: 1,
        created_at,
        updated_at,
    )
