package com.simplesubscriptionmanager.data

import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import com.simplesubscriptionmanager.domain.validateCategory
import com.simplesubscriptionmanager.domain.validateSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class SubscriptionRepository(
    private val dao: SubscriptionDao,
    categoryDao: CategoryDao? = null,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    constructor(database: AppDatabase, idGenerator: () -> String = { UUID.randomUUID().toString() }) :
        this(database.subscriptionDao(), database.categoryDao(), idGenerator)

    val subscriptions: Flow<List<Subscription>> = dao.observeAll().map { rows -> rows.mapNotNull { it.toDomain().getOrNull() } }

    suspend fun findEntity(id: String): SubscriptionEntity? = dao.findById(id)
    val categories: Flow<List<String>> = categoryDao?.observeAll()?.map { rows ->
        rows.mapNotNull { it.toDomain().getOrNull()?.name }
    }
        ?: subscriptions.map { values -> values.mapNotNull { it.categoryName }.distinct().sorted() }

    suspend fun add(subscription: Subscription): Result<Unit> {
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
            .copy(id = idGenerator())
        val requestedCategory = normalized.categoryName?.let { Category(name = it, color = DEFAULT_CATEGORY_COLOR) }
        return runCatching {
            dao.insertWithCategory(normalized.toEntity(), requestedCategory?.toNewEntity())
        }
    }

    suspend fun addWithCategory(subscription: Subscription, category: Category?): Result<Unit> {
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
            .copy(id = idGenerator())
        val validatedCategory = category?.let { value ->
            validateCategory(value).getOrElse { return Result.failure(it) }
        }
        return runCatching {
            dao.insertWithCategory(normalized.toEntity(), validatedCategory?.toNewEntity())
        }
    }

    suspend fun update(subscription: Subscription): Result<Unit> {
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
        val requestedCategory = normalized.categoryName?.let { Category(name = it, color = DEFAULT_CATEGORY_COLOR) }
        return updateWithCategory(normalized, requestedCategory)
    }

    suspend fun updateWithCategory(subscription: Subscription, category: Category?): Result<Unit> {
        if (subscription.id.isBlank()) return Result.failure(IllegalArgumentException("IDが指定されていません"))
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
            .copy(categoryId = category?.id)
        val validatedCategory = category?.let { value ->
            validateCategory(value).getOrElse { return Result.failure(it) }
        }
        return runCatching {
            dao.updateWithCategory(normalized.toEntity(), validatedCategory?.toNewEntity())
        }
    }

    suspend fun delete(subscription: Subscription) {
        dao.delete(subscription.toEntity())
    }
}

private fun Category.toNewEntity(): CategoryEntity = toEntity(id = UUID.randomUUID().toString())
