package com.simplesubscriptionmanager.domain

import java.math.BigInteger

enum class BillingCycle { MONTHLY, ANNUAL }
enum class Currency { JPY, USD }
enum class Status { ACTIVE, INACTIVE }

private const val MAX_NAME_CODE_POINTS = 100
const val MAX_SUBSCRIPTION_AMOUNT = 100_000_000L
const val SUMMARY_TOTAL_CAP_YEN = 1_000_000_000_000L

data class TotalYen(val amount: Long, val isCapped: Boolean = false)

data class Subscription(
    val serviceName: String,
    val billingCycle: BillingCycle,
    val amount: Long,
    val currency: Currency,
    val categoryName: String? = null,
    val categoryId: String? = null,
    val categoryColor: String? = null,
    val status: Status = Status.ACTIVE,
    val id: String = "",
)

fun validateName(value: String): Result<String> {
    if (value.codePoints().anyMatch { Character.isISOControl(it) }) {
        return Result.failure(IllegalArgumentException("制御文字は入力できません"))
    }
    if (value.firstOrNull()?.isNameWhitespace() == true) {
        return Result.failure(IllegalArgumentException("名称の先頭に空白は入力できません"))
    }
    val normalized = value.trimEnd { it.isNameWhitespace() }
    if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length) > MAX_NAME_CODE_POINTS) {
        return Result.failure(IllegalArgumentException("名称は1〜100文字で入力してください"))
    }
    return Result.success(normalized)
}

fun validateOptionalName(value: String): Result<String?> {
    if (value.codePoints().anyMatch { Character.isISOControl(it) }) {
        return Result.failure(IllegalArgumentException("制御文字は入力できません"))
    }
    if (value.trimEnd { it.isNameWhitespace() }.isEmpty()) return Result.success(null)
    return validateName(value).map { it.ifEmpty { null } }
}

internal fun String.hasNameBoundaryWhitespace(): Boolean =
    firstOrNull()?.isNameWhitespace() == true || lastOrNull()?.isNameWhitespace() == true

private fun Char.isNameWhitespace(): Boolean =
    isWhitespace() || Character.isSpaceChar(this) || this == '\uFEFF'

fun validateAmount(value: String): Result<Long> {
    if (!value.matches(Regex("\\d+"))) return Result.failure(IllegalArgumentException("0以上の整数を入力してください"))
    val amount = value.toLongOrNull() ?: return Result.failure(IllegalArgumentException("金額が大きすぎます"))
    return if (amount in 0..MAX_SUBSCRIPTION_AMOUNT) Result.success(amount)
    else if (amount > MAX_SUBSCRIPTION_AMOUNT) Result.failure(IllegalArgumentException("金額は100,000,000以下で入力してください"))
    else Result.failure(IllegalArgumentException("0以上の整数を入力してください"))
}

fun validateExchangeRate(value: String): Result<Long> {
    if (!value.matches(Regex("\\d+"))) {
        return Result.failure(IllegalArgumentException("換算レートは1以上の整数を入力してください"))
    }
    val rate = value.toLongOrNull()
        ?: return Result.failure(IllegalArgumentException("換算レートが大きすぎます"))
    return if (rate > 0) Result.success(rate)
    else Result.failure(IllegalArgumentException("換算レートは1以上の整数を入力してください"))
}

fun validateBillingCycle(value: String): Result<BillingCycle> = runCatching { BillingCycle.valueOf(value) }
    .fold({ Result.success(it) }, { Result.failure(IllegalArgumentException("支払周期が不正です")) })

fun validateCurrency(value: String): Result<Currency> = runCatching { Currency.valueOf(value) }
    .fold({ Result.success(it) }, { Result.failure(IllegalArgumentException("通貨が不正です")) })

fun validateStatus(value: String): Result<Status> = runCatching { Status.valueOf(value) }
    .fold({ Result.success(it) }, { Result.failure(IllegalArgumentException("ステータスが不正です")) })

