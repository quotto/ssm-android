package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.MAX_SAFE_INTEGER
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.data.sharingJsonString
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.squareup.moshi.JsonReader
import okio.Buffer

sealed interface SharingConflictItem {
    data class Category(val value: SharingCategorySnapshot) : SharingConflictItem
    data class Subscription(val value: SharingSubscriptionSnapshot) : SharingConflictItem
}

class SharingItemConflictException(
    val currentItem: SharingConflictItem?,
) : Exception("共有項目が競合しました")

interface SharingCrudApi {
    suspend fun mutate(operation: SharingOperationEntity)
    suspend fun getSnapshot(workspaceId: String): SharingWorkspaceSnapshot
    fun conflictItem(operation: SharingOperationEntity, error: SharingApiException): SharingConflictItem?
}

class SharingCrudApiClient(private val client: SharingApiClient) : SharingCrudApi {
    override suspend fun mutate(operation: SharingOperationEntity) {
        val type = runCatching { SharingOperationType.valueOf(operation.operation_type) }.getOrNull()
            ?: throw invalidRequest()
        val target = operation.target_item_id
        val (method, path) = when (type) {
            SharingOperationType.CRUD_CATEGORY_CREATE -> "POST" to "/v1/sharing/categories"
            SharingOperationType.CRUD_CATEGORY_UPDATE -> "PATCH" to "/v1/sharing/categories/${requireTarget(target)}"
            SharingOperationType.CRUD_CATEGORY_DELETE -> "DELETE" to "/v1/sharing/categories/${requireTarget(target)}"
            SharingOperationType.CRUD_SUBSCRIPTION_CREATE -> "POST" to "/v1/sharing/subscriptions"
            SharingOperationType.CRUD_SUBSCRIPTION_UPDATE -> "PATCH" to "/v1/sharing/subscriptions/${requireTarget(target)}"
            SharingOperationType.CRUD_SUBSCRIPTION_DELETE -> "DELETE" to "/v1/sharing/subscriptions/${requireTarget(target)}"
            else -> throw invalidRequest()
        }
        val response = client.request(
            method = method,
            path = path,
            body = operation.request_body ?: throw invalidRequest(),
            workspaceId = operation.workspace_id ?: throw invalidRequest(),
            mutationId = operation.item_mutation_id ?: throw invalidRequest(),
        )
        requireJson(response)
        SharingCrudJsonParser.requireMutationResponse(response.body ?: throw invalidResponse(), type)
    }

    override suspend fun getSnapshot(workspaceId: String) = client.getWorkspaceSnapshot(workspaceId)

    override fun conflictItem(operation: SharingOperationEntity, error: SharingApiException): SharingConflictItem? {
        if (error.errorCode != "ITEM_CONFLICT") return null
        val body = error.responseBody ?: return null
        return SharingCrudJsonParser.parseConflict(body, operation.operation_type)
    }

    private fun requireTarget(value: String?): String {
        val target = value ?: throw invalidRequest()
        runCatching { com.simplesubscriptionmanager.data.SharingSnapshotValidator.requireUuid(target, "item ID") }
            .getOrElse { throw invalidRequest() }
        return target
    }

    private fun requireJson(response: ApiHttpResponse) {
        if (response.contentType?.substringBefore(';')?.trim()?.equals("application/json", true) != true) {
            throw invalidResponse()
        }
    }

    private fun invalidRequest() = SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "Sharing request validation failed")
    private fun invalidResponse() = SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
}

internal object SharingCrudBodies {
    fun categoryCreate(value: SharingCategorySnapshot): String {
        validateCategory(value)
        return "{\"id\":${sharingJsonString(value.id)},\"name\":${sharingJsonString(value.name)},\"color\":${sharingJsonString(value.color)}}"
    }

    fun categoryUpdate(value: SharingCategorySnapshot, revision: Long): String {
        validateCategory(value)
        return "{\"expectedRevision\":$revision,\"name\":${sharingJsonString(value.name)},\"color\":${sharingJsonString(value.color)}}"
    }

    fun subscriptionCreate(value: SharingSubscriptionSnapshot): String {
        validateSubscription(value)
        return subscriptionFields(value, "{\"id\":${sharingJsonString(value.id)},")
    }
    fun subscriptionUpdate(value: SharingSubscriptionSnapshot, revision: Long): String {
        validateSubscription(value)
        return subscriptionFields(value, "{\"expectedRevision\":$revision,")
    }
    fun delete(revision: Long) = "{\"expectedRevision\":$revision}"

