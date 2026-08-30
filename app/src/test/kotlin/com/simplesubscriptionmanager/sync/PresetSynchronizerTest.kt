package com.simplesubscriptionmanager.sync

import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetSnapshotStore
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetPayload
import com.simplesubscriptionmanager.network.PresetVersionResponse
import com.simplesubscriptionmanager.network.PresetsResponse
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PresetSynchronizerTest {
    private val today = LocalDate.of(2026, 8, 29)
    private val payload = PresetPayload(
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
    fun `first launch checks version and downloads master`() = runTest {
        val api = FakeApi(version = 10, master = PresetsResponse(10, listOf(payload)))
        val repository = FakeSnapshotStore()
        val preferences = FakeSyncStateStore()

        val result = synchronizer(api, repository, preferences).synchronize(today)

        assertEquals(PresetSyncOutcome.UPDATED, result.getOrThrow())
        assertEquals(listOf("version", "master"), api.calls)
        assertEquals(10L, repository.version)
        assertEquals(1, repository.presets.size)
        assertEquals(today.toString(), preferences.date)
    }

    @Test
    fun `second launch on same local date makes no request`() = runTest {
        val api = FakeApi(version = 10)
        val repository = FakeSnapshotStore(version = 9)
        val preferences = FakeSyncStateStore(today.toString())

        val result = synchronizer(api, repository, preferences).synchronize(today)

        assertEquals(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED, result.getOrThrow())
        assertTrue(api.calls.isEmpty())
        assertEquals(9L, repository.version)
    }

    @Test
    fun `date change checks version again`() = runTest {
        val api = FakeApi(version = 10, master = PresetsResponse(10, listOf(payload)))
        val repository = FakeSnapshotStore(version = 10)
        val preferences = FakeSyncStateStore(today.minusDays(1).toString())

        assertEquals(PresetSyncOutcome.UP_TO_DATE, synchronizer(api, repository, preferences).synchronize(today).getOrThrow())
        assertEquals(listOf("version"), api.calls)
        assertEquals(today.toString(), preferences.date)
    }

    @Test
    fun `same server version does not download master`() = runTest {
        val api = FakeApi(version = 10)
        val repository = FakeSnapshotStore(version = 10)
        val preferences = FakeSyncStateStore()

        assertEquals(PresetSyncOutcome.UP_TO_DATE, synchronizer(api, repository, preferences).synchronize(today).getOrThrow())
        assertEquals(listOf("version"), api.calls)
    }

    @Test
    fun `newer server version downloads and stores master version`() = runTest {
        val api = FakeApi(version = 11, master = PresetsResponse(12, listOf(payload)))
        val repository = FakeSnapshotStore(version = 10)
        val preferences = FakeSyncStateStore()

        assertEquals(PresetSyncOutcome.UPDATED, synchronizer(api, repository, preferences).synchronize(today).getOrThrow())
        assertEquals(listOf("version", "master"), api.calls)
        assertEquals(12L, repository.version)
    }

    @Test
    fun `version endpoint and master version may differ`() = runTest {
        val api = FakeApi(version = 11, master = PresetsResponse(10, listOf(payload)))
        val repository = FakeSnapshotStore(version = 9)
        val preferences = FakeSyncStateStore()

        assertEquals(PresetSyncOutcome.UPDATED, synchronizer(api, repository, preferences).synchronize(today).getOrThrow())
        assertEquals(10L, repository.version)
    }

    @Test
    fun `version failure keeps old snapshot`() = runTest {
        val api = FakeApi(versionFailure = IOException("network"))
        val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
        val preferences = FakeSyncStateStore()

        assertTrue(synchronizer(api, repository, preferences).synchronize(today).isFailure)
        assertEquals(9L, repository.version)
        assertEquals(1, repository.presets.size)
        assertEquals(listOf("version"), api.calls)
    }

    @Test
    fun `master failure keeps old snapshot and version`() = runTest {
        val api = FakeApi(version = 11, masterFailure = IOException("network"))
        val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
        val preferences = FakeSyncStateStore()

        assertTrue(synchronizer(api, repository, preferences).synchronize(today).isFailure)
        assertEquals(9L, repository.version)
        assertEquals("old", repository.presets.single().service_name)
    }

    @Test
    fun `database failure keeps old snapshot and version`() = runTest {
        val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)))
        val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()), replaceFailure = IOException("database"))
        val preferences = FakeSyncStateStore()

        assertTrue(synchronizer(api, repository, preferences).synchronize(today).isFailure)
        assertEquals(9L, repository.version)
        assertEquals("old", repository.presets.single().service_name)
    }

    @Test
    fun `invalid master payload keeps old snapshot and version`() = runTest {
        val invalidPayload = payload.copy(serviceName = "")
        val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(invalidPayload)))
        val repository = FakeSnapshotStore(version = 9, presets = listOf(existingPreset()))
        val preferences = FakeSyncStateStore()

        assertTrue(synchronizer(api, repository, preferences).synchronize(today).isFailure)
        assertEquals(9L, repository.version)
        assertEquals("old", repository.presets.single().service_name)
    }

    @Test
    fun `date marker failure makes no api request`() = runTest {
        val api = FakeApi(version = 11)
        val repository = FakeSnapshotStore(version = 9)
        val preferences = FakeSyncStateStore(markFailure = IOException("datastore"))

        assertTrue(synchronizer(api, repository, preferences).synchronize(today).isFailure)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `concurrent synchronize calls claim the local date only once`() = runTest {
        val api = FakeApi(version = 11, master = PresetsResponse(11, listOf(payload)), delayMillis = 100)
        val repository = FakeSnapshotStore(version = 10)
        val preferences = FakeSyncStateStore()
        val synchronizer = synchronizer(api, repository, preferences)

        val first = async { synchronizer.synchronize(today).getOrThrow() }
        val second = async { synchronizer.synchronize(today).getOrThrow() }
        advanceUntilIdle()

        assertEquals(setOf(PresetSyncOutcome.UPDATED, PresetSyncOutcome.SKIPPED_ALREADY_CHECKED), setOf(first.await(), second.await()))
        assertEquals(1, api.calls.count { it == "version" })
        assertEquals(1, api.calls.count { it == "master" })
    }

    private fun synchronizer(
        api: FakeApi,
        repository: FakeSnapshotStore,
        preferences: FakeSyncStateStore,
    ) = PresetSynchronizer(api, repository, preferences)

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

        override suspend fun replaceSnapshot(version: Long, presets: List<PresetEntity>): Result<Unit> {
            replaceFailure?.let { return Result.failure(it) }
            this.version = version
            this.presets = presets
            return Result.success(Unit)
        }
    }

    private class FakeSyncStateStore(
        var date: String? = null,
        private val markFailure: Exception? = null,
    ) : PresetSyncStateStore {
        override suspend fun claimVersionCheckDate(date: LocalDate): Boolean {
            return synchronized(this) {
                markFailure?.let { throw it }
                if (this.date == date.toString()) return@synchronized false
                this.date = date.toString()
                true
            }
        }
    }
}
