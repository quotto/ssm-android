package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.SharingLifecycleState
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingApiFailureKind
import com.simplesubscriptionmanager.network.SharingSnapshotApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val AUTOMATIC_SUPPRESSION_MILLIS = 30_000L
private const val FOREGROUND_SYNC_MILLIS = 5 * 60 * 1_000L

interface SharingSyncStore {
    suspend fun currentState(): SharingStateEntity?

    suspend fun applySnapshot(
        snapshot: SharingWorkspaceSnapshot,
        completedOperation: Boolean,
    ): Result<Unit>
}

enum class SharingSyncOutcome {
    SUCCESS,
    SKIPPED_LOCAL_ONLY,
    SKIPPED_RECENT,
    OFFLINE,
    FAILED,
    REVOKED,
}

data class SharingSyncResult(
    val outcome: SharingSyncOutcome,
    val error: SharingApiException? = null,
)

data class SharingMutationAvailability(
    val allowed: Boolean,
    val reason: String? = null,
)

data class SharingRevocationEvent(
    val statusCode: Int?,
    val code: String?,
)

/** 共有snapshot取得とRoom適用を、起動・復帰・手動更新から一つに集約する。 */
class SharingCoordinator(
    private val api: SharingSnapshotApi,
    private val store: SharingSyncStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val networkAvailable: () -> Boolean = { true },
) {
    private val mutex = Mutex()
    private var inFlight: CompletableDeferred<SharingSyncResult>? = null
    private var lastSuccessfulAt: Long? = null
    private var backgroundAt: Long? = null
    private val _revocationEvents = MutableSharedFlow<SharingRevocationEvent>(replay = 1, extraBufferCapacity = 1)

    val revocationEvents: SharedFlow<SharingRevocationEvent> = _revocationEvents.asSharedFlow()

    suspend fun synchronize(manual: Boolean = false): SharingSyncResult {
        var owner = false
        val deferred =
            mutex.withLock {
                inFlight ?: CompletableDeferred<SharingSyncResult>().also {
                    inFlight = it
                    owner = true
                }
            }
        if (!owner) return deferred.await()

        return try {
            val result = synchronizeOnce(manual)
            deferred.complete(result)
            result
        } catch (error: CancellationException) {
            deferred.cancel(error)
            throw error
        } catch (error: Exception) {
            val result =
                SharingSyncResult(
                    SharingSyncOutcome.FAILED,
                    SharingApiException(
                        SharingApiFailureKind.NON_RETRYABLE,
                        "Sharing synchronization failed",
                    ),
                )
            deferred.complete(result)
            result
        } finally {
            mutex.withLock {
                if (inFlight === deferred) inFlight = null
            }
        }
    }

    suspend fun startup(): SharingSyncResult = synchronize()

    suspend fun manualRefresh(): SharingSyncResult = synchronize(manual = true)

    suspend fun afterMutation(): SharingSyncResult = synchronize(manual = true)

    fun onBackground(now: Long = clock()) {
        backgroundAt = now
    }

    suspend fun onForeground(now: Long = clock()): SharingSyncResult {
        val previous = backgroundAt
        backgroundAt = null
        return if (previous == null || now - previous >= FOREGROUND_SYNC_MILLIS) {
            synchronize()
        } else {
            SharingSyncResult(SharingSyncOutcome.SKIPPED_RECENT)
        }
    }

    suspend fun canMutate(): SharingMutationAvailability {
        val state = store.currentState()
        if (state == null) return SharingMutationAvailability(allowed = true)
        if (!networkAvailable()) {
            return SharingMutationAvailability(false, "オフラインのため共有操作はできません")
        }
        if (state.lifecycle_state == SharingLifecycleState.REVOCATION_PENDING.name) {
            return SharingMutationAvailability(false, "共有解除処理が完了するまで操作できません")
        }
        return SharingMutationAvailability(true)
    }

    private suspend fun synchronizeOnce(manual: Boolean): SharingSyncResult {
        val state = store.currentState() ?: return SharingSyncResult(SharingSyncOutcome.SKIPPED_LOCAL_ONLY)
        if (!manual) {
            val last = lastSuccessfulAt ?: state.last_sync_succeeded_at
            if (last != null && clock() - last in 0 until AUTOMATIC_SUPPRESSION_MILLIS) {
                return SharingSyncResult(SharingSyncOutcome.SKIPPED_RECENT)
            }
        }
        if (!networkAvailable()) return SharingSyncResult(SharingSyncOutcome.OFFLINE)

        return try {
            val snapshot = api.getWorkspaceSnapshot(state.workspace_id)
            SharingSnapshotValidator.validate(snapshot).getOrElse {
                throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
            }
            if (snapshot.id != state.workspace_id) {
                throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
            }
            store.applySnapshot(snapshot, completedOperation = false).getOrElse {
                throw SharingApiException(
                    SharingApiFailureKind.NON_RETRYABLE,
                    "Sharing snapshot could not be saved",
                )
            }
            lastSuccessfulAt = clock()
            SharingSyncResult(SharingSyncOutcome.SUCCESS)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SharingApiException) {
            if (error.kind == SharingApiFailureKind.REVOCATION) {
                _revocationEvents.tryEmit(SharingRevocationEvent(error.statusCode, error.errorCode))
                SharingSyncResult(SharingSyncOutcome.REVOKED, error)
            } else {
                SharingSyncResult(SharingSyncOutcome.FAILED, error)
            }
        } catch (error: Exception) {
            SharingSyncResult(
                SharingSyncOutcome.FAILED,
                SharingApiException(SharingApiFailureKind.RETRYABLE, "Sharing synchronization failed"),
            )
        }
    }
}
