package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.sharingJsonString
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot

data class SharingStartResponse(val workspaceId: String, val uploadId: String, val expiresAt: Long)

interface SharingStartApi {
    suspend fun startWorkspace(categoryCount: Int, subscriptionCount: Int, checksum: String, mutationId: String): SharingStartResponse
    suspend fun uploadCategoryChunk(workspaceId: String, uploadId: String, chunkIndex: Int, body: String, mutationId: String)
    suspend fun uploadSubscriptionChunk(workspaceId: String, uploadId: String, chunkIndex: Int, body: String, mutationId: String)
    suspend fun activate(workspaceId: String, uploadId: String, mutationId: String): SharingWorkspaceSnapshot
}

class SharingUploadClient(private val client: SharingApiClient) : SharingStartApi {
    override suspend fun startWorkspace(categoryCount: Int, subscriptionCount: Int, checksum: String, mutationId: String): SharingStartResponse {
        val response = client.request("POST", "/v1/sharing/workspaces", "{\"categoryCount\":$categoryCount,\"subscriptionCount\":$subscriptionCount,\"checksum\":${sharingJsonString(checksum)}}", mutationId = mutationId)
        return SharingJsonParser.parseStartResponse(response.body ?: throw invalidResponse())
    }

    override suspend fun uploadCategoryChunk(workspaceId: String, uploadId: String, chunkIndex: Int, body: String, mutationId: String) {
        val response = client.request("PUT", "/v1/sharing/workspaces/$workspaceId/uploads/$uploadId/categories/$chunkIndex", body, workspaceId, mutationId)
        SharingJsonParser.requireAccepted(response.body ?: throw invalidResponse())
    }

    override suspend fun uploadSubscriptionChunk(workspaceId: String, uploadId: String, chunkIndex: Int, body: String, mutationId: String) {
        val response = client.request("PUT", "/v1/sharing/workspaces/$workspaceId/uploads/$uploadId/subscriptions/$chunkIndex", body, workspaceId, mutationId)
        SharingJsonParser.requireAccepted(response.body ?: throw invalidResponse())
    }

    override suspend fun activate(workspaceId: String, uploadId: String, mutationId: String) = SharingJsonParser.parseWorkspace(
        client.request("POST", "/v1/sharing/workspaces/$workspaceId/uploads/$uploadId/activate", workspaceId = workspaceId, mutationId = mutationId).body
            ?: throw invalidResponse(),
    ).snapshot

    companion object {
        fun categoryBody(items: List<SharingCategorySnapshot>): String = "{\"categories\":[${items.joinToString(",") { item -> "{\"id\":${sharingJsonString(item.id)},\"name\":${sharingJsonString(item.name)},\"color\":${sharingJsonString(item.color)}}" }}]}"
        fun subscriptionBody(items: List<SharingSubscriptionSnapshot>): String = "{\"subscriptions\":[${items.joinToString(",") { item -> "{\"id\":${sharingJsonString(item.id)},\"serviceName\":${sharingJsonString(item.serviceName)},\"billingCycle\":${sharingJsonString(item.billingCycle.name)},\"amount\":${item.amount},\"currency\":${sharingJsonString(item.currency.name)},\"categoryId\":${item.categoryId?.let(::sharingJsonString) ?: "null"},\"status\":${sharingJsonString(item.status.name)}}" }}]}"
    }
}

private fun invalidResponse() = SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