fun validateSubscription(subscription: Subscription, exchangeRate: Long? = null): Result<Subscription> {
    val serviceName = validateName(subscription.serviceName).getOrElse { return Result.failure(it) }
    val categoryName = validateOptionalName(subscription.categoryName.orEmpty()).getOrElse { return Result.failure(it) }
    if (subscription.amount !in 0..MAX_SUBSCRIPTION_AMOUNT) {
        if (subscription.amount > MAX_SUBSCRIPTION_AMOUNT) {
            return Result.failure(IllegalArgumentException("金額は100,000,000以下で入力してください"))
        }
        return Result.failure(IllegalArgumentException("金額は0以上の整数で入力してください"))
    }
    if (exchangeRate != null && exchangeRate < 1) {
        return Result.failure(IllegalArgumentException("換算レートは1以上の整数で入力してください"))
    }
    return Result.success(subscription.copy(serviceName = serviceName, categoryName = categoryName))
}

private fun calculationFailure(): Result<Long> =
    Result.failure(IllegalArgumentException("計算結果が大きすぎます"))

private fun yenAmountResult(subscription: Subscription, exchangeRate: Long): Result<Long> {
    if (exchangeRate < 1) return Result.failure(IllegalArgumentException("換算レートは1以上の整数で入力してください"))
    if (subscription.amount !in 0..MAX_SUBSCRIPTION_AMOUNT) {
        return if (subscription.amount > MAX_SUBSCRIPTION_AMOUNT) {
            Result.failure(IllegalArgumentException("金額は100,000,000以下で入力してください"))
        } else {
            Result.failure(IllegalArgumentException("金額は0以上の整数で入力してください"))
        }
    }
    if (subscription.currency == Currency.JPY) return Result.success(subscription.amount)
    return try {
        Result.success(Math.multiplyExact(subscription.amount, exchangeRate))
    } catch (_: ArithmeticException) {
        calculationFailure()
    }
}

fun monthlyAmountYenResult(subscription: Subscription, exchangeRate: Long): Result<Long> {
    val yen = yenAmountResult(subscription, exchangeRate).getOrElse { return Result.failure(it) }
    if (subscription.billingCycle == BillingCycle.MONTHLY) return Result.success(yen)
    return try {
        Result.success(Math.addExact(yen / 12, if (yen % 12 == 0L) 0L else 1L))
    } catch (_: ArithmeticException) {
        calculationFailure()
    }
}

fun annualAmountYenResult(subscription: Subscription, exchangeRate: Long): Result<Long> {
    val yen = yenAmountResult(subscription, exchangeRate).getOrElse { return Result.failure(it) }
    if (subscription.billingCycle == BillingCycle.ANNUAL) return Result.success(yen)
    return try {
        Result.success(Math.multiplyExact(yen, 12L))
    } catch (_: ArithmeticException) {
        calculationFailure()
    }
}

private fun exactYenAmount(subscription: Subscription, exchangeRate: Long): Result<BigInteger> {
    if (exchangeRate < 1) return Result.failure(IllegalArgumentException("換算レートは1以上の整数を入力してください"))
    if (subscription.amount !in 0..MAX_SUBSCRIPTION_AMOUNT) {
        return if (subscription.amount > MAX_SUBSCRIPTION_AMOUNT) {
            Result.failure(IllegalArgumentException("金額は100,000,000以下で入力してください"))
        } else {
            Result.failure(IllegalArgumentException("金額は0以上の整数で入力してください"))
        }
    }
    val amount = BigInteger.valueOf(subscription.amount)
    return if (subscription.currency == Currency.USD) {
        Result.success(amount.multiply(BigInteger.valueOf(exchangeRate)))
    } else {
        Result.success(amount)
    }
}

fun monthlyAmountYenExact(subscription: Subscription, exchangeRate: Long): Result<BigInteger> {
    val yen = exactYenAmount(subscription, exchangeRate).getOrElse { return Result.failure(it) }
    if (subscription.billingCycle == BillingCycle.MONTHLY) return Result.success(yen)
    val divided = yen.divideAndRemainder(BigInteger.valueOf(12))
    return Result.success(divided[0] + if (divided[1].signum() == 0) BigInteger.ZERO else BigInteger.ONE)
}

