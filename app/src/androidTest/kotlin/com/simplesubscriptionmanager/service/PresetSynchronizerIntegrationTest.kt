package com.simplesubscriptionmanager.service

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetPayload
import com.simplesubscriptionmanager.network.PresetVersionResponse
import com.simplesubscriptionmanager.network.PresetsResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PresetSynchronizerIntegrationTest {
    private lateinit var database: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var preferences: PreferencesRepository
    private lateinit var file: File
    private val clock = Clock.fixed(Instant.parse("2026-08-29T03:00:00Z"), ZoneId.of("Asia/Tokyo"))
    private val date = LocalDate.of(2026, 8, 29)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        file = File(context.cacheDir, "sync-test-${UUID.randomUUID()}.preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        preferences = PreferencesRepository(store)
    }

    @After
    fun tearDown() {
        database.close()
        scope.cancel()
        file.delete()
    }

    @Test
    fun firstSyncPersistsMasterVersionAndRows() =
        runBlocking {
            val api = FakeApi(3, PresetsResponse(3, listOf(payload())))
            val repository = PresetRepository(database)

            val result = PresetSynchronizer(api, repository, preferences, clock).synchronize()

            assertEquals(PresetSyncOutcome.UPDATED, result.getOrThrow())
            assertEquals(3L, database.presetDao().currentVersion())
            assertEquals(
                "動画",
                database
                    .presetDao()
                    .observeAll()
                    .first()
                    .single()
                    .service_name,
            )
            assertEquals(date.toString(), preferences.lastVersionCheckLocalDate.first())
        }

    @Test
    fun masterFailureKeepsExistingRoomSnapshot() =
        runBlocking {
            val repository = PresetRepository(database)
            val old = PresetEntity("old", "basic", "旧", "", "その他", 100, null, "JPY")
            assertTrue(repository.replaceSnapshot(2, listOf(old)).isSuccess)
            val api = FakeApi(3, masterFailure = IOException("network"))

            assertTrue(PresetSynchronizer(api, repository, preferences, clock).synchronize().isFailure)
            assertEquals(null, preferences.lastVersionCheckLocalDate.first())
            assertEquals(2L, database.presetDao().currentVersion())
            assertEquals(
                "旧",
                database
                    .presetDao()
                    .observeAll()
                    .first()
                    .single()
                    .service_name,
            )
        }

    @Test
    fun concurrentSynchronizersDoNotDuplicateRequests() =
        runBlocking {
            val repository = PresetRepository(database)
            val api = CountingApi()
            val first = PresetSynchronizer(api, repository, preferences, clock)
            val second = PresetSynchronizer(api, repository, preferences, clock)

            val outcomes =
                listOf(
                    async(Dispatchers.Default) { first.synchronize().getOrThrow() },
                    async(Dispatchers.Default) { second.synchronize().getOrThrow() },
                ).map { it.await() }

            assertEquals(1, api.versionCalls.get())
            assertEquals(1, api.masterCalls.get())
            assertEquals(setOf(PresetSyncOutcome.UPDATED, PresetSyncOutcome.SKIPPED_IN_PROGRESS), outcomes.toSet())
        }

    @Test
    fun failureThenNewSynchronizerRetriesAndPersistsSuccess() =
        runBlocking {
            val repository = PresetRepository(database)
            preferences.markVersionCheckDate(date.minusDays(1))
            val failed = FakeApi(3, masterFailure = IOException("network"))
            assertTrue(PresetSynchronizer(failed, repository, preferences, clock).synchronize().isFailure)
            assertEquals(date.minusDays(1).toString(), preferences.lastVersionCheckLocalDate.first())

            val recovered = FakeApi(3, PresetsResponse(3, listOf(payload())))
            assertEquals(
                PresetSyncOutcome.UPDATED,
                PresetSynchronizer(recovered, repository, preferences, clock).synchronize().getOrThrow(),
            )
            assertEquals(date.toString(), preferences.lastVersionCheckLocalDate.first())
            assertEquals(
                PresetSyncOutcome.SKIPPED_ALREADY_CHECKED,
                PresetSynchronizer(failed, repository, preferences, clock).synchronize().getOrThrow(),
            )
        }

    @Test
    fun dateWriteFailureKeepsRoomCommitAndNextLaunchOnlyChecksVersion() =
        runBlocking {
            val repository = PresetRepository(database)
            val failingPreferences =
                object : PresetSyncStateStore by preferences {
                    override suspend fun markVersionCheckDate(date: LocalDate): Unit = throw IOException("datastore")
                }
            val logged = mutableListOf<Exception>()
            val api = FakeApi(3, PresetsResponse(3, listOf(payload())))
            val result = PresetSynchronizer(api, repository, failingPreferences, clock, onDateSaveFailure = { logged += it }).synchronize()
            assertEquals(PresetSyncOutcome.UPDATED, result.getOrThrow())
            assertEquals(3L, database.presetDao().currentVersion())
            assertEquals(
                "動画",
                database
                    .presetDao()
                    .observeAll()
                    .first()
                    .single()
                    .service_name,
            )
            assertEquals(null, preferences.lastVersionCheckLocalDate.first())
            assertEquals(1, logged.size)

            val checkOnly = FakeApi(3, masterFailure = IOException("must not download"))
            assertEquals(
                PresetSyncOutcome.UP_TO_DATE,
                PresetSynchronizer(checkOnly, repository, preferences, clock).synchronize().getOrThrow(),
            )
            assertEquals(date.toString(), preferences.lastVersionCheckLocalDate.first())
        }

    @Test
    fun staleMasterKeepsRoomSnapshotAndPreviousDate() =
        runBlocking {
            val repository = PresetRepository(database)
            repository.replaceSnapshot(2, listOf(PresetEntity("old", "basic", "旧", "", "その他", 100, null, "JPY"))).getOrThrow()
            preferences.markVersionCheckDate(date.minusDays(1))
            val api = FakeApi(4, PresetsResponse(3, listOf(payload())))
            assertTrue(PresetSynchronizer(api, repository, preferences, clock).synchronize().isFailure)
            assertEquals(2L, database.presetDao().currentVersion())
            assertEquals(
                "旧",
                database
                    .presetDao()
                    .observeAll()
                    .first()
                    .single()
                    .service_name,
            )
            assertEquals(date.minusDays(1).toString(), preferences.lastVersionCheckLocalDate.first())
        }

    private fun payload() = PresetPayload("video", "動画", "basic", "", "動画配信", 0, null, "JPY")

    private class FakeApi(
        private val version: Long,
        private val master: PresetsResponse? = null,
        private val masterFailure: Exception? = null,
    ) : PresetApi {
        override suspend fun getPresetVersion() = PresetVersionResponse(version)

        override suspend fun getPresets() = masterFailure?.let { throw it } ?: (master ?: PresetsResponse(version, emptyList()))
    }

    private class CountingApi : PresetApi {
        val versionCalls = AtomicInteger()
        val masterCalls = AtomicInteger()

        override suspend fun getPresetVersion(): PresetVersionResponse {
            versionCalls.incrementAndGet()
            delay(100)
            return PresetVersionResponse(1)
        }

        override suspend fun getPresets(): PresetsResponse {
            masterCalls.incrementAndGet()
            return PresetsResponse(1, emptyList())
        }
    }
}
