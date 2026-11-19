package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingMemberSnapshot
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
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingSnapshotApi
import com.simplesubscriptionmanager.network.SharingStartApi
import com.simplesubscriptionmanager.network.SharingStartResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingStartCoordinatorTest {
    private val workspaceId = "11111111-1111-4111-8111-111111111111"
    private val uploadId = "22222222-2222-4222-8222-222222222222"
    private val categoryId = "33333333-3333-4333-8333-333333333333"
    private val subscriptionId = "44444444-4444-4444-8444-444444444444"
    private val operation =
        SharingOperationEntity(
            operation_type = SharingOperationType.START_UPLOAD.name,
            create_mutation_id = "55555555-5555-4555-8555-555555555555",
            upload_id = null,
            checksum = "sha256:checksum",
            category_chunk_count = 1,
            subscription_chunk_count = 1,
            activate_mutation_id = "66666666-6666-4666-8666-666666666666",
            created_at = 1,
        )

    @Test
    fun successfulStartUsesPersistedMutationIdsAndAppliesOwnerSnapshot() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot())
            val result = SharingStartCoordinator(api, store).start(SharingConsent("sharing-consent-v1", 10))

            assertTrue(result.isSuccess)
            assertEquals(listOf(operation.create_mutation_id), api.createMutationIds)
            assertEquals(listOf("77777777-7777-4777-8777-777777777777", "88888888-8888-4888-8888-888888888888"), api.chunkMutationIds)
            assertEquals(listOf(operation.activate_mutation_id), api.activateMutationIds)
            assertEquals(SharingRole.OWNER, store.applied?.role)
            assertTrue(store.completed)
        }

    @Test
    fun responseLossKeepsOperationAndRetryReusesSameMutationIds() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot(), failActivateOnce = true)
            val coordinator = SharingStartCoordinator(api, store)

            assertFalse(coordinator.start(SharingConsent("sharing-consent-v1", 10)).isSuccess)
            assertEquals(null, store.applied)
            assertTrue(store.operation != null)
            assertTrue(coordinator.start(SharingConsent("sharing-consent-v1", 10)).isSuccess)
            assertEquals(2, api.activateMutationIds.size)
            assertEquals(api.activateMutationIds[0], api.activateMutationIds[1])
        }

    @Test
    fun invalidSnapshotClearsUploadSoItIsNotRetried() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot(), invalidSnapshotOnActivate = true)
            val coordinator = SharingStartCoordinator(api, store)

            assertFalse(coordinator.start(SharingConsent("sharing-consent-v1", 10)).isSuccess)
            assertEquals(null, store.operation)
            assertTrue(store.recoveryCleared)
            assertEquals(1, api.activateMutationIds.size)
        }

    @Test
    fun countValidationFailsBeforeAnyNetworkCall() =
        runTest {
            val store = FakeStartStore(operation, tooManyItems = true)
            val api = FakeStartApi(snapshot())
            val result = SharingStartCoordinator(api, store).start(SharingConsent("sharing-consent-v1", 10))

            assertTrue(result.isFailure)
            assertTrue(api.createMutationIds.isEmpty())
            assertEquals(null, store.applied)
        }

    @Test
    fun chunkResponseLossRetriesOnlyUnknownChunkWithSameMutationId() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot(), failSubscriptionChunkOnce = true)
            val coordinator = SharingStartCoordinator(api, store)

            assertTrue(coordinator.start(SharingConsent("sharing-consent-v1", 10)).isFailure)
            assertEquals(null, store.applied)
            assertTrue(coordinator.start(SharingConsent("sharing-consent-v1", 10)).isSuccess)
            assertEquals(
                listOf(
                    "77777777-7777-4777-8777-777777777777",
                    "88888888-8888-4888-8888-888888888888",
                    "88888888-8888-4888-8888-888888888888",
                ),
                api.chunkMutationIds,
            )
        }

    @Test
    fun activationWithMissingUploadedItemKeepsLocalDataAndPendingOperation() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot().copy(subscriptions = emptyList()))

            assertTrue(SharingStartCoordinator(api, store).start(SharingConsent("sharing-consent-v1", 10)).isFailure)
            assertEquals(null, store.applied)
            assertTrue(store.operation != null)
        }

    @Test
    fun confirmedExpiredUploadClearsOnlyRecoveryData() =
        runTest {
            val expired = operation.copy(workspace_id = workspaceId, upload_id = uploadId, expires_at = 1_000)
            val store = FakeStartStore(expired)
            val api = FakeStartApi(snapshot(), rejectChunkAsIncomplete = true)

            val result =
                SharingStartCoordinator(api, store, snapshotApi = FakeSnapshotApi(null), clock = { 1_000 + 11 * 60 * 1_000L })
                    .start(SharingConsent("sharing-consent-v1", 10))

            assertTrue(result.isFailure)
            assertEquals(null, store.operation)
            assertEquals(null, store.applied)
            assertTrue(store.recoveryCleared)
        }

    @Test
    fun ambiguousIncompleteBeforeExpiryRetainsRecoveryData() =
        runTest {
            val store = FakeStartStore(operation.copy(workspace_id = workspaceId, upload_id = uploadId, expires_at = 1_000))
            val api = FakeStartApi(snapshot(), rejectChunkAsIncomplete = true)

            assertTrue(
                SharingStartCoordinator(api, store, snapshotApi = FakeSnapshotApi(null), clock = {
                    999
                }).start(SharingConsent("sharing-consent-v1", 10)).isFailure,
            )
            assertTrue(store.operation != null)
            assertFalse(store.recoveryCleared)
        }

    @Test
    fun expiredActivationResponseLossRecoversActiveWorkspaceBeforeClearingUpload() =
        runTest {
            val store = FakeStartStore(operation.copy(workspace_id = workspaceId, upload_id = uploadId, expires_at = 1_000))
            val api = FakeStartApi(snapshot(), rejectChunkAsIncomplete = true)

            val result =
                SharingStartCoordinator(
                    api,
                    store,
                    snapshotApi = FakeSnapshotApi(snapshot()),
                    clock = { 1_000 + 11 * 60 * 1_000L },
                ).start(SharingConsent("sharing-consent-v1", 10))

            assertTrue(result.isSuccess)
            assertEquals(SharingRole.OWNER, store.applied?.role)
            assertTrue(store.completed)
            assertFalse(store.recoveryCleared)
        }

    @Test
    fun failedWorkspaceLookupRetainsUploadForLaterRecovery() =
        runTest {
            val store = FakeStartStore(operation.copy(workspace_id = workspaceId, upload_id = uploadId, expires_at = 1_000))
            val api = FakeStartApi(snapshot(), rejectChunkAsIncomplete = true)
            val unavailable =
                object : SharingSnapshotApi {
                    override suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot =
                        throw SharingApiException(SharingApiFailureKind.RETRYABLE, "offline")
                }

            assertTrue(
                SharingStartCoordinator(
                    api,
                    store,
                    snapshotApi = unavailable,
                    clock = { 1_000 + 11 * 60 * 1_000L },
                ).start(SharingConsent("sharing-consent-v1", 10)).isFailure,
            )
            assertTrue(store.operation != null)
            assertFalse(store.recoveryCleared)
        }

    @Test
    fun lostCreateResponseCanRecoverMatchingActiveWorkspaceAfterReceiptExpiry() =
        runTest {
            val store = FakeStartStore(operation)
            val api = FakeStartApi(snapshot(), startAlreadyMember = true)

            val result =
                SharingStartCoordinator(api, store, snapshotApi = FakeSnapshotApi(snapshot()))
                    .start(SharingConsent("sharing-consent-v1", 10))

            assertTrue(result.isSuccess)
            assertEquals(SharingRole.OWNER, store.applied?.role)
            assertTrue(store.completed)
        }

    private fun snapshot() =
        SharingWorkspaceSnapshot(
            id = workspaceId,
            revision = 1,
            role = SharingRole.OWNER,
            selfMembershipId = "99999999-9999-4999-8999-999999999999",
            members = listOf(SharingMemberSnapshot("99999999-9999-4999-8999-999999999999", SharingRole.OWNER)),
            categories = listOf(SharingCategorySnapshot(categoryId, "動画", "#EF5350", createdAt = 1, updatedAt = 1)),
            subscriptions =
                listOf(
                    SharingSubscriptionSnapshot(
                        subscriptionId,
                        "Example",
                        BillingCycle.MONTHLY,
                        980,
                        Currency.JPY,
                        categoryId,
                        Status.ACTIVE,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                ),
        )
}

