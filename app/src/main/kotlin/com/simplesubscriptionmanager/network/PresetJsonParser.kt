package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.validateStoredAmount
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonReader.Token
import okio.Buffer
import java.math.BigDecimal
import java.math.BigInteger

private const val MAX_SAFE_JSON_INTEGER = 9_007_199_254_740_991L
private const val MAX_TEXT_CODE_POINTS = 100
private const val MAX_ID_CODE_POINTS = 64
private const val MAX_CATEGORY_CODE_POINTS = 50

/** Parses the public API contract without retaining or exposing response error bodies. */
object PresetJsonParser {
    fun parseVersion(body: String): PresetVersionResponse = parse(body) { reader ->
        var version: Long? = null
        val fields = HashSet<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("duplicate field")
            if (field == "version") version = requirePositiveVersion(reader, field)
            else reader.skipValue()
        }
        reader.endObject()
        PresetVersionResponse(version ?: invalid("version"))
    }

    fun parsePresets(body: String): PresetsResponse = parse(body) { reader ->
        var version: Long? = null
        var presets: List<PresetPayload>? = null
        val fields = HashSet<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("duplicate field")
            when (field) {
                "version" -> version = requirePositiveVersion(reader, field)
                "presets" -> presets = readPresets(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        PresetsResponse(version ?: invalid("version"), presets ?: invalid("presets"))
    }

    private fun readPresets(reader: JsonReader): List<PresetPayload> {
        if (reader.peek() != Token.BEGIN_ARRAY) invalid("presets")
        val result = ArrayList<PresetPayload>()
        var previous: Pair<String, String>? = null
        reader.beginArray()
        while (reader.hasNext()) {
            val index = result.size
            val preset = readPreset(reader, index)
            val current = preset.serviceId to preset.planId
            if (previous?.let { comparePair(it, current) >= 0 } == true) invalid("presets[$index] order")
            previous = current
            result += preset
        }
        reader.endArray()
        return result
    }

    private fun readPreset(reader: JsonReader, index: Int): PresetPayload {
        if (reader.peek() != Token.BEGIN_OBJECT) invalid("presets[$index]")
        var serviceId: String? = null
        var serviceName: String? = null
        var planId: String? = null
        var planName: String? = null
        var category: String? = null
        var monthlyPrice: BigDecimal? = null
        var annualPrice: BigDecimal? = null
        var monthlySeen = false
        var annualSeen = false
        var currency: String? = null
        val fields = HashSet<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("presets[$index] duplicate field")
            when (field) {
                "serviceId" -> serviceId = requireId(reader, "presets[$index].serviceId")
                "serviceName" -> serviceName = requireText(reader, MAX_TEXT_CODE_POINTS, "presets[$index].serviceName")
                "planId" -> planId = requireId(reader, "presets[$index].planId")
                "planName" -> planName = requireText(reader, MAX_TEXT_CODE_POINTS, "presets[$index].planName", allowEmpty = true)
                "category" -> category = requireText(reader, MAX_CATEGORY_CODE_POINTS, "presets[$index].category")
                "monthlyPrice" -> {
                    monthlySeen = true
                    monthlyPrice = readNullablePrice(reader, "presets[$index].monthlyPrice")
                }
                "annualPrice" -> {
                    annualSeen = true
                    annualPrice = readNullablePrice(reader, "presets[$index].annualPrice")
                }
                "currency" -> {
                    currency = requireString(reader, "presets[$index].currency")
                    if (currency != "JPY" && currency != "USD") invalid("presets[$index].currency")
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (!monthlySeen && !annualSeen) invalid("presets[$index] price")
        if (monthlyPrice == null && annualPrice == null) invalid("presets[$index] price")
        val resolvedCurrency = currency ?: invalid("presets[$index].currency")
        val currencyValue = Currency.valueOf(resolvedCurrency)
        val normalizedMonthlyPrice = monthlyPrice?.let { normalizePrice(it, currencyValue, "presets[$index].monthlyPrice") }
        val normalizedAnnualPrice = annualPrice?.let { normalizePrice(it, currencyValue, "presets[$index].annualPrice") }
        return PresetPayload(
            serviceId ?: invalid("presets[$index].serviceId"),
            serviceName ?: invalid("presets[$index].serviceName"),
            planId ?: invalid("presets[$index].planId"),
            planName ?: invalid("presets[$index].planName"),
            category ?: invalid("presets[$index].category"),
            normalizedMonthlyPrice,
            normalizedAnnualPrice,
            resolvedCurrency,
        )
    }

    private fun requirePositiveVersion(reader: JsonReader, field: String): Long {
        val value = requireInteger(reader, field)
        if (value !in 1..MAX_SAFE_JSON_INTEGER) invalid(field)
        return value
    }

    private fun readNullablePrice(reader: JsonReader, field: String): BigDecimal? {
        if (reader.peek() == Token.NULL) {
            reader.nextNull<Unit>()
            return null
        }
        if (reader.peek() != Token.NUMBER) invalid(field)
        val rawValue = reader.nextString()
        if ('e' in rawValue.lowercase()) invalid(field)
        val value = try {
            BigDecimal(rawValue)
        } catch (_: NumberFormatException) {
            invalid(field)
        }
        if (value.signum() < 0) invalid(field)
        return value
    }

    private fun normalizePrice(value: BigDecimal, currency: Currency, field: String): Long {
        val minorUnits = try {
            when (currency) {
                Currency.JPY -> value.toBigIntegerExact()
                Currency.USD -> {
                    if (value.scale() > 2) invalid(field)
                    value.movePointRight(2).toBigIntegerExact()
                }
            }
        } catch (_: ArithmeticException) {
            invalid(field)
        }
        val amount = try {
            minorUnits.longValueExact()
        } catch (_: ArithmeticException) {
            invalid(field)
        }
        validateStoredAmount(amount, currency).getOrElse { invalid(field) }
        return amount
    }

    private fun requireInteger(reader: JsonReader, field: String): Long {
        if (reader.peek() != Token.NUMBER) invalid(field)
        val exact = try {
            BigDecimal(reader.nextString()).toBigIntegerExact()
        } catch (_: ArithmeticException) {
            invalid(field)
        } catch (_: NumberFormatException) {
            invalid(field)
        }
        // サーバー共通の安全なJSON整数範囲をLong変換前に検証する。
        if (exact < BigInteger.valueOf(-MAX_SAFE_JSON_INTEGER) || exact > BigInteger.valueOf(MAX_SAFE_JSON_INTEGER)) invalid(field)
        return exact.toLong()
    }

    private fun requireId(reader: JsonReader, label: String): String {
        val value = requireString(reader, label)
        if (value.codePointCount(0, value.length) !in 1..MAX_ID_CODE_POINTS || !ID_PATTERN.matches(value)) invalid(label)
        return value
    }

    private fun requireText(reader: JsonReader, maxCodePoints: Int, label: String, allowEmpty: Boolean = false): String {
        val value = requireString(reader, label)
        val count = value.codePointCount(0, value.length)
        if (count > maxCodePoints || (!allowEmpty && count == 0) || value.codePoints().anyMatch { Character.isISOControl(it) }) invalid(label)
        if (value.isNotEmpty() && (value.first().isWhitespace() || value.last().isWhitespace())) invalid(label)
        return value
    }

    private fun requireString(reader: JsonReader, label: String): String {
        if (reader.peek() != Token.STRING) invalid(label)
        return reader.nextString()
    }

    private fun comparePair(left: Pair<String, String>, right: Pair<String, String>): Int {
        val service = left.first.compareTo(right.first)
        return if (service != 0) service else left.second.compareTo(right.second)
    }

    private inline fun <T> parse(body: String, block: (JsonReader) -> T): T {
        val reader = JsonReader.of(Buffer().writeUtf8(body))
        return try {
            val result = block(reader)
            if (reader.peek() != Token.END_DOCUMENT) invalid("trailing JSON")
            result
        } catch (error: PresetApiException) {
            throw error
        } catch (_: Exception) {
            invalid("JSON")
        }
    }

    private fun invalid(field: String): Nothing = throw PresetApiException(ApiFailureKind.INVALID_RESPONSE, "API response validation failed: $field")

    private val ID_PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$")
}
