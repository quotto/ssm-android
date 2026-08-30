package com.simplesubscriptionmanager.data

import androidx.room.Entity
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
    indices = [Index("status"), Index("service_name")],
)
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val service_name: String,
    val billing_cycle: String,
    val amount: Long,
    val currency: String,
    val category_name: String?,
    val status: String,
    val created_at: Long,
    val updated_at: Long,
)

fun SubscriptionEntity.toDomain(): Result<Subscription> {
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
        category_name = validated.categoryName,
        status = validated.status.name,
        created_at = createdAt,
        updated_at = now,
    )
}