private class FakeSnapshotApi(
    private val snapshot: SharingWorkspaceSnapshot?,
) : SharingSnapshotApi {
    override suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot =
        snapshot
            ?: throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "not found", 404, "NOT_FOUND")
}

private class FakeStartStore(
    initial: SharingOperationEntity,
    private val tooManyItems: Boolean = false,
) : SharingStartStore {
    var operation: SharingOperationEntity? = if (tooManyItems) null else initial
    var applied: SharingWorkspaceSnapshot? = null
    var completed = false
    var recoveryCleared = false
    private val chunks =
        mutableListOf(
            SharingUploadChunkEntity(
                SharingUploadKind.CATEGORY.name,
                0,
                "77777777-7777-4777-8777-777777777777",
                SharingUploadChunkState.PENDING.name,
            ),
            SharingUploadChunkEntity(
                SharingUploadKind.SUBSCRIPTION.name,
                0,
                "88888888-8888-4888-8888-888888888888",
                SharingUploadChunkState.PENDING.name,
            ),
        )

    override suspend fun currentState() = null

    override suspend fun pendingOperation(): SharingOperationEntity? = operation

    override suspend fun beginStartUpload(): Result<SharingOperationEntity> =
        if (tooManyItems) Result.failure(IllegalStateException("limit")) else Result.success(operation!!)

    override suspend fun recordStartUploadResponse(
        workspaceId: String,
        uploadId: String,
        expiresAt: Long,
    ): Result<Unit> {
        operation = operation!!.copy(workspace_id = workspaceId, upload_id = uploadId, expires_at = expiresAt)
        return Result.success(Unit)
    }

    override suspend fun uploadCategories(): List<SharingUploadCategoryEntity> =
        listOf(SharingUploadCategoryEntity("33333333-3333-4333-8333-333333333333", "動画", "#EF5350", created_at = 1, updated_at = 1))

    override suspend fun uploadSubscriptions(): List<SharingUploadSubscriptionEntity> =
        listOf(
            SharingUploadSubscriptionEntity(
                "44444444-4444-4444-8444-444444444444",
                "Example",
                "MONTHLY",
                980,
                "JPY",
                "33333333-3333-4333-8333-333333333333",
                "ACTIVE",
                1,
                1,
            ),
        )

    override suspend fun uploadChunks(): List<SharingUploadChunkEntity> = chunks.toList()

    override suspend fun markUploadChunk(
        kind: String,
        index: Int,
        state: SharingUploadChunkState,
    ): Result<Unit> {
        val position = chunks.indexOfFirst { it.kind == kind && it.chunk_index == index }
        chunks[position] = chunks[position].copy(state = state.name)
        return Result.success(Unit)
    }

    override suspend fun clearExpiredStartUpload(createMutationId: String): Result<Unit> {
        assertEquals(operation?.create_mutation_id, createMutationId)
        operation = null
        recoveryCleared = true
        return Result.success(Unit)
    }

    override suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit> {
        applied = snapshot
        completed = completedOperation
        return Result.success(Unit)
    }
}

