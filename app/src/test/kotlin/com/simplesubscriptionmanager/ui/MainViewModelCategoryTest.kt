package com.simplesubscriptionmanager.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.simplesubscriptionmanager.data.CategoryDao
import com.simplesubscriptionmanager.data.CategoryEntity
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.SubscriptionDao
import com.simplesubscriptionmanager.data.SubscriptionEntity
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.data.SubscriptionWithCategory
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Subscription
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModelCategoryTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `categories are exposed and new category save uses atomic repository entry point`() = runTest(dispatcher) {
        val categoryDao = FakeCategoryDao(
            MutableStateFlow(listOf(CategoryEntity("video", "動画配信", "#EF5350"))),
        )
        val subscriptionDao = CapturingSubscriptionDao()
        val file = File.createTempFile("main-view-model-category-${UUID.randomUUID()}", ".preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
        val viewModel = MainViewModel(
            subscriptionsRepository = SubscriptionRepository(subscriptionDao, categoryDao, idGenerator = { "subscription-id" }),
            preferencesRepository = PreferencesRepository(store),
            categoryRepository = CategoryRepository(categoryDao),
        )
        val collection = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.categoriesLoaded)
        assertEquals("動画配信", viewModel.uiState.value.categories.single().name)

        val result = viewModel.saveWithCategory(
            Subscription("仕事サービス", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "仕事"),
            Category(name = "仕事", color = "#FFA726"),
        )

        assertTrue(result.isSuccess)
        assertEquals("仕事", subscriptionDao.requestedCategory?.name)
        assertEquals("#FFA726", subscriptionDao.requestedCategory?.color)
        assertEquals("subscription-id", subscriptionDao.inserted?.id)
        collection.cancel()
        file.delete()
    }

    @Test
    fun `new category save returns generated category including its id`() = runTest(dispatcher) {
        val rows = MutableStateFlow(emptyList<CategoryEntity>())
        val dao = RecordingCategoryCrudDao(rows)
        val file = File.createTempFile("main-view-model-category-result-${UUID.randomUUID()}", ".preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
        val viewModel = MainViewModel(
            SubscriptionRepository(CapturingSubscriptionDao(), dao),
            PreferencesRepository(store),
            categoryRepository = CategoryRepository(dao, idGenerator = { "generated-id" }),
        )

        val result = viewModel.saveCategory(Category(name = "仕事", color = "#42A5F5"))

        assertEquals(Category(id = "generated-id", name = "仕事", color = "#42A5F5"), result.getOrThrow())
        file.delete()
    }

    @Test
    fun `category loading error is recoverable without replacing form data source`() = runTest(dispatcher) {
        val categoryDao = RetryCategoryDao()
        val file = File.createTempFile("main-view-model-category-retry-${UUID.randomUUID()}", ".preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
        val viewModel = MainViewModel(
            SubscriptionRepository(CapturingSubscriptionDao(), categoryDao),
            PreferencesRepository(store),
            categoryRepository = CategoryRepository(categoryDao),
        )
        val collection = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.categoryLoadError)
        viewModel.retryCategories()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.categoryLoadError)
        assertEquals("復旧", viewModel.uiState.value.categories.single().name)
        collection.cancel()
        file.delete()
    }

    @Test
    fun `category CRUD delegates to category repository`() = runTest(dispatcher) {
        val rows = MutableStateFlow(emptyList<CategoryEntity>())
        val categoryDao = RecordingCategoryCrudDao(rows)
        val file = File.createTempFile("main-view-model-category-crud-${UUID.randomUUID()}", ".preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = this, produceFile = { file })
        val viewModel = MainViewModel(
            SubscriptionRepository(CapturingSubscriptionDao(), categoryDao),
            PreferencesRepository(store),
            categoryRepository = CategoryRepository(categoryDao, idGenerator = { "new-category" }),
        )

        assertTrue(viewModel.saveCategory(Category(name = "仕事", color = "#42A5F5")).isSuccess)
        assertEquals("new-category", categoryDao.inserted?.id)
        assertTrue(viewModel.saveCategory(Category(id = "new-category", name = "開発", color = "#26A69A")).isSuccess)
        assertEquals("開発", categoryDao.updated?.name)
        assertTrue(viewModel.deleteCategory(Category(id = "new-category", name = "開発", color = "#26A69A")).isSuccess)
        assertEquals("new-category", categoryDao.deleted?.id)
        file.delete()
    }

    private open class FakeCategoryDao(private val rows: Flow<List<CategoryEntity>>) : CategoryDao {
        override suspend fun count(): Int = 0
        override suspend fun findAllEntities(): List<CategoryEntity> = emptyList()
        override suspend fun deleteAll() = Unit
        override suspend fun insertAll(categories: List<CategoryEntity>) = Unit
        override fun observeAll(): Flow<List<CategoryEntity>> = rows
        override suspend fun findByName(name: String): CategoryEntity? = null
        override suspend fun insert(category: CategoryEntity) = Unit
        override suspend fun update(category: CategoryEntity): Int = 1
        override suspend fun delete(category: CategoryEntity): Int = 1
    }

    private class RetryCategoryDao : FakeCategoryDao(flowOf(emptyList())) {
        private var attempts = 0
        override fun observeAll(): Flow<List<CategoryEntity>> = flow {
            if (attempts++ == 0) error("read failure")
            emit(listOf(CategoryEntity("recovered", "復旧", "#42A5F5")))
        }
    }

    private class RecordingCategoryCrudDao(rows: Flow<List<CategoryEntity>>) : FakeCategoryDao(rows) {
        var inserted: CategoryEntity? = null
        var updated: CategoryEntity? = null
        var deleted: CategoryEntity? = null
        override suspend fun insert(category: CategoryEntity) { inserted = category }
        override suspend fun update(category: CategoryEntity): Int { updated = category; return 1 }
        override suspend fun delete(category: CategoryEntity): Int { deleted = category; return 1 }
    }

    private class CapturingSubscriptionDao : SubscriptionDao {
        override suspend fun count(): Int = 0
        override suspend fun countCategories(): Int = 0
        override suspend fun findAllEntities(): List<SubscriptionEntity> = emptyList()
        override suspend fun deleteAll() = Unit
        override suspend fun insertAll(subscriptions: List<SubscriptionEntity>) = Unit
        var inserted: SubscriptionEntity? = null
        var requestedCategory: CategoryEntity? = null

        override fun observeAll(): Flow<List<SubscriptionWithCategory>> = flowOf(emptyList())
        override suspend fun findById(id: String): SubscriptionEntity? = null
        override suspend fun insert(subscription: SubscriptionEntity) { inserted = subscription }
        override suspend fun update(subscription: SubscriptionEntity): Int = 1
        override suspend fun delete(subscription: SubscriptionEntity) = Unit
        override suspend fun findCategoryByName(name: String): CategoryEntity? = null
        override suspend fun insertCategory(category: CategoryEntity) = Unit
        override suspend fun insertWithCategory(subscription: SubscriptionEntity, requestedCategory: CategoryEntity?) {
            inserted = subscription
            this.requestedCategory = requestedCategory
        }
    }
}
