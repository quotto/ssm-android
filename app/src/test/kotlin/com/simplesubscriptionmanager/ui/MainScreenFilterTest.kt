package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import org.junit.Assert.assertEquals
import org.junit.Test

class MainScreenFilterTest {
    private val subscriptions = listOf(
        Subscription("Netflix", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "娯楽"),
        Subscription("net radio", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "音楽"),
        Subscription("ニュース", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "娯楽", status = Status.INACTIVE),
    )

    @Test
    fun `filters active services by case insensitive partial query`() {
        assertEquals(
            listOf("Netflix"),
            filterSubscriptions(subscriptions, query = "FLI", showInactive = false).map { it.serviceName },
        )
    }

    @Test
    fun `show inactive false excludes inactive services`() {
        assertEquals(
            listOf("Netflix", "net radio"),
            filterSubscriptions(subscriptions, query = "", showInactive = false).map { it.serviceName },
        )
    }

    @Test
    fun `show inactive explicitly includes inactive services`() {
        assertEquals(
            listOf("ニュース"),
            filterSubscriptions(subscriptions, query = "", showInactive = true)
                .filter { it.status == Status.INACTIVE }.map { it.serviceName },
        )
    }

    @Test
    fun `selected categories use OR semantics and preserve category-less subscriptions`() {
        val categorized = listOf(
            Subscription("Video", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "動画", categoryId = "video"),
            Subscription("Music", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "音楽", categoryId = "music"),
            Subscription("Other", BillingCycle.MONTHLY, 100, Currency.JPY),
        )

        assertEquals(
            listOf("Video", "Music"),
            filterSubscriptions(categorized, query = "", showInactive = false, selectedCategoryIds = setOf("video", "music"))
                .map { it.serviceName },
        )
        assertEquals(
            listOf("Other"),
            filterSubscriptions(categorized, query = "", showInactive = false, includeUncategorized = true)
                .map { it.serviceName },
        )
    }

    @Test
    fun `category filter combines with query and inactive status using AND semantics`() {
        val categorized = listOf(
            Subscription("Video active", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "動画", categoryId = "video"),
            Subscription("Video inactive", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "動画", categoryId = "video", status = Status.INACTIVE),
            Subscription("Music active", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "音楽", categoryId = "music"),
        )

        assertEquals(
            listOf("Video inactive"),
            filterSubscriptions(
                categorized,
                query = "inactive",
                showInactive = true,
                selectedCategoryIds = setOf("video"),
            ).map { it.serviceName },
        )
    }

    @Test
    fun `empty category selection means no category restriction`() {
        assertEquals(
            subscriptions.map { it.serviceName }.filterNot { it == "ニュース" },
            filterSubscriptions(subscriptions, query = "", showInactive = false, selectedCategoryIds = emptySet())
                .map { it.serviceName },
        )
    }
}