private class FakeStartApi(
    private val snapshot: SharingWorkspaceSnapshot,
    private val failActivateOnce: Boolean = false,
    private val failSubscriptionChunkOnce: Boolean = false,
    private val rejectChunkAsIncomplete: Boolean = false,
    private val startAlreadyMember: Boolean = false,
    private val invalidSnapshotOnActivate: Boolean = false,
) : SharingStartApi {
    val createMutationIds = mutableListOf<String>()
    val chunkMutationIds = mutableListOf<String>()
    val activateMutationIds = mutableListOf<String>()
    private var activateCalls = 0
    private var subscriptionChunkCalls = 0

    override suspend fun startWorkspace(
        categoryCount: Int,
        subscriptionCount: Int,
        checksum: String,
        mutationId: String,
    ): SharingStartResponse {
        createMutationIds += mutationId
        if (startAlreadyMember) throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "already member", 409, "ALREADY_MEMBER")
        return SharingStartResponse("11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222", 9_007_199_254_740_000)
    }

    override suspend fun uploadCategoryChunk(
        workspaceId: String,
        uploadId: String,
        chunkIndex: Int,
        body: String,
        mutationId: String,
    ) {
        chunkMutationIds += mutationId
        if (rejectChunkAsIncomplete) {
            throw SharingApiException(
                SharingApiFailureKind.NON_RETRYABLE,
                "Upload incomplete",
                409,
                "UPLOAD_INCOMPLETE",
            )
        }
    }

    override suspend fun uploadSubscriptionChunk(
        workspaceId: String,
        uploadId: String,
        chunkIndex: Int,
        body: String,
        mutationId: String,
    ) {
        chunkMutationIds += mutationId
        subscriptionChunkCalls++
        if (failSubscriptionChunkOnce && subscriptionChunkCalls == 1) error("response lost")
    }

    override suspend fun activate(
        workspaceId: String,
        uploadId: String,
        mutationId: String,
    ): SharingWorkspaceSnapshot {
        activateMutationIds += mutationId
        activateCalls++
        if (invalidSnapshotOnActivate) {
            throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "invalid snapshot", 500, "INVALID_SNAPSHOT")
        }
        if (failActivateOnce && activateCalls == 1) error("response lost")
        return snapshot.copy(
            members =
                listOf(
                    com.simplesubscriptionmanager.data.SharingMemberSnapshot("99999999-9999-4999-8999-999999999999", SharingRole.OWNER),
                ),
        )
    }
}
