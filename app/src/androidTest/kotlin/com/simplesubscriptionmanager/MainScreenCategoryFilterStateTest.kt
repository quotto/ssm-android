package com.simplesubscriptionmanager

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.CategoryDao
import com.simplesubscriptionmanager.data.CategoryEntity
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class MainScreenCategoryFilterStateTest {
    @get:Rule val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var dataStoreFile: File

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        dataStoreFile.delete()
    }

    @Test
    fun `expanded filter does not expose category choices while categories reload`() {
        val dao = SequenceCategoryDao(listOf(Action.Emit(listOf(category)), Action.Block))
        val viewModel = createViewModel(dao)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) }
            }
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_toggle").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        val option = composeRule.onNodeWithTag("category_filter_option_${category.id}")
        option.performClick()
        assertTrue(option.fetchSemanticsNode().boundsInRoot.height >= 48f)
        viewModel.retryCategories()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_loading").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_filter_toggle").assertIsNotEnabled()
        composeRule.onAllNodesWithTag("category_filter_option_${category.id}").assertCountEquals(0)
        val description = composeRule.onNodeWithTag("category_filter_toggle").fetchSemanticsNode().config[
            SemanticsProperties.ContentDescription
        ].single()
        check("カテゴリ名を取得中" in description)
        check("読込失敗" !in description)
    }

    @Test
    fun `collapsed filter exposes category load error and retry`() {
        val dao = SequenceCategoryDao(listOf(Action.Fail, Action.Emit(listOf(category))))
        val viewModel = createViewModel(dao)
        composeRule.setContent { SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_error").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_filter_retry").assertIsDisplayed().performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_error").fetchSemanticsNodes().isEmpty() }
        composeRule.onAllNodesWithTag("category_filter_options").assertCountEquals(0)
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithTag("category_filter_option_${category.id}").assertIsDisplayed()
    }

    @Test
    fun `failed reload keeps selected count without inventing category name`() {
        val dao = SequenceCategoryDao(listOf(Action.Emit(listOf(category)), Action.Fail))
        val viewModel = createViewModel(dao)
        composeRule.setContent { SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_toggle").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithTag("category_filter_option_${category.id}").performScrollTo().performClick()
        viewModel.retryCategories()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_error").fetchSemanticsNodes().isNotEmpty() }
        val description = composeRule.onNodeWithTag("category_filter_toggle").fetchSemanticsNode().config[
            SemanticsProperties.ContentDescription
        ].single()
        check("1件" in description)
        check("カテゴリ名を取得できません" in description)
        check("読込失敗" in description)
    }

    @Test
    fun `removed category id is excluded without selecting uncategorized`() {
        val dao = SequenceCategoryDao(listOf(Action.Emit(listOf(category)), Action.Emit(emptyList())))
        val viewModel = createViewModel(dao)
        composeRule.setContent { SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("category_filter_toggle").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("category_filter_toggle").performClick()
        composeRule.onNodeWithTag("category_filter_option_${category.id}").performScrollTo().performClick()
        viewModel.retryCategories()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_filter_toggle").assertIsDisplayed().assertIsNotSelected()
    }

    private fun createViewModel(categoryDao: CategoryDao): com.simplesubscriptionmanager.ui.MainViewModel {
        dataStoreFile = File.createTempFile("category-filter-${System.nanoTime()}", ".preferences_pb")
        val store = PreferenceDataStoreFactory.create(produceFile = { dataStoreFile })
        return com.simplesubscriptionmanager.ui.MainViewModel(
            subscriptionsRepository = SubscriptionRepository(database),
            preferencesRepository = PreferencesRepository(store),
            categoryRepository = CategoryRepository(categoryDao),
        )
    }

    private companion object {
        val category = CategoryEntity("selected", "選択カテゴリ", "#42A5F5")
    }
}

private sealed interface Action {
    data class Emit(val rows: List<CategoryEntity>) : Action
    data object Fail : Action
    data object Block : Action
}

private class SequenceCategoryDao(private val actions: List<Action>) : CategoryDao {
    private val attempts = AtomicInteger(0)

    override suspend fun count(): Int = 0
    override suspend fun findAllEntities(): List<CategoryEntity> = emptyList()
    override suspend fun deleteAll() = Unit
    override suspend fun insertAll(categories: List<CategoryEntity>) = Unit

    override fun observeAll(): Flow<List<CategoryEntity>> = flow {
        when (val action = actions.getOrElse(attempts.getAndIncrement()) { actions.last() }) {
            is Action.Emit -> emit(action.rows)
            Action.Fail -> error("category load failure")
            Action.Block -> awaitCancellation()
        }
    }

    override suspend fun findByName(name: String): CategoryEntity? = null
    override suspend fun insert(category: CategoryEntity) = Unit
    override suspend fun update(category: CategoryEntity): Int = 1
    override suspend fun delete(category: CategoryEntity): Int = 1
}
