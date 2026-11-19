package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingLifecycleState
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingSnapshotApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingCoordinatorTest {
    @Test
    fun `local only state never calls sharing api`() =
        runTest {
            val api = FakeApi()
            val coordinator = SharingCoordinator(api, FakeStore(null))

            val result = coordinator.synchronize()

            assertEquals(SharingSyncOutcome.SKIPPED_LOCAL_ONLY, result.outcome)
            assertEquals(0, api.calls)
        }

    @Test
    fun `shared state fetches and applies complete snapshot`() =
        runTest {
            val api = FakeApi()
            val store = FakeStore(sharedState())
            val coordinator = SharingCoordinator(api, store)

            val result = coordinator.synchronize()

            assertEquals(SharingSyncOutcome.SUCCESS, result.outcome)
            assertEquals(1, api.calls)
            assertEquals(api.snapshot, store.applied)
        }

    @Test
    fun `concurrent calls wait for one request and receive the same result`() =
        runTest {
            val api = FakeApi(delayMillis = 100)
            val coordinator = SharingCoordinator(api, FakeStore(sharedState()))

            val first = async { coordinator.synchronize(manual = true) }
            val second = async { coordinator.synchronize(manual = true) }

            assertEquals(first.await(), second.await())
            assertEquals(1, api.calls)
        }

    @Test
    fun `automatic sync is suppressed for thirty seconds but manual sync is forced`() =
        runTest {
            var now = 1_000L
            val api = FakeApi()
            val coordinator = SharingCoordinator(api, FakeStore(sharedState()), clock = { now })

            assertEquals(SharingSyncOutcome.SUCCESS, coordinator.synchronize().outcome)
            now += 29_999L
            assertEquals(SharingSyncOutcome.SKIPPED_RECENT, coordinator.synchronize().outcome)
            assertEquals(SharingSyncOutcome.SUCCESS, coordinator.synchronize(manual = true).outcome)
            assertEquals(2, api.calls)
        }

    @Test
    fun `foreground sync starts after five minutes and startup uses automatic sync`() =
        runTest {
            var now = 1_000L
            val api = FakeApi()
            val coordinator = SharingCoordinator(api, FakeStore(sharedState()), clock = { now })

            assertEquals(SharingSyncOutcome.SUCCESS, coordinator.startup().outcome)
            coordinator.onBackground()
            now += 4 * 60 * 1000L
            assertEquals(SharingSyncOutcome.SKIPPED_RECENT, coordinator.onForeground().outcome)
            now += 60 * 1000L
            assertEquals(SharingSyncOutcome.SUCCESS, coordinator.onForeground().outcome)
            assertEquals(2, api.calls)
        }

    @Test
    fun `offline sync is suppressed and mutation availability explains why`() =
        runTest {
            val coordinator =
                SharingCoordinator(
                    FakeApi(),
                    FakeStore(sharedState()),
                    networkAvailable = { false },
                )

            assertEquals(SharingSyncOutcome.OFFLINE, coordinator.synchronize().outcome)
            assertFalse(coordinator.canMutate().allowed)
            assertTrue(coordinator.canMutate().reason!!.contains("オフライン"))
        }

    @Test
    fun `revocation error is emitted without clearing cached state`() =
        runTest {
            val api =
                FakeApi(
                    failure = SharingApiException(SharingApiFailureKind.REVOCATION, "Sharing API request failed", 410),
                )
            val store = FakeStore(sharedState())
            val coordinator = SharingCoordinator(api, store)

            val result = coordinator.synchronize()
            val event = coordinator.revocationEvents.first()

            assertEquals(SharingSyncOutcome.REVOKED, result.outcome)
            assertEquals(410, event.statusCode)
            assertEquals(null, store.applied)
        }

    @Test
    fun `retryable failure leaves the last complete snapshot in place`() =
        runTest {
            val api =
                FakeApi(
                    failure = SharingApiException(SharingApiFailureKind.RETRYABLE, "Sharing API request failed", 503),
                )
            val store = FakeStore(sharedState())
            val coordinator = SharingCoordinator(api, store)

            val result = coordinator.synchronize()

            assertEquals(SharingSyncOutcome.FAILED, result.outcome)
            assertEquals(SharingApiFailureKind.RETRYABLE, result.error?.kind)
            assertEquals(null, store.applied)
        }

    @Test
    fun `snapshot for another workspace cannot replace cached data`() =
        runTest {
            val api = FakeApi()
            val store = FakeStore(sharedState().copy(workspace_id = "ffffffff-ffff-4fff-8fff-ffffffffffff"))
            val coordinator = SharingCoordinator(api, store)

            val result = coordinator.synchronize()

            assertEquals(SharingSyncOutcome.FAILED, result.outcome)
            assertEquals(SharingApiFailureKind.INVALID_RESPONSE, result.error?.kind)
            assertEquals(null, store.applied)
        }

    private fun sharedState() =
        SharingStateEntity(
            workspace_id = "00000000-0000-4000-8000-000000000010",
            role = SharingRole.OWNER.name,
            workspace_revision = 1,
            lifecycle_state = SharingLifecycleState.SHARED_OWNER.name,
            self_membership_id = "00000000-0000-4000-8000-000000000001",
        )

    private class FakeApi(
        private val delayMillis: Long = 0,
        private val failure: SharingApiException? = null,
    ) : SharingSnapshotApi {
        var calls = 0
        val snapshot =
            SharingWorkspaceSnapshot(
                id = "00000000-0000-4000-8000-000000000010",
                revision = 2,
                role = SharingRole.OWNER,
                members =
                    listOf(
                        com.simplesubscriptionmanager.data.SharingMemberSnapshot(
                            "00000000-0000-4000-8000-000000000001",
                            SharingRole.OWNER,
                        ),
                    ),
                categories = emptyList(),
                subscriptions = emptyList(),
            )

        override suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot {
            calls++
            if (delayMillis > 0) delay(delayMillis)
            failure?.let { throw it }
            return snapshot
        }
    }

    private class FakeStore(
        private val state: SharingStateEntity?,
    ) : SharingSyncStore {
        var applied: SharingWorkspaceSnapshot? = null

        override suspend fun currentState() = state

        override suspend fun applySnapshot(
            snapshot: SharingWorkspaceSnapshot,
            completedOperation: Boolean,
        ): Result<Unit> {
            applied = snapshot
            return Result.success(Unit)
        }
    }
}
