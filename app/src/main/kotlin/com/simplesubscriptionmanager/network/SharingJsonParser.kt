package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingMemberSnapshot
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.data.SelfMembership
import com.simplesubscriptionmanager.data.WorkspaceStateResponse
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonReader.Token
import kotlinx.coroutines.CancellationException
import okio.Buffer
import java.math.BigDecimal
import java.math.BigInteger

private const val MAX_SAFE_JSON_INTEGER = 9_007_199_254_740_991L

object SharingJsonParser {
    fun parseStartResponse(body: String): SharingStartResponse = parse(body) { reader ->
        var workspaceId: String? = null
        var uploadId: String? = null
        var expiresAt: Long? = null
        val fields = HashSet<String>()
        beginObject(reader, "start response")
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("start response duplicate field")
            when (field) {
                "workspaceId" -> workspaceId = readString(reader, "workspaceId")
                "uploadId" -> uploadId = readString(reader, "uploadId")
                "expiresAt" -> expiresAt = readInteger(reader, "expiresAt")
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val result = SharingStartResponse(
            workspaceId ?: invalid("workspaceId"),
            uploadId ?: invalid("uploadId"),
            expiresAt ?: invalid("expiresAt"),
        )
        SharingSnapshotValidator.requireUuid(result.workspaceId, "workspaceId")
        SharingSnapshotValidator.requireUuid(result.uploadId, "uploadId")
        SharingSnapshotValidator.requireEpochMillis(result.expiresAt, "expiresAt")
        result
    }

    fun requireAccepted(body: String) = parse(body) { reader ->
        var accepted = false
        var seen = false
        beginObject(reader, "upload progress")
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "accepted" -> {
                    requireToken(reader, Token.BOOLEAN, "accepted")
                    accepted = reader.nextBoolean()
                    seen = true
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        require(seen && accepted) { "accepted" }
    }

    fun parseWorkspace(body: String): WorkspaceStateResponse = parse(body) { reader ->
        var snapshot: SharingWorkspaceSnapshot? = null
        var self: SelfMembership? = null
        val fields = HashSet<String>()
        beginObject(reader, "workspace response")
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("workspace response duplicate field")
            when (field) {
                "snapshot" -> snapshot = readSnapshot(reader)
                "selfMembership" -> self = readSelfMembership(reader)
                else -> invalid("workspace response unknown field")
            }
        }
        reader.endObject()
        val value = snapshot ?: invalid("snapshot")
        val membership = self ?: invalid("selfMembership")
        val matches = value.members.filter { it.membershipId == membership.membershipId && it.role == membership.role }
        require(matches.size == 1) { "selfMembership must match exactly one member" }
        WorkspaceStateResponse(value.copy(role = membership.role, selfMembershipId = membership.membershipId), membership)
    }

    private fun readSelfMembership(reader: JsonReader): SelfMembership {
        val fields = HashSet<String>()
        beginObject(reader, "selfMembership")
        var id: String? = null
        var role: SharingRole? = null
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("selfMembership duplicate field")
            when (field) {
                "membershipId" -> id = readString(reader, "selfMembership.membershipId")
                "role" -> role = readRole(reader, "selfMembership.role")
                else -> invalid("selfMembership unknown field")
            }
        }
        reader.endObject()
        val membershipId = id ?: invalid("selfMembership.membershipId")
        SharingSnapshotValidator.requireUuid(membershipId, "selfMembership.membershipId")
        return SelfMembership(membershipId, role ?: invalid("selfMembership.role"))
    }

    private fun readSnapshot(reader: JsonReader): SharingWorkspaceSnapshot {
        var workspaceId: String? = null
        var workspaceRevision: Long? = null
        var members: List<SharingMemberSnapshot>? = null
        var categories: List<SharingCategorySnapshot>? = null
        var subscriptions: List<SharingSubscriptionSnapshot>? = null
        val fields = HashSet<String>()
        beginObject(reader, "snapshot")
        while (reader.hasNext()) {
            val field = reader.nextName()
            if (!fields.add(field)) invalid("snapshot duplicate field")
            when (field) {
                "workspaceId" -> workspaceId = readString(reader, "workspaceId")
                "workspaceRevision" -> workspaceRevision = readInteger(reader, "workspaceRevision")
                "members" -> members = readMembers(reader)
                "categories" -> categories = readCategories(reader)
                "subscriptions" -> subscriptions = readSubscriptions(reader)
                else -> invalid("snapshot unknown field")
            }
        }
        reader.endObject()
        val snapshot = SharingWorkspaceSnapshot(
            id = workspaceId ?: invalid("workspaceId"),
            revision = workspaceRevision ?: invalid("workspaceRevision"),
            role = SharingRole.MEMBER,
            members = members ?: invalid("members"),
            categories = categories ?: invalid("categories"),
            subscriptions = subscriptions ?: invalid("subscriptions"),
        )
        SharingSnapshotValidator.validate(snapshot).getOrElse { invalid("snapshot") }
        return snapshot
    }

