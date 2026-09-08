package com.simplesubscriptionmanager.domain

import java.math.BigInteger

enum class SummaryPeriod { MONTHLY, ANNUAL }

data class SummaryAmount(
    val exactYen: BigInteger,
    val display: TotalYen,
)

data class SummarySubscriptionItem(
    val subscription: Subscription,
    val amount: SummaryAmount,
)

data class SummaryCategoryItem(
    val categoryId: String?,
    val categoryName: String?,
    val categoryColor: String?,
    val amount: SummaryAmount,
    val subscriptions: List<SummarySubscriptionItem>,
)

data class SummaryBreakdown(
    val period: SummaryPeriod,
    val total: SummaryAmount,
    val categories: List<SummaryCategoryItem>,
)

sealed interface SummaryChartItem {
    val amount: SummaryAmount

    data class SubscriptionItem(
        val item: SummarySubscriptionItem,
    ) : SummaryChartItem {
        override val amount: SummaryAmount = item.amount
    }

    data class Other(
        val items: List<SummarySubscriptionItem>,
        override val amount: SummaryAmount,
    ) : SummaryChartItem
}

sealed interface SummaryCategoryChartItem {
    val amount: SummaryAmount

    data class CategoryItem(
        val item: SummaryCategoryItem,
    ) : SummaryCategoryChartItem {
        override val amount: SummaryAmount = item.amount
    }

    data class Other(
        val items: List<SummaryCategoryItem>,
        override val amount: SummaryAmount,
    ) : SummaryCategoryChartItem
}

fun summarizeCategories(
    subscriptions: Iterable<Subscription>,
    exchangeRate: Long,
    period: SummaryPeriod,
    categories: Iterable<Category> = emptyList(),
): Result<SummaryBreakdown> {
    if (exchangeRate < 1) {
        return Result.failure(IllegalArgumentException("換算レートは1以上の整数を入力してください"))
    }
    val categoriesById = categories.associateBy { it.id }
    val items = subscriptions
        .filter { it.status == Status.ACTIVE }
        .map { subscription ->
            val exact = when (period) {
                SummaryPeriod.MONTHLY -> monthlyAmountYenExact(subscription, exchangeRate)
                SummaryPeriod.ANNUAL -> annualAmountYenExact(subscription, exchangeRate)
            }.getOrElse { return Result.failure(it) }
            SummarySubscriptionItem(subscription, exact.toSummaryAmount())
        }

    val categoryItems = items
        .groupBy { it.subscription.categoryId?.takeIf(String::isNotBlank) }
        .map { (categoryId, subscriptionsInCategory) ->
            val category = categoryId?.let(categoriesById::get)
            val sortedSubscriptions = subscriptionsInCategory.sortedWith(summarySubscriptionComparator)
            val exact = sortedSubscriptions.fold(BigInteger.ZERO) { total, item -> total + item.amount.exactYen }
            SummaryCategoryItem(
                categoryId = categoryId,
                categoryName = category?.name ?: subscriptionsInCategory.first().subscription.categoryName,
                categoryColor = category?.color ?: subscriptionsInCategory.first().subscription.categoryColor,
                amount = exact.toSummaryAmount(),
                subscriptions = sortedSubscriptions,
            )
        }
        .sortedWith(summaryCategoryComparator)
    val total = categoryItems.fold(BigInteger.ZERO) { value, category -> value + category.amount.exactYen }
    return Result.success(SummaryBreakdown(period, total.toSummaryAmount(), categoryItems))
}

fun SummaryCategoryItem.chartItems(maxIndividualItems: Int = 7): List<SummaryChartItem> {
    require(maxIndividualItems >= 0) { "個別表示件数は0以上で指定してください" }
    val chartableSubscriptions = subscriptions.filter { it.amount.exactYen.signum() > 0 }
    val individual = chartableSubscriptions.take(maxIndividualItems).map(SummaryChartItem::SubscriptionItem)
    val remaining = chartableSubscriptions.drop(maxIndividualItems)
    if (remaining.isEmpty()) return individual
    val otherAmount = remaining.fold(BigInteger.ZERO) { total, item -> total + item.amount.exactYen }.toSummaryAmount()
    return individual + SummaryChartItem.Other(remaining, otherAmount)
}

fun SummaryBreakdown.chartItems(maxIndividualItems: Int = 7): List<SummaryCategoryChartItem> {
    require(maxIndividualItems >= 0) { "個別表示件数は0以上で指定してください" }
    val chartableCategories = categories.filter { it.amount.exactYen.signum() > 0 }
    val individual = chartableCategories.take(maxIndividualItems).map(SummaryCategoryChartItem::CategoryItem)
    val remaining = chartableCategories.drop(maxIndividualItems)
    if (remaining.isEmpty()) return individual
    val otherAmount = remaining.fold(BigInteger.ZERO) { total, item -> total + item.amount.exactYen }.toSummaryAmount()
    return individual + SummaryCategoryChartItem.Other(remaining, otherAmount)
}

private val summarySubscriptionComparator =
    compareByDescending<SummarySubscriptionItem> { it.amount.exactYen }
        .thenComparator { left, right -> left.subscription.serviceName.compareTo(right.subscription.serviceName, ignoreCase = true) }
        .thenBy { it.subscription.id }

private val summaryCategoryComparator =
    compareByDescending<SummaryCategoryItem> { it.amount.exactYen }
        .thenComparator { left, right ->
            (left.categoryName ?: "").compareTo(right.categoryName ?: "", ignoreCase = true)
        }
        .thenBy { it.categoryId ?: "" }

private fun BigInteger.toSummaryAmount(): SummaryAmount {
    val cap = BigInteger.valueOf(SUMMARY_TOTAL_CAP_YEN)
    return if (this > cap) {
        SummaryAmount(this, TotalYen(SUMMARY_TOTAL_CAP_YEN, isCapped = true))
    } else {
        SummaryAmount(this, TotalYen(longValueExact()))
    }
}
