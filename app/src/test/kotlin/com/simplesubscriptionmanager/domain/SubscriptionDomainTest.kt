package com.simplesubscriptionmanager.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class SubscriptionDomainTest {
    @Test
    fun `service name is trimmed and control characters are rejected`() {
        assertEquals("動画", validateName("動画  ").getOrNull())
        assertTrue(validateName(" 動画").isFailure)
        assertTrue(validateName("\u00A0動画").isFailure)
        assertEquals("動画", validateName("動画\u00A0").getOrNull())
        assertTrue(validateName("動画\n").isFailure)
        assertTrue(validateName("a".repeat(101)).isFailure)
    }

    @Test
    fun `amount only accepts non-negative integers`() {
        assertTrue(validateAmount("0").isSuccess)
        assertTrue(validateAmount("1200").isSuccess)
        assertTrue(validateAmount("-1").isFailure)
        assertTrue(validateAmount("1.2").isFailure)
        assertTrue(validateAmount("").isFailure)
    }

    @Test
    fun `USD amount accepts up to two decimals and normalizes to cents`() {
        assertEquals(1200L, validateAmount("12", Currency.USD).getOrThrow())
        assertEquals(1230L, validateAmount("12.3", Currency.USD).getOrThrow())
        assertEquals(1234L, validateAmount("12.34", Currency.USD).getOrThrow())
        assertTrue(validateAmount(".5", Currency.USD).isFailure)
        assertTrue(validateAmount("12.", Currency.USD).isFailure)
        assertTrue(validateAmount("12.345", Currency.USD).isFailure)
        assertTrue(validateAmount("12,34", Currency.USD).isFailure)
        assertTrue(validateAmount("１２.３４", Currency.USD).isFailure)
        assertTrue(validateAmount("12.34", Currency.JPY).isFailure)
    }

    @Test
    fun `stored USD cents are displayed with exactly two fractional digits`() {
        assertEquals("0.01", formatAmountForInput(1, Currency.USD))
        assertEquals("12.30", formatAmountForInput(1230, Currency.USD))
        assertEquals("12.34", formatAmountForInput(1234, Currency.USD))
        assertEquals("1200", formatAmountForInput(1200, Currency.JPY))
    }

    @Test
    fun `USD cents are converted to yen with ceiling division`() {
        val monthly = Subscription("端数", BillingCycle.MONTHLY, 1, Currency.USD)
        val annual = Subscription("端数", BillingCycle.ANNUAL, 1, Currency.USD)

        assertEquals(2L, monthlyAmountYen(monthly, 160))
        assertEquals(24L, annualAmountYen(monthly, 160))
        assertEquals(1L, monthlyAmountYen(annual, 160))
        assertEquals(2L, annualAmountYen(annual, 160))
    }

    @Test
    fun `amount is capped at one hundred million for input`() {
        assertTrue(validateAmount("100000000").isSuccess)
        assertTrue(validateAmount("100000001").isFailure)
        assertTrue(validateSubscription(Subscription("上限超過", BillingCycle.MONTHLY, 100000001, Currency.JPY)).isFailure)
    }

    @Test
    fun `USD amount is capped at one million dollars in cents`() {
        assertEquals(MAX_USD_SUBSCRIPTION_AMOUNT_CENTS, validateAmount("1000000.00", Currency.USD).getOrThrow())
        assertTrue(validateAmount("1000000.01", Currency.USD).isFailure)
        assertEquals("米ドルの金額は1,000,000.00以下で入力してください", validateAmount("1000000.01", Currency.USD).exceptionOrNull()?.message)
        assertTrue(validateSubscription(Subscription("上限", BillingCycle.MONTHLY, MAX_USD_SUBSCRIPTION_AMOUNT_CENTS, Currency.USD)).isSuccess)
        assertTrue(validateSubscription(Subscription("上限超過", BillingCycle.MONTHLY, MAX_USD_SUBSCRIPTION_AMOUNT_CENTS + 1, Currency.USD)).isFailure)
        assertTrue(runCatching { formatAmountForInput(MAX_USD_SUBSCRIPTION_AMOUNT_CENTS + 1, Currency.USD) }.isFailure)
    }

    @Test
    fun `exchange rate has no subscription amount cap but must be a positive long`() {
        assertEquals(100000001L, validateExchangeRate("100000001").getOrThrow())
        assertTrue(validateExchangeRate("9223372036854775808").isFailure)
        assertTrue(validateExchangeRate("0").isFailure)
        assertTrue(validateExchangeRate("-1").isFailure)
        assertTrue(validateExchangeRate("1.5").isFailure)
        assertTrue(validateExchangeRate("").isFailure)
    }

    @Test
    fun `monthly and annual totals use ceiling division`() {
        val subscription = Subscription(
            serviceName = "動画",
            billingCycle = BillingCycle.ANNUAL,
            amount = 1000,
            currency = Currency.JPY,
            status = Status.ACTIVE,
        )
        assertEquals(84L, monthlyAmountYen(subscription, 160))
        assertEquals(1000L, annualAmountYen(subscription, 160))
    }

    @Test
    fun `usd amount uses configured exchange rate`() {
        val subscription = Subscription(
            serviceName = "動画",
            billingCycle = BillingCycle.MONTHLY,
            amount = 1000,
            currency = Currency.USD,
            status = Status.ACTIVE,
        )
        assertEquals(1600L, monthlyAmountYen(subscription, 160))
        assertEquals(19200L, annualAmountYen(subscription, 160))
    }

    @Test
    fun `inactive subscriptions are excluded from summary`() {
        val subscriptions = listOf(
            Subscription("有効", BillingCycle.MONTHLY, 100, Currency.JPY, status = Status.ACTIVE),
            Subscription("無効", BillingCycle.MONTHLY, 900, Currency.JPY, status = Status.INACTIVE),
        )
        assertEquals(100L, totalMonthlyYen(subscriptions, 160))
        assertFalse(subscriptions.last().status == Status.ACTIVE)
    }

    @Test
    fun `name limit counts unicode code points rather than utf16 code units`() {
        assertTrue(validateName("😀".repeat(100)).isSuccess)
        assertTrue(validateName("😀".repeat(101)).isFailure)
    }

    @Test
    fun `optional category validates code point boundary and control characters`() {
        assertEquals(100, validateOptionalName("😀".repeat(100)).getOrThrow()?.codePointCount(0, 200))
        assertTrue(validateOptionalName("😀".repeat(101)).isFailure)
        assertTrue(validateOptionalName("カテゴリ\u0000").isFailure)
        assertEquals(null, validateOptionalName("   ").getOrThrow())
    }

    @Test
    fun `subscription validation normalizes service and optional category`() {
        val input = Subscription("動画  ", BillingCycle.MONTHLY, 0, Currency.JPY, categoryName = "   ")
        val normalized = validateSubscription(input).getOrThrow()
        assertEquals("動画", normalized.serviceName)
        assertEquals(null, normalized.categoryName)
    }

    @Test
    fun `subscription validation rejects a negative amount and invalid exchange rate`() {
        val invalid = Subscription("動画", BillingCycle.MONTHLY, -1, Currency.JPY)
        assertTrue(validateSubscription(invalid).isFailure)
        assertTrue(validateExchangeRate("0").isFailure)
    }

    @Test
    fun `storage enum values are validated`() {
        assertEquals(BillingCycle.MONTHLY, validateBillingCycle("MONTHLY").getOrThrow())
        assertEquals(Currency.USD, validateCurrency("USD").getOrThrow())
        assertEquals(Status.INACTIVE, validateStatus("INACTIVE").getOrThrow())
        assertTrue(validateBillingCycle("WEEKLY").isFailure)
        assertTrue(validateCurrency("EUR").isFailure)
        assertTrue(validateStatus("PAUSED").isFailure)
    }

    @Test
    fun `all currency and billing combinations calculate free subscriptions`() {
        BillingCycle.entries.forEach { cycle ->
            Currency.entries.forEach { currency ->
                val subscription = Subscription("無料", cycle, 0, currency)
                assertEquals(0L, monthlyAmountYen(subscription, 160))
                assertEquals(0L, annualAmountYen(subscription, 160))
            }
        }
    }

    @Test
    fun `all paid currency and billing combinations calculate monthly and annual values`() {
        val cases = listOf(
            Subscription("JPY月", BillingCycle.MONTHLY, 100, Currency.JPY) to (100L to 1200L),
            Subscription("JPY年", BillingCycle.ANNUAL, 1000, Currency.JPY) to (84L to 1000L),
            Subscription("USD月", BillingCycle.MONTHLY, 1000, Currency.USD) to (1600L to 19200L),
            Subscription("USD年", BillingCycle.ANNUAL, 1000, Currency.USD) to (134L to 1600L),
        )
        cases.forEach { (subscription, expected) ->
            assertEquals(expected.first, monthlyAmountYen(subscription, 160))
            assertEquals(expected.second, annualAmountYen(subscription, 160))
        }
    }

    @Test
    fun `calculation reports overflow instead of wrapping`() {
        val monthlyUsd = Subscription("上限", BillingCycle.MONTHLY, MAX_USD_SUBSCRIPTION_AMOUNT_CENTS, Currency.USD)
        val usdResult = monthlyAmountYenResult(monthlyUsd, 2)
        assertTrue(usdResult.isSuccess)

        val overflowingUsd = monthlyUsd.copy(currency = Currency.USD)
        val overflowResult = monthlyAmountYenResult(overflowingUsd, Long.MAX_VALUE)
        assertTrue(overflowResult.isFailure)
        assertEquals("計算結果が大きすぎます", overflowResult.exceptionOrNull()?.message)

        val monthlyJpy = Subscription("上限", BillingCycle.MONTHLY, MAX_SUBSCRIPTION_AMOUNT, Currency.JPY)
        assertTrue(annualAmountYenResult(monthlyJpy, 160).isSuccess)
    }

    @Test
    fun `total reports overflow even when each annual amount fits`() {
        val amount = MAX_USD_SUBSCRIPTION_AMOUNT_CENTS
        val subscriptions = listOf(
            Subscription("一件目", BillingCycle.ANNUAL, amount, Currency.USD),
            Subscription("二件目", BillingCycle.ANNUAL, amount, Currency.USD),
        )
        val rate = Long.MAX_VALUE / (amount / 100)
        assertTrue(annualAmountYenResult(subscriptions.first(), rate).isSuccess)
        assertTrue(totalAnnualYenResult(subscriptions, rate).isFailure)
    }

    @Test
    fun `summary total exposes exact cap and capped marker`() {
        val cap = SUMMARY_TOTAL_CAP_YEN
        val exact = List(10_000) { Subscription("上限", BillingCycle.ANNUAL, MAX_SUBSCRIPTION_AMOUNT, Currency.JPY) }
        val exactTotal = totalAnnualYenDisplayResult(exact, 160).getOrThrow()
        assertEquals(cap, exactTotal.amount)
        assertTrue(!exactTotal.isCapped)

        val over = exact + Subscription("超過", BillingCycle.ANNUAL, 1, Currency.JPY)
        val overTotal = totalAnnualYenDisplayResult(over, 160).getOrThrow()
        assertEquals(cap, overTotal.amount)
        assertTrue(overTotal.isCapped)
    }

    @Test
    fun `summary recalculates USD values with the supplied exchange rate`() {
        val subscription = Subscription("為替", BillingCycle.MONTHLY, 1000, Currency.USD)
        assertEquals(1600L, totalMonthlyYenDisplayResult(listOf(subscription), 160).getOrThrow().amount)
        assertEquals(2000L, totalMonthlyYenDisplayResult(listOf(subscription), 200).getOrThrow().amount)
    }

    @Test
    fun `individual USD calculation keeps arbitrary precision at maximum rate`() {
        val subscription = Subscription("最大換算", BillingCycle.MONTHLY, MAX_USD_SUBSCRIPTION_AMOUNT_CENTS, Currency.USD)
        val expected = BigInteger.valueOf(MAX_USD_SUBSCRIPTION_AMOUNT_CENTS / 100).multiply(BigInteger.valueOf(Long.MAX_VALUE))
        assertEquals(expected, monthlyAmountYenExact(subscription, Long.MAX_VALUE).getOrThrow())
        assertEquals(expected.multiply(BigInteger.valueOf(12)), annualAmountYenExact(subscription, Long.MAX_VALUE).getOrThrow())
    }

    @Test
    fun `preset service name uses plan when present and truncates by code point`() {
        assertEquals("動画", buildPresetServiceName("動画", ""))
        assertEquals("動画（標準）", buildPresetServiceName("動画", "標準"))
        val result = buildPresetServiceName("😀".repeat(99), "A")
        assertEquals(100, result.codePointCount(0, result.length))
        assertEquals("😀".repeat(99) + "（", result)
    }
}
