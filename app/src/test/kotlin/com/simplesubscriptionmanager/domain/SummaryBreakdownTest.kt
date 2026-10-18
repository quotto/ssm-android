package com.simplesubscriptionmanager.domain

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryBreakdownTest {
    private fun subscription(
        id: String,
        name: String,
        amount: Long,
        cycle: BillingCycle = BillingCycle.MONTHLY,
        currency: Currency = Currency.JPY,
        categoryId: String? = "video",
        categoryName: String? = "動画",
        status: Status = Status.ACTIVE,
    ) = Subscription(
        id = id,
        serviceName = name,
        billingCycle = cycle,
        amount = amount,
        currency = currency,
        categoryId = categoryId,
        categoryName = categoryName,
        status = status,
    )

    @Test
    fun `category summary uses active subscriptions and preserves uncategorized entries`() {
        val subscriptions = listOf(
            subscription("1", "動画A", 1_000),
            subscription("2", "動画B", 500, cycle = BillingCycle.ANNUAL),
            subscription("3", "未分類", 300, categoryId = null, categoryName = null),
            subscription("4", "停止中", 9_999, status = Status.INACTIVE),
        )

        val summary = summarizeCategories(subscriptions, exchangeRate = 160, period = SummaryPeriod.MONTHLY).getOrThrow()

        assertEquals(BigInteger.valueOf(1_342), summary.total.exactYen)
        assertEquals(1_342L, summary.total.display.amount)
        assertEquals(listOf("動画", null), summary.categories.map { it.categoryName })
        assertEquals(listOf(1_042L, 300L), summary.categories.map { it.amount.display.amount })
        assertEquals(listOf("1", "2"), summary.categories.first().subscriptions.map { it.subscription.id })
    }

    @Test
    fun `annual summary converts monthly and USD values`() {
        val subscriptions = listOf(
            subscription("monthly", "月契約", 100),
            subscription("annual-usd", "年契約", 1000, BillingCycle.ANNUAL, Currency.USD),
        )

        val summary = summarizeCategories(subscriptions, exchangeRate = 150, period = SummaryPeriod.ANNUAL).getOrThrow()

        assertEquals(BigInteger.valueOf(2_700), summary.total.exactYen)
        assertEquals(listOf(1_500L, 1_200L), summary.categories.single().subscriptions.map { it.amount.display.amount })
    }

    @Test
    fun `category and subscription order is deterministic without merging duplicate names`() {
        val subscriptions = listOf(
            subscription("z", "same", 500, categoryId = "b", categoryName = "beta"),
            subscription("b", "alpha", 500, categoryId = "a", categoryName = "Alpha"),
            subscription("a", "Alpha", 500, categoryId = "a", categoryName = "Alpha"),
            subscription("duplicate-2", "Netflix", 100, categoryId = "n", categoryName = "Netflix"),
            subscription("duplicate-1", "Netflix", 100, categoryId = "n", categoryName = "Netflix"),
        )

        val summary = summarizeCategories(subscriptions, 160, SummaryPeriod.MONTHLY).getOrThrow()

        assertEquals(listOf("Alpha", "beta", "Netflix"), summary.categories.map { it.categoryName })
        assertEquals(listOf("a", "b"), summary.categories.first().subscriptions.map { it.subscription.id })
        assertEquals(listOf("duplicate-1", "duplicate-2"), summary.categories.last().subscriptions.map { it.subscription.id })
    }

    @Test
    fun `chart groups entries after the first seven while keeping every list item`() {
        val subscriptions = (1..9).map { index ->
            subscription(index.toString(), "Service $index", (10 - index).toLong())
        }
        val category = summarizeCategories(subscriptions, 160, SummaryPeriod.MONTHLY).getOrThrow().categories.single()

        val chart = category.chartItems(maxIndividualItems = 7)

        assertEquals(9, category.subscriptions.size)
        assertEquals(8, chart.size)
        assertEquals((1..7).map(Int::toString), chart.take(7).map { (it as SummaryChartItem.SubscriptionItem).item.subscription.id })
        val other = chart.last() as SummaryChartItem.Other
        assertEquals(listOf("8", "9"), other.items.map { it.subscription.id })
        assertEquals(BigInteger.valueOf(3), other.amount.exactYen)
    }

    @Test
    fun `category chart also groups entries after the first seven`() {
        val subscriptions = (1..9).map { index ->
            subscription(
                id = index.toString(),
                name = "Service $index",
                amount = (10 - index).toLong(),
                categoryId = "category-$index",
                categoryName = "Category $index",
            )
        }

        val chart = summarizeCategories(subscriptions, 160, SummaryPeriod.MONTHLY).getOrThrow().chartItems()

        assertEquals(8, chart.size)
        val other = chart.last() as SummaryCategoryChartItem.Other
        assertEquals(listOf("category-8", "category-9"), other.items.map { it.categoryId })
        assertEquals(BigInteger.valueOf(3), other.amount.exactYen)
    }

    @Test
    fun `category master supplies the current name and color`() {
        val subscription = subscription("1", "Service", 100, categoryId = "video", categoryName = "旧名称")
        val currentCategory = Category(id = "video", name = "新名称", color = "#EF5350")

        val category = summarizeCategories(
            listOf(subscription),
            160,
            SummaryPeriod.MONTHLY,
            categories = listOf(currentCategory),
        ).getOrThrow().categories.single()

        assertEquals("新名称", category.categoryName)
        assertEquals("#EF5350", category.categoryColor)
    }

    @Test
    fun `zero value stays in list and has zero chart value`() {
        val category = summarizeCategories(
            listOf(subscription("paid", "Paid", 100), subscription("free", "Free", 0)),
            160,
            SummaryPeriod.MONTHLY,
        ).getOrThrow().categories.single()

        assertEquals(2, category.subscriptions.size)
        assertEquals(BigInteger.ZERO, category.subscriptions.last().amount.exactYen)
        assertEquals(listOf("paid"), category.chartItems().map { (it as SummaryChartItem.SubscriptionItem).item.subscription.id })
    }

    @Test
    fun `zero values never consume an individual chart slot or enter other`() {
        val subscriptions = (1..7).map { subscription("paid-$it", "Paid $it", (100 - it).toLong()) } +
            subscription("free", "Free", 0)
        val summary = summarizeCategories(subscriptions, 160, SummaryPeriod.MONTHLY).getOrThrow()

        assertEquals(8, summary.categories.single().subscriptions.size)
        assertEquals(7, summary.categories.single().chartItems().size)
        assertTrue(summary.categories.single().chartItems().none { it is SummaryChartItem.Other })
    }

    @Test
    fun `display amount is capped independently from exact chart amount`() {
        val subscriptions = List(10_001) { index ->
            subscription(index.toString(), "Service $index", MAX_SUBSCRIPTION_AMOUNT, cycle = BillingCycle.ANNUAL)
        }

        val total = summarizeCategories(subscriptions, 160, SummaryPeriod.ANNUAL).getOrThrow().total

        assertEquals(BigInteger.valueOf(SUMMARY_TOTAL_CAP_YEN).add(BigInteger.valueOf(MAX_SUBSCRIPTION_AMOUNT)), total.exactYen)
        assertEquals(SUMMARY_TOTAL_CAP_YEN, total.display.amount)
        assertTrue(total.display.isCapped)
    }

    @Test
    fun `invalid exchange rate and item calculation failure fail the whole summary`() {
        val valid = subscription("valid", "Valid", 100)
        val largeUsd = subscription("large", "Large", MAX_SUBSCRIPTION_AMOUNT, currency = Currency.USD)

        assertTrue(summarizeCategories(listOf(valid), 0, SummaryPeriod.MONTHLY).isFailure)
        assertTrue(summarizeCategories(listOf(valid, largeUsd), Long.MAX_VALUE, SummaryPeriod.MONTHLY).isSuccess)
        assertTrue(summarizeCategories(listOf(valid, largeUsd.copy(amount = MAX_SUBSCRIPTION_AMOUNT + 1)), 160, SummaryPeriod.MONTHLY).isFailure)
        assertFalse(summarizeCategories(listOf(valid.copy(amount = -1)), 160, SummaryPeriod.MONTHLY).isSuccess)
    }
}
