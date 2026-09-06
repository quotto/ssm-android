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
    @Query(
        """SELECT subscriptions.*, categories.name AS category_name, categories.color AS category_color
            FROM subscriptions
            LEFT JOIN categories ON subscriptions.category_id = categories.id
            ORDER BY subscriptions.service_name COLLATE NOCASE""",
    )
    fun observeAll(): Flow<List<SubscriptionWithCategory>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SubscriptionEntity?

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
        val category = requestedCategory?.let { requested ->
            findCategoryByName(requested.name) ?: run {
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
