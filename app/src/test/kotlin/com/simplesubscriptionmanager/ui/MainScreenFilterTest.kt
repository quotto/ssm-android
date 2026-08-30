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
}
