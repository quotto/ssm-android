package com.simplesubscriptionmanager.data

import android.database.sqlite.SQLiteConstraintException
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DuplicateCategoryNameException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CategoryRepositoryTest {
    @Test
    fun `repository normalizes category before insert`() = runTest {
        val dao = RecordingCategoryDao()
        val result = CategoryRepository(dao, idGenerator = { "category-id" })
            .add(Category(name = "動画  ", color = "#ef5350"))

        assertEquals(Category(name = "動画", color = "#EF5350", id = "category-id"), result.getOrThrow())
        assertEquals(CategoryEntity("category-id", "動画", "#EF5350"), dao.inserted)
    }

    @Test
    fun `invalid category is rejected before DAO call`() = runTest {
        val dao = RecordingCategoryDao()

        val result = CategoryRepository(dao).add(Category(name = "動画", color = "#123456"))

        assertTrue(result.isFailure)
        assertEquals(null, dao.inserted)
    }

    @Test
    fun `DAO exception is exposed as repository failure`() = runTest {
        val dao = RecordingCategoryDao().apply { insertException = IOException("database unavailable") }

        val result = CategoryRepository(dao).add(Category(name = "動画", color = "#42A5F5"))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }

    @Test
    fun `unique constraint is exposed as duplicate category failure`() = runTest {
        val dao = RecordingCategoryDao().apply {
            insertException = SQLiteConstraintException("UNIQUE constraint failed: secret-category")
        }

        val result = CategoryRepository(dao).add(Category(name = "動画", color = "#42A5F5"))

        assertTrue(result.exceptionOrNull() is DuplicateCategoryNameException)
        assertNull(result.exceptionOrNull()?.cause)
    }

    @Test
    fun `update and delete return failure when no row is affected`() = runTest {
        val category = Category(id = "missing", name = "存在しない", color = "#42A5F5")
        val dao = RecordingCategoryDao().apply { affectedRows = 0 }
        val repository = CategoryRepository(dao)

        assertTrue(repository.update(category).isFailure)
        assertTrue(repository.delete(category).isFailure)
    }

    private class RecordingCategoryDao : CategoryDao {
        var inserted: CategoryEntity? = null
        var insertException: Exception? = null
        var affectedRows: Int = 1
        override suspend fun count(): Int = 0
        override suspend fun findAllEntities(): List<CategoryEntity> = emptyList()
        override suspend fun deleteAll() = Unit
        override suspend fun insertAll(categories: List<CategoryEntity>) = Unit

        override fun observeAll(): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override suspend fun findByName(name: String): CategoryEntity? = null
        override suspend fun insert(category: CategoryEntity) {
            insertException?.let { throw it }
            inserted = category
        }

        override suspend fun update(category: CategoryEntity): Int = affectedRows
        override suspend fun delete(category: CategoryEntity): Int = affectedRows
    }
}
