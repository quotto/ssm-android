package com.simplesubscriptionmanager.data

import android.database.sqlite.SQLiteConstraintException
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DuplicateCategoryNameException
import com.simplesubscriptionmanager.domain.validateCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class CategoryRepository(
    private val dao: CategoryDao,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend fun findEntity(id: String): CategoryEntity? = dao.findAllEntities().firstOrNull { it.id == id }

    val categories: Flow<List<Category>> = dao.observeAll().map { rows ->
        rows.mapNotNull { it.toDomain().getOrNull() }
    }

    suspend fun add(category: Category): Result<Category> {
        val validated = validateCategory(category).getOrElse { return Result.failure(it) }
            .copy(id = idGenerator())
        return mapDuplicateFailure(runCatching {
            dao.insertIfBelowLimit(validated.toEntity())
            validated
        })
    }

    suspend fun update(category: Category): Result<Unit> {
        if (category.id.isBlank()) return Result.failure(IllegalArgumentException("IDが指定されていません"))
        val validated = validateCategory(category).getOrElse { return Result.failure(it) }
        return mapDuplicateFailure(runCatching {
            if (dao.update(validated.toEntity()) != 1) {
                throw IllegalArgumentException("対象のカテゴリが見つかりません")
            }
        })
    }

    suspend fun delete(category: Category): Result<Unit> {
        if (category.id.isBlank()) return Result.failure(IllegalArgumentException("IDが指定されていません"))
        return runCatching {
            if (dao.delete(category.toEntity()) != 1) {
                throw IllegalArgumentException("対象のカテゴリが見つかりません")
            }
        }
    }

    private fun <T> mapDuplicateFailure(result: Result<T>): Result<T> = result.fold(
        onSuccess = { Result.success(it) },
        onFailure = { error ->
            if (error is SQLiteConstraintException) {
                Result.failure(DuplicateCategoryNameException(error))
            } else {
                Result.failure(error)
            }
        },
    )
}