    private fun subscriptionFields(value: SharingSubscriptionSnapshot, prefix: String) = prefix +
        "\"serviceName\":${sharingJsonString(value.serviceName)},\"billingCycle\":${sharingJsonString(value.billingCycle.name)}," +
        "\"amount\":${value.amount},\"currency\":${sharingJsonString(value.currency.name)},\"categoryId\":" +
        (value.categoryId?.let(::sharingJsonString) ?: "null") +
        ",\"status\":${sharingJsonString(value.status.name)}}"

    private fun validateCategory(value: SharingCategorySnapshot) =
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.validateUploadItems(listOf(value), emptyList()).getOrThrow()

    private fun validateSubscription(value: SharingSubscriptionSnapshot) {
        val categories = value.categoryId?.let {
            listOf(SharingCategorySnapshot(it, "参照", "#EF5350", createdAt = 1, updatedAt = 1))
        }.orEmpty()
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.validateUploadItems(categories, listOf(value)).getOrThrow()
    }
}

private object SharingCrudJsonParser {
    fun requireMutationResponse(body: String, type: SharingOperationType) {
        val reader = JsonReader.of(Buffer().writeUtf8(body))
        var workspaceRevision: Long? = null
        var itemRevision: Long? = null
        var uncategorized: Long? = null
        reader.beginObject()
        while (reader.hasNext()) when (reader.nextName()) {
            "workspaceRevision" -> workspaceRevision = reader.nextLong()
            "itemRevision" -> itemRevision = reader.nextLong()
            "uncategorizedSubscriptionCount" -> uncategorized = reader.nextLong()
            else -> reader.skipValue()
        }
        reader.endObject()
        if (reader.peek() != JsonReader.Token.END_DOCUMENT || workspaceRevision !in 1..MAX_SAFE_INTEGER ||
            (type !in setOf(SharingOperationType.CRUD_CATEGORY_DELETE, SharingOperationType.CRUD_SUBSCRIPTION_DELETE) && itemRevision !in 1..MAX_SAFE_INTEGER) ||
            (type == SharingOperationType.CRUD_CATEGORY_DELETE && uncategorized !in 0L..1_000L)
        ) throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
    }

    fun parseConflict(body: String, operationType: String): SharingConflictItem? {
        val reader = JsonReader.of(Buffer().writeUtf8(body))
        return try {
            var result: SharingConflictItem? = null
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() != "error") reader.skipValue() else {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() != "currentItem") reader.skipValue() else {
                            val rawValue = reader.readJsonValue()
                            if (rawValue != null) {
                                @Suppress("UNCHECKED_CAST")
                                val value = rawValue as? Map<String, Any?> ?: error("currentItem")
                                result = if (operationType.contains("CATEGORY")) {
                                    SharingConflictItem.Category(parseCategory(value))
                                } else {
                                    SharingConflictItem.Subscription(parseSubscription(value))
                                }
                            }
                        }
                    }
                    reader.endObject()
                }
            }
            reader.endObject()
            result
        } catch (error: Exception) {
            throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
        }
    }

    private fun parseCategory(value: Map<String, Any?>) = SharingCategorySnapshot(
        id = value.string("id"), name = value.string("name"), color = value.string("color"),
        revision = value.long("revision"), createdAt = value.long("createdAt"), updatedAt = value.long("updatedAt"),
    ).also { com.simplesubscriptionmanager.data.SharingSnapshotValidator.validateUploadItems(listOf(it), emptyList()).getOrThrow() }

    private fun parseSubscription(value: Map<String, Any?>) = SharingSubscriptionSnapshot(
        id = value.string("id"), serviceName = value.string("serviceName"),
        billingCycle = BillingCycle.valueOf(value.string("billingCycle")), amount = value.long("amount"),
        currency = Currency.valueOf(value.string("currency")), categoryId = value["categoryId"] as? String,
        status = Status.valueOf(value.string("status")), revision = value.long("revision"),
        createdAt = value.long("createdAt"), updatedAt = value.long("updatedAt"),
    ).also {
        val categories = it.categoryId?.let { id -> listOf(SharingCategorySnapshot(id, "参照", "#EF5350", createdAt = 1, updatedAt = 1)) }.orEmpty()
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.validateUploadItems(categories, listOf(it)).getOrThrow()
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.requireRevision(it.revision, "revision")
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.requireEpochMillis(it.createdAt, "createdAt")
        com.simplesubscriptionmanager.data.SharingSnapshotValidator.requireEpochMillis(it.updatedAt, "updatedAt")
        require(it.createdAt <= it.updatedAt)
    }

    private fun Map<String, Any?>.string(name: String) = this[name] as? String ?: error(name)
    private fun Map<String, Any?>.long(name: String): Long {
        val number = this[name] as? Number ?: error(name)
        val result = number.toLong()
        if (number.toDouble() != result.toDouble() || result < 0) error(name)
        return result
    }
}
