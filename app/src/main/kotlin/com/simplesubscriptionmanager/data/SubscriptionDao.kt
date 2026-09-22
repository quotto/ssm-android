package com.simplesubscriptionmanager.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Query("SELECT COUNT(*) FROM subscriptions")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countCategories(): Int

    @Query(
        """SELECT subscriptions.*, categories.name AS category_name, categories.color AS category_color
            FROM subscriptions
            LEFT JOIN categories ON subscriptions.category_id = categories.id
            ORDER BY subscriptions.service_name COLLATE NOCASE""",
    )
    fun observeAll(): Flow<List<SubscriptionWithCategory>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions ORDER BY id")
    suspend fun findAllEntities(): List<SubscriptionEntity>

    @Query("DELETE FROM subscriptions")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(subscriptions: List<SubscriptionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(subscription: SubscriptionEntity)

    @Update
    suspend fun update(subscription: SubscriptionEntity): Int

    @Delete
    suspend fun delete(subscription: SubscriptionEntity)

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun findCategoryByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity)

    @Transaction
    suspend fun insertWithCategory(subscription: SubscriptionEntity, requestedCategory: CategoryEntity?) {
        if (count() >= MAX_SHARED_SUBSCRIPTIONS) {
            throw SharingLimitExceededException("サブスクリプション", MAX_SHARED_SUBSCRIPTIONS)
        }
        val category = requestedCategory?.let { requested ->
            findCategoryByName(requested.name) ?: run {
                if (countCategories() >= MAX_SHARED_CATEGORIES) {
                    throw SharingLimitExceededException("カテゴリ", MAX_SHARED_CATEGORIES)
                }
                insertCategory(requested)
                requested
            }
        }
        insert(subscription.copy(category_id = category?.id ?: subscription.category_id))
    }

    @Transaction
    suspend fun updateWithCategory(subscription: SubscriptionEntity, requestedCategory: CategoryEntity?) {
        val old = findById(subscription.id)
            ?: throw IllegalArgumentException("対象の登録が見つかりません")
        val category = requestedCategory?.let { requested ->
            findCategoryByName(requested.name) ?: run {
                if (countCategories() >= MAX_SHARED_CATEGORIES) {
                    throw SharingLimitExceededException("カテゴリ", MAX_SHARED_CATEGORIES)
                }
                insertCategory(requested)
                requested
            }
        }
        val affectedRows = update(
            subscription.copy(
                category_id = category?.id ?: subscription.category_id,
                created_at = old.created_at,
            ),
        )
        if (affectedRows != 1) throw IllegalStateException("登録データを更新できませんでした")
    }
}