    private fun readMembers(reader: JsonReader): List<SharingMemberSnapshot> {
        requireToken(reader, Token.BEGIN_ARRAY, "members")
        val result = ArrayList<SharingMemberSnapshot>()
        reader.beginArray()
        while (reader.hasNext()) {
            val index = result.size
            beginObject(reader, "members[$index]")
            var membershipId: String? = null
            var role: SharingRole? = null
            var label: String? = null
            var labelSeen = false
            val fields = HashSet<String>()
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (!fields.add(field)) invalid("members[$index] duplicate field")
                when (field) {
                    "membershipId" -> membershipId = readString(reader, "members[$index].membershipId")
                    "role" -> role = readRole(reader, "members[$index].role")
                    "label" -> {
                        labelSeen = true
                        label = if (reader.peek() == Token.NULL) {
                            reader.nextNull<Unit>()
                            null
                        } else {
                            readString(reader, "members[$index].label")
                        }
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            result += SharingMemberSnapshot(
                membershipId ?: invalid("members[$index].membershipId"),
                role ?: invalid("members[$index].role"),
                if (labelSeen) label else invalid("members[$index].label"),
            )
        }
        reader.endArray()
        return result
    }

    private fun readCategories(reader: JsonReader): List<SharingCategorySnapshot> {
        requireToken(reader, Token.BEGIN_ARRAY, "categories")
        val result = ArrayList<SharingCategorySnapshot>()
        reader.beginArray()
        while (reader.hasNext()) {
            val index = result.size
            beginObject(reader, "categories[$index]")
            var id: String? = null
            var name: String? = null
            var color: String? = null
            var revision: Long? = null
            var createdAt: Long? = null
            var updatedAt: Long? = null
            val fields = HashSet<String>()
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (!fields.add(field)) invalid("categories[$index] duplicate field")
                when (field) {
                    "id" -> id = readString(reader, "categories[$index].id")
                    "name" -> name = readString(reader, "categories[$index].name")
                    "color" -> color = readString(reader, "categories[$index].color")
                    "revision" -> revision = readInteger(reader, "categories[$index].revision")
                    "createdAt" -> createdAt = readInteger(reader, "categories[$index].createdAt")
                    "updatedAt" -> updatedAt = readInteger(reader, "categories[$index].updatedAt")
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            result += SharingCategorySnapshot(
                id ?: invalid("categories[$index].id"),
                name ?: invalid("categories[$index].name"),
                color ?: invalid("categories[$index].color"),
                revision ?: invalid("categories[$index].revision"),
                createdAt ?: invalid("categories[$index].createdAt"),
                updatedAt ?: invalid("categories[$index].updatedAt"),
            )
        }
        reader.endArray()
        return result
    }

    private fun readSubscriptions(reader: JsonReader): List<SharingSubscriptionSnapshot> {
        requireToken(reader, Token.BEGIN_ARRAY, "subscriptions")
        val result = ArrayList<SharingSubscriptionSnapshot>()
        reader.beginArray()
        while (reader.hasNext()) {
            val index = result.size
            beginObject(reader, "subscriptions[$index]")
            var id: String? = null
            var serviceName: String? = null
            var billingCycle: BillingCycle? = null
            var amount: Long? = null
            var currency: Currency? = null
            var categoryId: String? = null
            var categoryIdSeen = false
            var status: Status? = null
            var revision: Long? = null
            var createdAt: Long? = null
            var updatedAt: Long? = null
            val fields = HashSet<String>()
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (!fields.add(field)) invalid("subscriptions[$index] duplicate field")
                when (field) {
                    "id" -> id = readString(reader, "subscriptions[$index].id")
                    "serviceName" -> serviceName = readString(reader, "subscriptions[$index].serviceName")
                    "billingCycle" -> billingCycle = readBillingCycle(reader, "subscriptions[$index].billingCycle")
                    "amount" -> amount = readNonNegativeInteger(reader, "subscriptions[$index].amount")
                    "currency" -> currency = readCurrency(reader, "subscriptions[$index].currency")
                    "categoryId" -> {
                        categoryIdSeen = true
                        categoryId = if (reader.peek() == Token.NULL) {
                            reader.nextNull<Unit>()
                            null
                        } else {
                            readString(reader, "subscriptions[$index].categoryId")
                        }
                    }
                    "status" -> status = readStatus(reader, "subscriptions[$index].status")
                    "revision" -> revision = readInteger(reader, "subscriptions[$index].revision")
                    "createdAt" -> createdAt = readInteger(reader, "subscriptions[$index].createdAt")
                    "updatedAt" -> updatedAt = readInteger(reader, "subscriptions[$index].updatedAt")
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            result += SharingSubscriptionSnapshot(
                id ?: invalid("subscriptions[$index].id"),
                serviceName ?: invalid("subscriptions[$index].serviceName"),
                billingCycle ?: invalid("subscriptions[$index].billingCycle"),
                amount ?: invalid("subscriptions[$index].amount"),
                currency ?: invalid("subscriptions[$index].currency"),
                if (categoryIdSeen) categoryId else invalid("subscriptions[$index].categoryId"),
                status ?: invalid("subscriptions[$index].status"),
                revision ?: invalid("subscriptions[$index].revision"),
                createdAt ?: invalid("subscriptions[$index].createdAt"),
                updatedAt ?: invalid("subscriptions[$index].updatedAt"),
            )
        }
        reader.endArray()
        return result
    }

    private fun readRole(reader: JsonReader, field: String): SharingRole = when (readString(reader, field)) {
        "OWNER" -> SharingRole.OWNER
        "MEMBER" -> SharingRole.MEMBER
        else -> invalid(field)
    }

    private fun readBillingCycle(reader: JsonReader, field: String): BillingCycle = when (readString(reader, field)) {
        "MONTHLY" -> BillingCycle.MONTHLY
        "ANNUAL" -> BillingCycle.ANNUAL
        else -> invalid(field)
    }

    private fun readCurrency(reader: JsonReader, field: String): Currency = when (readString(reader, field)) {
        "JPY" -> Currency.JPY
        "USD" -> Currency.USD
        else -> invalid(field)
    }

    private fun readStatus(reader: JsonReader, field: String): Status = when (readString(reader, field)) {
        "ACTIVE" -> Status.ACTIVE
        "INACTIVE" -> Status.INACTIVE
        else -> invalid(field)
    }

    private fun readString(reader: JsonReader, field: String): String {
        requireToken(reader, Token.STRING, field)
        return reader.nextString()
    }

    private fun readNonNegativeInteger(reader: JsonReader, field: String): Long {
        val value = readInteger(reader, field)
        if (value < 0) invalid(field)
        return value
    }

    private fun readInteger(reader: JsonReader, field: String): Long {
        requireToken(reader, Token.NUMBER, field)
        val value = try {
            BigDecimal(reader.nextString()).toBigIntegerExact()
        } catch (_: ArithmeticException) {
            invalid(field)
        } catch (_: NumberFormatException) {
            invalid(field)
        }
        if (value < BigInteger.ZERO || value > BigInteger.valueOf(MAX_SAFE_JSON_INTEGER)) invalid(field)
        return value.toLong()
    }

    private fun requireToken(reader: JsonReader, expected: Token, field: String) {
        if (reader.peek() != expected) invalid(field)
    }

    private fun beginObject(reader: JsonReader, field: String) = requireToken(reader, Token.BEGIN_OBJECT, field).also { reader.beginObject() }

    private inline fun <T> parse(body: String, block: (JsonReader) -> T): T {
        val reader = JsonReader.of(Buffer().writeUtf8(body))
        return try {
            val result = block(reader)
            if (reader.peek() != Token.END_DOCUMENT) invalid("trailing JSON")
            result
        } catch (error: SharingApiException) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            invalid("JSON")
        }
    }

    private fun invalid(field: String): Nothing = throw SharingApiException(
        SharingApiFailureKind.INVALID_RESPONSE,
        "Sharing response validation failed",
    )
}
