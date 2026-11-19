package com.simplesubscriptionmanager.service

import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetSnapshotStore
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetPayload
import com.simplesubscriptionmanager.network.PresetVersionResponse
import com.simplesubscriptionmanager.network.PresetsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PresetSynchronizerTest {
    private val today = LocalDate.of(2026, 8, 29)
    private val payload =
        PresetPayload(
            serviceId = "video",
            serviceName = "動画",
            planId = "standard",
            planName = "",
            category = "動画配信",
            monthlyPrice = 0,
            annualPrice = null,
            currency = "JPY",
        )

    @Test
    fun `first launch checks version and downloads master`() =
        runTest {
            val api = FakeApi(version = 10, master = PresetsResponse(10, listOf(payload)))
            val repository = FakeSnapshotStore()
            val preferences = FakeSyncStateStore()

            val result = synchronizer(api, repository, preferences).synchronize()

            assertEquals(PresetSyncOutcome.UPDATED, result.getOrThrow())
            assertEquals(listOf("version", "master"), api.calls)
            assertEquals(10L, repository.version)
            assertEquals(1, repository.presets.size)
            assertEquals(today.toString(), preferences.date)
        }

    @Test
    fun `second launch on same local date makes no request`() =
        runTest {
            val api = FakeApi(version = 10)
            val repository = FakeSnapshotStore(version = 9)
            val preferences = FakeSyncStateStore(today.toString())

            val result = synchronizer(api, repository, preferences).synchronize()

            assertEquals(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED, result.getOrThrow())
            assertTrue(api.calls.isEmpty())
            assertEquals(9L, repository.version)
        }

    @Test
    fun `date change checks version again`() =
        runTest {
            val api = FakeApi(version = 10, master = PresetsResponse(10, listOf(payload)))
            val repository = FakeSnapshotStore(version = 10)
            val preferences = FakeSyncStateStore(today.minusDays(1).toString())

            assertEquals(PresetSyncOutcome.UP_TO_DATE, synchronizer(api, repository, preferences).synchronize().getOrThrow())
            assertEquals(listOf("version"), api.calls)
            assertEquals(today.toString(), preferences.date)
        }

    @Test
    fun `same server version does not download master`() =
        runTest {
            val api = FakeApi(version = 10)
            val repository = FakeSnapshotStore(version = 10)
            val preferences = FakeSyncStateStore()

            assertEquals(PresetSyncOutcome.UP_TO_DATE, synchronizer(api, repository, preferences).synchronize().getOrThrow())
            assertEquals(listOf("version"), api.calls)
        }

    @Test
    fun `newer server version downloads and stores master version`() =
        runTest {
            val api = FakeApi(version = 11, master = PresetsResponse(12, listOf(payload)))
            val repository = FakeSnapshotStore(version = 10)
            val preferences = FakeSyncStateStore()

            assertEquals(PresetSyncOutcome.UPDATED, synchronizer(api, repository, preferences).synchronize().getOrThrow())
            assertEquals(listOf("version", "master"), api.calls)
            assertEquals(12L, repository.version)
        }

    @Test
    fun `master older than advertised version is rejected`() =
        runTest {
            val api = FakeApi(version = 11, master = PresetsResponse(10, listOf(payload)))
            val repository = FakeSnapshotStore(version = 9)
            val preferences = FakeSyncStateStore()

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(9L, repository.version)
        }

    @Test
    fun `version failure keeps old snapshot`() =
        runTest {
            val api = FakeApi(versionFailure = IOException("network"))
            val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
            val preferences = FakeSyncStateStore()

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(9L, repository.version)
            assertEquals(1, repository.presets.size)
            assertEquals(listOf("version"), api.calls)
        }

    @Test
    fun `master failure keeps old snapshot and version`() =
        runTest {
            val api = FakeApi(version = 11, masterFailure = IOException("network"))
            val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
            val preferences = FakeSyncStateStore()

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(9L, repository.version)
            assertEquals("old", repository.presets.single().service_name)
        }

    @Test
    fun `database failure keeps old snapshot and version`() =
        runTest {
            val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)))
            val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()), replaceFailure = IOException("database"))
            val preferences = FakeSyncStateStore()

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(9L, repository.version)
            assertEquals("old", repository.presets.single().service_name)
        }

    @Test
    fun `invalid master payload keeps old snapshot and version`() =
        runTest {
            val invalidPayload = payload.copy(serviceName = "")
            val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(invalidPayload)))
            val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
            val preferences = FakeSyncStateStore()

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(9L, repository.version)
            assertEquals("old", repository.presets.single().service_name)
        }

    @Test
    fun `date read failure makes no api request`() =
        runTest {
            val api = FakeApi(version = 11)
            val repository = FakeSnapshotStore(version = 9)
            val preferences = FakeSyncStateStore(readFailure = IOException("datastore"))

            assertTrue(synchronizer(api, repository, preferences).synchronize().isFailure)
            assertTrue(api.calls.isEmpty())
        }

    @Test
    fun `concurrent synchronize calls do not duplicate requests`() =
        runTest {
            val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)), delayMillis = 100)
            val repository = FakeSnapshotStore(version = 10)
            val preferences = FakeSyncStateStore()
            val synchronizer = synchronizer(api, repository, preferences)

            val first = async { synchronizer.synchronize().getOrThrow() }
            val second = async { synchronizer.synchronize().getOrThrow() }
            advanceUntilIdle()

            assertEquals(setOf(PresetSyncOutcome.UPDATED, PresetSyncOutcome.SKIPPED_IN_PROGRESS), setOf(first.await(), second.await()))
            assertEquals(1, api.calls.count { it == "version" })
            assertEquals(1, api.calls.count { it == "master" })
        }

    @Test
    fun `failed launch can retry on same day and success then skips`() =
        runTest {
            val preferences = FakeSyncStateStore(today.minusDays(1).toString())
            val repository = FakeSnapshotStore(version = 9)
            val failingApi = FakeApi(version = 11, masterFailure = IOException("network"))
            assertTrue(synchronizer(failingApi, repository, preferences).synchronize().isFailure)
            assertEquals(today.minusDays(1).toString(), preferences.date)

            val recoveredApi = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)))
            val retry = synchronizer(recoveredApi, repository, preferences)
            assertEquals(PresetSyncOutcome.UPDATED, retry.synchronize().getOrThrow())
            assertEquals(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED, retry.synchronize().getOrThrow())
            assertEquals(listOf("version", "master"), recoveredApi.calls)
        }

    @Test
    fun `older server version marks success without downloading`() =
        runTest {
            val preferences = FakeSyncStateStore()
            val api = FakeApi(version = 8)
            assertEquals(
                PresetSyncOutcome.UP_TO_DATE,
                synchronizer(api, FakeSnapshotStore(version = 9), preferences).synchronize().getOrThrow(),
            )
            assertEquals(today.toString(), preferences.date)
            assertEquals(listOf("version"), api.calls)
        }

    @Test
    fun `date save failure keeps updated snapshot and only reports to debug logger`() =
        runTest {
            val error = IOException("datastore")
            val preferences = FakeSyncStateStore(markFailure = error)
            val repository = FakeSnapshotStore(version = 9)
            val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)))
            val logged = mutableListOf<Exception>()
            val sync = PresetSynchronizer(api, repository, preferences, fixedClock(), onDateSaveFailure = { logged += it })

            assertEquals(PresetSyncOutcome.UPDATED, sync.synchronize().getOrThrow())
            assertEquals(11L, repository.version)
            assertEquals(1, repository.presets.size)
            assertEquals(null, preferences.date)
            assertEquals(listOf(error), logged)
            assertEquals(PresetSyncOutcome.UP_TO_DATE, sync.synchronize().getOrThrow())
            assertEquals(listOf("version", "master", "version"), api.calls)
            assertEquals(listOf(error, error), logged)
        }

    @Test
    fun `completion date is used for both update and up to date check across midnight`() =
        runTest {
            for (storedVersion in listOf(9L, 11L)) {
                var now = Instant.parse("2026-08-29T14:59:00Z")
                val clock =
                    object : Clock() {
                        override fun instant() = now

                        override fun getZone(): ZoneId = ZoneId.of("Asia/Tokyo")

                        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
                    }
                val preferences = FakeSyncStateStore()
                val repository = FakeSnapshotStore(version = storedVersion)
                val api =
                    object : PresetApi {
                        override suspend fun getPresetVersion(): PresetVersionResponse {
                            assertEquals(null, preferences.date)
                            now = Instant.parse("2026-08-29T15:01:00Z")
                            return PresetVersionResponse(11)
                        }

                        override suspend fun getPresets(): PresetsResponse {
                            assertEquals(null, preferences.date)
                            return PresetsResponse(11, listOf(payload))
                        }
                    }
                val sync = PresetSynchronizer(api, repository, preferences, clock)
                assertTrue(sync.synchronize().isSuccess)
                assertEquals("2026-08-30", preferences.date)
                assertEquals(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED, sync.synchronize().getOrThrow())
            }
        }

    @Test
    fun `concurrent call does not retry failed in flight sync but later launch can`() =
        runTest {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val preferences = FakeSyncStateStore()
            val repository = FakeSnapshotStore(version = 9)
            val api =
                object : PresetApi {
                    override suspend fun getPresetVersion(): PresetVersionResponse {
                        started.complete(Unit)
                        release.await()
                        throw IOException("network")
                    }

                    override suspend fun getPresets(): PresetsResponse = error("unexpected master")
                }
            val first = async { PresetSynchronizer(api, repository, preferences, fixedClock()).synchronize() }
            started.await()
            assertEquals(
                PresetSyncOutcome.SKIPPED_IN_PROGRESS,
                PresetSynchronizer(api, repository, preferences, fixedClock()).synchronize().getOrThrow(),
            )
            release.complete(Unit)
            assertTrue(first.await().isFailure)
            assertEquals(null, preferences.date)
            assertEquals(
                PresetSyncOutcome.UP_TO_DATE,
                synchronizer(FakeApi(version = 9), repository, preferences).synchronize().getOrThrow(),
            )
        }

    @Test
    fun `cancellation keeps date unchanged and releases synchronization lock`() =
        runTest {
            val preferences = FakeSyncStateStore()
            val repository = FakeSnapshotStore(version = 9)
            try {
                synchronizer(FakeApi(versionFailure = CancellationException("cancelled")), repository, preferences).synchronize()
                org.junit.Assert.fail("Cancellation must propagate")
            } catch (_: CancellationException) {
                assertEquals(null, preferences.date)
            }
            assertEquals(
                PresetSyncOutcome.UP_TO_DATE,
                synchronizer(FakeApi(version = 9), repository, preferences).synchronize().getOrThrow(),
            )
        }

    private fun synchronizer(
        api: FakeApi,
        repository: FakeSnapshotStore,
        preferences: FakeSyncStateStore,
    ) = PresetSynchronizer(api, repository, preferences, fixedClock(), onDateSaveFailure = {})

    private fun existingPreset() = PresetEntity("old-service", "old-plan", "old", "", "other", 100, null, "JPY")

    private class FakeApi(
        private val version: Long = 1,
        private val master: PresetsResponse? = null,
        private val versionFailure: Exception? = null,
        private val masterFailure: Exception? = null,
        private val delayMillis: Long = 0,
    ) : PresetApi {
        val calls = mutableListOf<String>()

        override suspend fun getPresetVersion(): PresetVersionResponse {
            calls += "version"
            if (delayMillis > 0) delay(delayMillis)
            versionFailure?.let { throw it }
            return PresetVersionResponse(version)
        }

        override suspend fun getPresets(): PresetsResponse {
            calls += "master"
            masterFailure?.let { throw it }
            return master ?: PresetsResponse(version, emptyList())
        }
    }

    private class FakeSnapshotStore(
        var version: Long? = null,
        var presets: List<PresetEntity> = emptyList(),
        private val replaceFailure: Exception? = null,
    ) : PresetSnapshotStore {
        override suspend fun currentVersion(): Long? = version

        override suspend fun replaceSnapshot(
            version: Long,
            presets: List<PresetEntity>,
        ): Result<Unit> {
            replaceFailure?.let { return Result.failure(it) }
            this.version = version
            this.presets = presets
            return Result.success(Unit)
        }
    }

    private fun fixedClock(): Clock = Clock.fixed(Instant.parse("2026-08-29T03:00:00Z"), ZoneId.of("Asia/Tokyo"))

    private class FakeSyncStateStore(
        var date: String? = null,
        private val markFailure: Exception? = null,
        private val readFailure: Exception? = null,
    ) : PresetSyncStateStore {
        override suspend fun lastVersionCheckLocalDate(): String? {
            readFailure?.let { throw it }
            return date
        }

        override suspend fun markVersionCheckDate(date: LocalDate) {
            markFailure?.let { throw it }
            this.date = date.toString()
        }
    }
}
