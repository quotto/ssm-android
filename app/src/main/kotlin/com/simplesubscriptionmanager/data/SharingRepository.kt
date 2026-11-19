package com.simplesubscriptionmanager.data

import androidx.room.withTransaction
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import java.util.UUID

private const val UPLOAD_CHUNK_SIZE = 100

class SharingRepository(
    private val database: AppDatabase,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : com.simplesubscriptionmanager.service.SharingSyncStore,
    com.simplesubscriptionmanager.service.SharingStartStore,
    com.simplesubscriptionmanager.service.SharingJoinStore,
    com.simplesubscriptionmanager.service.SharingCrudStore,
    com.simplesubscriptionmanager.service.SharingLifecycleStore {
    private val subscriptionDao = database.subscriptionDao()
    private val categoryDao = database.categoryDao()
    private val sharingDao = database.sharingDao()

    override suspend fun currentState(): SharingStateEntity? = sharingDao.getState()

    suspend fun currentCategorySnapshot(id: String): SharingCategorySnapshot? =
        categoryDao.findAllEntities().firstOrNull { it.id == id }?.toSharingSnapshot()

    suspend fun currentSubscriptionSnapshot(id: String): SharingSubscriptionSnapshot? = subscriptionDao.findById(id)?.toSharingSnapshot()

    suspend fun currentMembers(): List<SharingMemberEntity> = sharingDao.getMembers()

    override suspend fun pendingOperation(): SharingOperationEntity? = sharingDao.getOperation()

    override suspend fun pendingJoinOperation(): SharingOperationEntity? = sharingDao.getOperation()

    override suspend fun pendingCrudOperation(): SharingOperationEntity? =
        sharingDao.getOperation()?.takeIf {
            it.operation_type.startsWith("CRUD_")
        }

    override suspend fun pendingLifecycleOperation(): SharingOperationEntity? =
        sharingDao.getOperation()?.takeIf {
            it.operation_type == SharingOperationType.LEAVE.name || it.operation_type == SharingOperationType.CLOUD_DELETE.name ||
                it.operation_type == SharingOperationType.REMOVE_MEMBER.name || it.operation_type == SharingOperationType.UPDATE_MEMBER.name
        }

    override suspend fun beginLifecycleOperation(
        type: String,
        targetMembershipId: String?,
        expectedRevision: Long?,
        requestBody: String?,
    ): Result<SharingOperationEntity> =
        runCatching {
            database.withTransaction {
                val state = sharingDao.getState() ?: error("共有中ではありません")
                check(sharingDao.getOperation() == null) { "別の共有操作が進行中です" }
                val operationType = SharingOperationType.valueOf(type)
                require(
                    operationType in
                        setOf(
                            SharingOperationType.UPDATE_MEMBER,
                            SharingOperationType.REMOVE_MEMBER,
                            SharingOperationType.LEAVE,
                            SharingOperationType.CLOUD_DELETE,
                        ),
                )
                targetMembershipId?.let { SharingSnapshotValidator.requireUuid(it, "membership ID") }
                expectedRevision?.let { SharingSnapshotValidator.requireRevision(it, "workspace revision") }
                val mutationId = idGenerator()
                sharingDao.upsertOperation(
                    SharingOperationEntity(
                        operation_type = type,
                        workspace_id = state.workspace_id,
                        target_item_id = targetMembershipId,
                        expected_workspace_revision = expectedRevision,
                        delete_mutation_id = mutationId,
                        request_body = requestBody,
                        created_at = System.currentTimeMillis(),
                    ),
                )
            }
            sharingDao.getOperation() ?: error("共有操作を保存できませんでした")
        }

    override suspend fun clearLifecycleOperation(mutationId: String): Result<Unit> =
        runCatching {
            database.withTransaction {
                val op = sharingDao.getOperation() ?: return@withTransaction
                check(op.delete_mutation_id == mutationId || op.item_mutation_id == mutationId) { "共有操作が変更されました" }
                sharingDao.deleteOperation()
            }
        }

    override suspend fun returnOwnerToLocalOnly(): Result<Unit> =
        runCatching {
            database.withTransaction {
                database.openHelper.writableDatabase.execSQL("UPDATE subscriptions SET server_revision = NULL")
                database.openHelper.writableDatabase.execSQL("UPDATE categories SET server_revision = NULL")
                sharingDao.deleteState()
                sharingDao.deleteMembers()
                sharingDao.deleteOperation()
            }
        }

    override suspend fun resetSharedDataAfterRevocation(): Result<Unit> =
        runCatching {
            database.withTransaction {
                subscriptionDao.deleteAll()
                categoryDao.deleteAll()
                sharingDao.deleteState()
                sharingDao.deleteMembers()
                sharingDao.clearOperationAndUploads()
                categoryDao.insertAll(INITIAL_CATEGORIES)
            }
        }

    override suspend fun beginCrudOperation(
        type: SharingOperationType,
        targetItemId: String?,
        expectedRevision: Long?,
        requestBody: String,
    ): Result<SharingOperationEntity> =
        runCatching {
            require(type.name.startsWith("CRUD_")) { "CRUD操作ではありません" }
            targetItemId?.let { SharingSnapshotValidator.requireUuid(it, "item ID") }
            expectedRevision?.let { SharingSnapshotValidator.requireRevision(it, "expected revision") }
            require(requestBody.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "request bodyが大きすぎます" }
            database.withTransaction {
                val state = sharingDao.getState() ?: error("共有中ではありません")
                check(sharingDao.getOperation() == null) { "別の共有操作が進行中です" }
                sharingDao.upsertOperation(
                    SharingOperationEntity(
                        operation_type = type.name,
                        workspace_id = state.workspace_id,
                        target_item_id = targetItemId,
                        item_mutation_id = idGenerator(),
                        expected_item_revision = expectedRevision,
                        request_body = requestBody,
                        created_at = System.currentTimeMillis(),
                    ),
                )
            }
            sharingDao.getOperation() ?: error("共有CRUD操作を保存できませんでした")
        }

    override suspend fun clearCrudOperation(mutationId: String): Result<Unit> =
        runCatching {
            database.withTransaction {
                val operation = sharingDao.getOperation() ?: return@withTransaction
                check(operation.operation_type.startsWith("CRUD_") && operation.item_mutation_id == mutationId) {
                    "共有CRUD操作が変更されました"
                }
                sharingDao.deleteOperation()
            }
        }

    override suspend fun beginJoin(): Result<SharingOperationEntity> =
        runCatching {
            database.withTransaction {
                check(sharingDao.getState() == null) { "すでに共有中です" }
                check(sharingDao.getOperation() == null) { "別の共有操作が進行中です" }
                sharingDao.upsertOperation(
                    SharingOperationEntity(
                        operation_type = SharingOperationType.JOIN.name,
                        item_mutation_id = idGenerator(),
                        created_at = System.currentTimeMillis(),
                    ),
                )
            }
            sharingDao.getOperation() ?: error("参加操作を保存できませんでした")
        }

    override suspend fun clearJoin(): Result<Unit> =
        runCatching {
            database.withTransaction {
                check(sharingDao.getState() == null) { "すでに共有中です" }
                val operation = sharingDao.getOperation() ?: return@withTransaction
                check(operation.operation_type == SharingOperationType.JOIN.name) { "参加操作ではありません" }
                sharingDao.deleteOperation()
            }
        }

    override suspend fun uploadChunks(): List<SharingUploadChunkEntity> = sharingDao.getUploadChunks()

    override suspend fun uploadCategories(): List<SharingUploadCategoryEntity> = sharingDao.getUploadCategories()

    override suspend fun uploadSubscriptions(): List<SharingUploadSubscriptionEntity> = sharingDao.getUploadSubscriptions()

    override suspend fun markUploadChunk(
        kind: String,
        index: Int,
        state: SharingUploadChunkState,
    ): Result<Unit> =
        runCatching {
            check(sharingDao.updateUploadChunkState(kind, index, state.name) == 1) { "アップロード進捗を保存できませんでした" }
        }

    override suspend fun clearExpiredStartUpload(createMutationId: String): Result<Unit> =
        runCatching {
            database.withTransaction {
                val operation = sharingDao.getOperation()
                check(
                    operation?.operation_type == SharingOperationType.START_UPLOAD.name &&
                        operation.create_mutation_id == createMutationId,
                ) { "共有開始操作が変更されました" }
                sharingDao.clearOperationAndUploads()
            }
        }

    /**
     * Roomのトランザクション境界をRepositoryに集約し、完全検証済みsnapshotだけを置換する。
     */
    override suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit> {
        SharingSnapshotValidator.validate(snapshot).getOrElse { return Result.failure(it) }
        val selfMembershipId =
            snapshot.selfMembershipId
                ?: return Result.failure(IllegalArgumentException("要求者のmembership情報がありません"))
        return runCatching {
            database.withTransaction {
                val currentRevision = sharingDao.getState()?.workspace_revision
                if (currentRevision != null && snapshot.revision < currentRevision) {
                    check(!completedOperation) { "CRUD完了後のsnapshotが現在より古いです" }
                    return@withTransaction
                }
                subscriptionDao.deleteAll()
                categoryDao.deleteAll()
                categoryDao.insertAll(
                    snapshot.categories.map { category ->
                        CategoryEntity(
                            id = category.id,
                            name = category.name,
                            color = category.color,
                            server_revision = category.revision,
                            created_at = category.createdAt,
                            updated_at = category.updatedAt,
                        )
                    },
                )
                subscriptionDao.insertAll(
                    snapshot.subscriptions.map { subscription ->
                        SubscriptionEntity(
                            id = subscription.id,
                            service_name = subscription.serviceName,
                            billing_cycle = subscription.billingCycle.name,
                            amount = subscription.amount,
                            currency = subscription.currency.name,
                            category_id = subscription.categoryId,
                            status = subscription.status.name,
                            created_at = subscription.createdAt,
                            updated_at = subscription.updatedAt,
                            server_revision = subscription.revision,
                        )
                    },
                )
                sharingDao.deleteMembers()
                sharingDao.insertMembers(
                    snapshot.members.map { member ->
                        SharingMemberEntity(member.membershipId, member.role.name, member.label)
                    },
                )
                sharingDao.upsertState(
                    SharingStateEntity(
                        workspace_id = snapshot.id,
                        role = snapshot.role.name,
                        workspace_revision = snapshot.revision,
                        lifecycle_state =
                            when (snapshot.role) {
                                SharingRole.OWNER -> SharingLifecycleState.SHARED_OWNER.name
                                SharingRole.MEMBER -> SharingLifecycleState.SHARED_MEMBER.name
                            },
                        self_membership_id = selfMembershipId,
                        last_sync_succeeded_at = System.currentTimeMillis(),
                    ),
                )
                if (completedOperation) sharingDao.clearOperationAndUploads()
            }
        }
    }

    suspend fun applySnapshot(snapshot: SharingWorkspaceSnapshot): Result<Unit> = applySnapshot(snapshot, completedOperation = false)

    /** 現在のローカルデータを不変upload表へ複製し、再送に必要な状態を同時保存する。 */
    override suspend fun beginStartUpload(): Result<SharingOperationEntity> =
        beginStartUpload(idGenerator(), idGenerator(), System.currentTimeMillis())

    suspend fun beginStartUpload(
        createMutationId: String,
        activateMutationId: String = idGenerator(),
        now: Long = System.currentTimeMillis(),
    ): Result<SharingOperationEntity> =
        runCatching {
            database.withTransaction {
                check(sharingDao.getOperation() == null) { "別の共有操作が進行中です" }
                val categories = categoryDao.findAllEntities()
                val subscriptions = subscriptionDao.findAllEntities()
                SharingLimits.validateCounts(subscriptions.size, categories.size).getOrThrow()
                val snapshot =
                    SharingWorkspaceSnapshot(
                        id = "00000000-0000-4000-8000-000000000000",
                        revision = 1,
                        role = SharingRole.OWNER,
                        members =
                            listOf(
                                SharingMemberSnapshot(
                                    membershipId = "00000000-0000-4000-8000-000000000001",
                                    role = SharingRole.OWNER,
                                ),
                            ),
                        categories = categories.map { it.toSharingSnapshot() },
                        subscriptions = subscriptions.map { it.toSharingSnapshot() },
                    )
                SharingSnapshotValidator.validateUploadItems(snapshot.categories, snapshot.subscriptions).getOrThrow()
                val categoryChunks = categories.chunked(UPLOAD_CHUNK_SIZE)
                val subscriptionChunks = subscriptions.chunked(UPLOAD_CHUNK_SIZE)
                sharingDao.insertUploadCategories(
                    categories.map {
                        SharingUploadCategoryEntity(
                            it.id,
                            it.name,
                            it.color,
                            it.server_revision,
                            it.created_at ?: 0,
                            it.updated_at ?: 0,
                        )
                    },
                )
                sharingDao.insertUploadSubscriptions(
                    subscriptions.map {
                        SharingUploadSubscriptionEntity(
                            it.id,
                            it.service_name,
                            it.billing_cycle,
                            it.amount,
                            it.currency,
                            it.category_id,
                            it.status,
                            it.created_at,
                            it.updated_at,
                            it.server_revision,
                        )
                    },
                )
                val chunks =
                    buildList {
                        categoryChunks.indices.forEach { index ->
                            add(
                                SharingUploadChunkEntity(
                                    SharingUploadKind.CATEGORY.name,
                                    index,
                                    idGenerator(),
                                    SharingUploadChunkState.PENDING.name,
                                ),
                            )
                        }
                        subscriptionChunks.indices.forEach { index ->
                            add(
                                SharingUploadChunkEntity(
                                    SharingUploadKind.SUBSCRIPTION.name,
                                    index,
                                    idGenerator(),
                                    SharingUploadChunkState.PENDING.name,
                                ),
                            )
                        }
                    }
                sharingDao.insertUploadChunks(chunks)
                SharingOperationEntity(
                    operation_type = SharingOperationType.START_UPLOAD.name,
                    create_mutation_id = createMutationId,
                    activate_mutation_id = activateMutationId,
                    upload_id = null,
                    expires_at = null,
                    checksum = snapshot.canonicalChecksum(),
                    category_chunk_count = categoryChunks.size,
                    subscription_chunk_count = subscriptionChunks.size,
                    created_at = now,
                ).also { sharingDao.upsertOperation(it) }
            }
            sharingDao.getOperation() ?: error("共有開始操作を保存できませんでした")
        }

    override suspend fun recordStartUploadResponse(
        workspaceId: String,
        uploadId: String,
        expiresAt: Long,
    ): Result<Unit> =
        runCatching {
            SharingSnapshotValidator.requireUuid(workspaceId, "workspace ID")
            SharingSnapshotValidator.requireUuid(uploadId, "upload ID")
            SharingSnapshotValidator.requireEpochMillis(expiresAt, "expiresAt")
            database.withTransaction {
                val operation =
                    sharingDao.getOperation()
                        ?: error("共有開始操作がありません")
                check(operation.operation_type == SharingOperationType.START_UPLOAD.name) { "共有開始操作ではありません" }
                check(sharingDao.updateStartUploadResponse(workspaceId, uploadId, expiresAt) == 1) {
                    "共有開始操作を更新できませんでした"
                }
            }
        }
}

private fun CategoryEntity.toSharingSnapshot() =
    SharingCategorySnapshot(
        id = id,
        name = name,
        color = color,
        revision = server_revision ?: 1,
        createdAt = created_at ?: 0,
        updatedAt = updated_at ?: 0,
    )

private fun SubscriptionEntity.toSharingSnapshot() =
    SharingSubscriptionSnapshot(
        id = id,
        serviceName = service_name,
        billingCycle = BillingCycle.valueOf(billing_cycle),
        amount = amount,
        currency = Currency.valueOf(currency),
        categoryId = category_id,
        status = Status.valueOf(status),
        revision = server_revision ?: 1,
        createdAt = created_at,
        updatedAt = updated_at,
    )