fun annualAmountYenExact(subscription: Subscription, exchangeRate: Long): Result<BigInteger> {
    val yen = exactYenAmount(subscription, exchangeRate).getOrElse { return Result.failure(it) }
    return if (subscription.billingCycle == BillingCycle.MONTHLY) {
        Result.success(yen.multiply(BigInteger.valueOf(12)))
    } else {
        Result.success(yen)
    }
}

fun monthlyAmountYen(subscription: Subscription, exchangeRate: Long): Long {
    return monthlyAmountYenResult(subscription, exchangeRate).getOrThrow()
}

fun annualAmountYen(subscription: Subscription, exchangeRate: Long): Long {
    return annualAmountYenResult(subscription, exchangeRate).getOrThrow()
}

fun totalMonthlyYenResult(subscriptions: Iterable<Subscription>, exchangeRate: Long): Result<Long> {
    var total = 0L
    subscriptions.filter { it.status == Status.ACTIVE }.forEach {
        val amount = monthlyAmountYenResult(it, exchangeRate).getOrElse { error -> return Result.failure(error) }
        total = try {
            Math.addExact(total, amount)
        } catch (_: ArithmeticException) {
            return calculationFailure()
        }
    }
    return Result.success(total)
}

fun totalAnnualYenResult(subscriptions: Iterable<Subscription>, exchangeRate: Long): Result<Long> {
    var total = 0L
    subscriptions.filter { it.status == Status.ACTIVE }.forEach {
        val amount = annualAmountYenResult(it, exchangeRate).getOrElse { error -> return Result.failure(error) }
        total = try {
            Math.addExact(total, amount)
        } catch (_: ArithmeticException) {
            return calculationFailure()
        }
    }
    return Result.success(total)
}

private fun totalYenDisplayResult(
    subscriptions: Iterable<Subscription>,
    exchangeRate: Long,
    amount: (Subscription, Long) -> Result<Long>,
): Result<TotalYen> {
    var total = 0L
    subscriptions.filter { it.status == Status.ACTIVE }.forEach { subscription ->
        val value = amount(subscription, exchangeRate).getOrElse { error ->
            if (error.message == "計算結果が大きすぎます") return Result.success(TotalYen(SUMMARY_TOTAL_CAP_YEN, true))
            return Result.failure(error)
        }
        if (value > SUMMARY_TOTAL_CAP_YEN || total > SUMMARY_TOTAL_CAP_YEN - value) {
            return Result.success(TotalYen(SUMMARY_TOTAL_CAP_YEN, true))
        }
        total = Math.addExact(total, value)
    }
    return Result.success(TotalYen(total))
}

fun totalMonthlyYenDisplayResult(subscriptions: Iterable<Subscription>, exchangeRate: Long): Result<TotalYen> =
    totalYenDisplayResult(subscriptions, exchangeRate, ::monthlyAmountYenResult)

fun totalAnnualYenDisplayResult(subscriptions: Iterable<Subscription>, exchangeRate: Long): Result<TotalYen> =
    totalYenDisplayResult(subscriptions, exchangeRate, ::annualAmountYenResult)

fun totalMonthlyYen(subscriptions: Iterable<Subscription>, exchangeRate: Long): Long =
    totalMonthlyYenResult(subscriptions, exchangeRate).getOrThrow()

fun totalAnnualYen(subscriptions: Iterable<Subscription>, exchangeRate: Long): Long =
    totalAnnualYenResult(subscriptions, exchangeRate).getOrThrow()

fun buildPresetServiceName(serviceName: String, planName: String): String {
    val combined = if (planName.isEmpty()) serviceName else "$serviceName（$planName）"
    val codePointCount = combined.codePointCount(0, combined.length)
    if (codePointCount <= MAX_NAME_CODE_POINTS) return combined
    return combined.substring(0, combined.offsetByCodePoints(0, MAX_NAME_CODE_POINTS))
}
