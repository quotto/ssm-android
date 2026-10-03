package com.simplesubscriptionmanager.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.validateBillingCycle
import com.simplesubscriptionmanager.domain.validateCurrency
import com.simplesubscriptionmanager.domain.validateSubscription
import com.simplesubscriptionmanager.domain.validateStatus

private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}")

@Entity(
    tableName = "subscriptions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("status"), Index("service_name"), Index("category_id")],
)
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val service_name: String,
    val billing_cycle: String,
    val amount: Long,
    val currency: String,
    val category_id: String?,
    val status: String,
    val created_at: Long,
    val updated_at: Long,
    val server_revision: Long? = null,
)

data class SubscriptionWithCategory(
    val id: String,
    val service_name: String,
    val billing_cycle: String,
    val amount: Long,
    val currency: String,
    val category_id: String?,
    val status: String,
    val created_at: Long,
    val updated_at: Long,
    val category_name: String?,
    val category_color: String?,
    val server_revision: Long? = null,
)

fun SubscriptionEntity.toDomain(
    categoryName: String? = null,
    categoryColor: String? = null,
): Result<Subscription> = SubscriptionWithCategory(
    id = id,
    service_name = service_name,
    billing_cycle = billing_cycle,
    amount = amount,
    currency = currency,
    category_id = category_id,
    status = status,
    created_at = created_at,
        updated_at = updated_at,
        server_revision = server_revision,
        category_name = categoryName,
    category_color = categoryColor,
).toDomain()

fun SubscriptionWithCategory.toDomain(): Result<Subscription> {
    if (!id.matches(UUID_PATTERN)) {
        return Result.failure(IllegalArgumentException("IDがUUID形式ではありません"))
    }
    val billingCycle = validateBillingCycle(billing_cycle).getOrElse { return Result.failure(it) }
    val currency = validateCurrency(currency).getOrElse { return Result.failure(it) }
    val status = validateStatus(status).getOrElse { return Result.failure(it) }
    return validateSubscription(
        Subscription(
            id = id,
            serviceName = service_name,
            billingCycle = billingCycle,
            amount = amount,
            currency = currency,
            categoryName = category_name,
            categoryId = category_id,
            categoryColor = category_color,
            status = status,
        ),
    )
}

fun Subscription.toEntity(
    now: Long = System.currentTimeMillis(),
    createdAt: Long = now,
) = validateSubscription(this).getOrElse { throw it }.let { validated ->
    SubscriptionEntity(
        id = validated.id,
        service_name = validated.serviceName,
        billing_cycle = validated.billingCycle.name,
        amount = validated.amount,
        currency = validated.currency.name,
        category_id = validated.categoryId,
        status = validated.status.name,
        created_at = createdAt,
        updated_at = now,
        server_revision = null,
    )
}
