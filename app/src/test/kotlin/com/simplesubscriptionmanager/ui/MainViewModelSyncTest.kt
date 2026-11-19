package com.simplesubscriptionmanager.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.simplesubscriptionmanager.data.CategoryEntity
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetSnapshotStore
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.data.SubscriptionDao
import com.simplesubscriptionmanager.data.SubscriptionEntity
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.data.SubscriptionWithCategory
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetVersionResponse
import com.simplesubscriptionmanager.network.PresetsResponse
import com.simplesubscriptionmanager.service.PresetSyncOutcome
import com.simplesubscriptionmanager.service.PresetSyncRunner
import com.simplesubscriptionmanager.service.PresetSynchronizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModelSyncTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `view model starts preset sync once and exposes non blocking failure`() =
        runTest(dispatcher) {
            val file = File.createTempFile("main-view-model-sync-${UUID.randomUUID()}", ".preferences_pb")
            val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
            val calls = AtomicInteger()
            val runner =
                object : PresetSyncRunner {
                    override suspend fun synchronize(): Result<PresetSyncOutcome> {
                        calls.incrementAndGet()
                        return Result.failure(IllegalStateException("network"))
                    }
                }
            val viewModel =
                MainViewModel(
                    SubscriptionRepository(EmptySubscriptionDao()),
                    PreferencesRepository(store),
                    runner,
                )
            val collection = backgroundScope.launch { viewModel.uiState.collect() }

            advanceUntilIdle()

            assertEquals(1, calls.get())
            assertTrue(viewModel.uiState.value.presetSyncError)
            viewModel.consumePresetSyncError()
            advanceUntilIdle()
            assertEquals(false, viewModel.uiState.value.presetSyncError)
            collection.cancel()
            file.delete()
        }

    @Test
    fun `date persistence failure does not expose sync error to user`() =
        runTest(dispatcher) {
            val file = File.createTempFile("main-view-model-date", ".preferences_pb")
            val store = PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file })
            val preferences = PreferencesRepository(store)
            val state =
                object : PresetSyncStateStore {
                    override suspend fun lastVersionCheckLocalDate(): String? = null

                    override suspend fun markVersionCheckDate(date: LocalDate): Unit = throw IOException("datastore")
                }
            val snapshots =
                object : PresetSnapshotStore {
                    override suspend fun currentVersion(): Long = 3

                    override suspend fun replaceSnapshot(
                        version: Long,
                        presets: List<PresetEntity>,
                    ): Result<Unit> = error("unexpected download")
                }
            val api =
                object : PresetApi {
                    override suspend fun getPresetVersion() = PresetVersionResponse(3)

                    override suspend fun getPresets(): PresetsResponse = error("unexpected download")
                }
            var logCount = 0
            val runner = PresetSynchronizer(api, snapshots, state, onDateSaveFailure = { logCount++ })
            val viewModel = MainViewModel(SubscriptionRepository(EmptySubscriptionDao()), preferences, runner)
            val collection = backgroundScope.launch { viewModel.uiState.collect() }
            advanceUntilIdle()

            assertEquals(1, logCount)
            assertEquals(false, viewModel.uiState.value.presetSyncError)
            collection.cancel()
            file.delete()
        }

    @Test
    fun `delete returns failure when persistence fails`() =
        runTest(dispatcher) {
            val file = File.createTempFile("main-view-model-delete-${UUID.randomUUID()}", ".preferences_pb")
            val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
            val repository = SubscriptionRepository(FailingDeleteDao())
            val viewModel = MainViewModel(repository, PreferencesRepository(store))

            val result =
                viewModel.delete(
                    Subscription("削除対象", BillingCycle.MONTHLY, 100, Currency.JPY, id = "id"),
                )

            assertTrue(result.isFailure)
            file.delete()
        }

    private open class EmptySubscriptionDao : SubscriptionDao {
        override suspend fun count(): Int = 0

        override suspend fun countCategories(): Int = 0

        override suspend fun findAllEntities(): List<SubscriptionEntity> = emptyList()

        override suspend fun deleteAll() = Unit

        override suspend fun insertAll(subscriptions: List<SubscriptionEntity>) = Unit

        override fun observeAll(): Flow<List<SubscriptionWithCategory>> = flowOf(emptyList())

        override suspend fun findById(id: String): SubscriptionEntity? = null

        override suspend fun findCategoryByName(name: String): CategoryEntity? = null

        override suspend fun insertCategory(category: CategoryEntity) = Unit

        override suspend fun insert(subscription: SubscriptionEntity) = Unit

        override suspend fun update(subscription: SubscriptionEntity): Int = 1

        override suspend fun delete(subscription: SubscriptionEntity) = Unit
    }

    private class FailingDeleteDao : EmptySubscriptionDao() {
        override suspend fun delete(subscription: SubscriptionEntity): Unit = throw IllegalStateException("SQLite internal detail")
    }
}
