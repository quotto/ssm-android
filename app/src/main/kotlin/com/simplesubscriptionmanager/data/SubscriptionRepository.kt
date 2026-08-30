package com.simplesubscriptionmanager.data

import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.validateSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class SubscriptionRepository(private val dao: SubscriptionDao) {
    val subscriptions: Flow<List<Subscription>> = dao.observeAll().map { rows -> rows.mapNotNull { it.toDomain().getOrNull() } }
    val categories: Flow<List<String>> = subscriptions.map { values ->
        values.mapNotNull { it.categoryName }.distinct().sorted()
    }

    suspend fun add(subscription: Subscription): Result<Unit> {
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
            .copy(id = UUID.randomUUID().toString())
        return runCatching { dao.insert(normalized.toEntity()) }
    }

    suspend fun update(subscription: Subscription): Result<Unit> {
        if (subscription.id.isBlank()) return Result.failure(IllegalArgumentException("IDが指定されていません"))
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
        val old = runCatching { dao.findById(subscription.id) }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalArgumentException("対象の登録が見つかりません"))
        return runCatching { dao.update(normalized.toEntity(createdAt = old.created_at)) }
    }

    suspend fun delete(subscription: Subscription) {
        dao.delete(subscription.toEntity())
    }
}
