package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.data.sharingJsonString
import com.squareup.moshi.JsonReader
import okio.Buffer

data class SharingInvitationCreated(val inviteUrl: String, val expiresAt: Long)

interface SharingLifecycleApi {
    suspend fun createInvitation(workspaceId: String, label: String): SharingInvitationCreated
    suspend fun updateMemberLabel(workspaceId: String, membershipId: String, label: String, mutationId: String): Long
    suspend fun removeMember(workspaceId: String, membershipId: String, mutationId: String): Long
    suspend fun leave(workspaceId: String, mutationId: String)
    suspend fun deleteWorkspace(workspaceId: String, expectedWorkspaceRevision: Long, mutationId: String)
    suspend fun getSnapshot(workspaceId: String): SharingWorkspaceSnapshot
}

class SharingLifecycleApiClient(private val client: SharingApiClient) : SharingLifecycleApi {
    override suspend fun createInvitation(workspaceId: String, label: String): SharingInvitationCreated {
        validateUuid(workspaceId, "workspace ID")
        validateLabel(label)
        val response = client.request("POST", "/v1/sharing/invitations", "{\"label\":${sharingJsonString(label)}}", workspaceId)
        return parseInvitation(response)
    }

    override suspend fun removeMember(workspaceId: String, membershipId: String, mutationId: String): Long {
        validateUuid(workspaceId, "workspace ID"); validateUuid(membershipId, "membership ID")
        return parseWorkspaceRevision(client.request("DELETE", "/v1/sharing/members/$membershipId", workspaceId = workspaceId, mutationId = mutationId))
    }

    override suspend fun updateMemberLabel(workspaceId: String, membershipId: String, label: String, mutationId: String): Long {
        validateUuid(workspaceId, "workspace ID"); validateUuid(membershipId, "membership ID"); validateLabel(label)
        return parseWorkspaceRevision(client.request("PATCH", "/v1/sharing/members/$membershipId", "{\"label\":${sharingJsonString(label)}}", workspaceId, mutationId))
    }

    override suspend fun leave(workspaceId: String, mutationId: String) {
        validateUuid(workspaceId, "workspace ID")
        val response = client.request("POST", "/v1/sharing/leave", workspaceId = workspaceId, mutationId = mutationId)
        parseBoolean(response, "left")
    }

    override suspend fun deleteWorkspace(workspaceId: String, expectedWorkspaceRevision: Long, mutationId: String) {
        validateUuid(workspaceId, "workspace ID")
        SharingSnapshotValidator.requireRevision(expectedWorkspaceRevision, "expected workspace revision")
        val response = client.request("DELETE", "/v1/sharing/workspace", "{\"expectedWorkspaceRevision\":$expectedWorkspaceRevision}", workspaceId, mutationId)
        parseBoolean(response, "deleted")
    }

    override suspend fun getSnapshot(workspaceId: String) = client.getWorkspaceSnapshot(workspaceId)

    private fun parseInvitation(response: ApiHttpResponse): SharingInvitationCreated {
        try {
            require(response.contentType?.substringBefore(';')?.trim()?.equals("application/json", true) == true)
            val reader = JsonReader.of(Buffer().writeUtf8(response.body ?: error("body")))
            var url: String? = null; var expires: Long? = null
            val fields = HashSet<String>()
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                require(fields.add(name))
                when (name) {
                "inviteUrl" -> url = reader.nextString()
                "expiresAt" -> expires = reader.nextLong()
                else -> reader.skipValue()
                }
            }
            reader.endObject()
            require(reader.peek() == JsonReader.Token.END_DOCUMENT)
            val value = url ?: error("inviteUrl")
            require(value.startsWith("https://")); SharingSnapshotValidator.requireEpochMillis(expires ?: error("expiresAt"), "expiresAt")
            return SharingInvitationCreated(value, expires)
        } catch (_: Exception) { throw invalidResponse() }
    }

    private fun parseWorkspaceRevision(response: ApiHttpResponse): Long {
        try {
            require(response.contentType?.substringBefore(';')?.trim()?.equals("application/json", true) == true)
            val reader = JsonReader.of(Buffer().writeUtf8(response.body ?: error("body")))
            var revision: Long? = null; val fields = HashSet<String>(); reader.beginObject()
            while (reader.hasNext()) { val name = reader.nextName(); require(fields.add(name)); when (name) { "workspaceRevision" -> revision = reader.nextLong(); else -> reader.skipValue() } }
            reader.endObject(); require(reader.peek() == JsonReader.Token.END_DOCUMENT); SharingSnapshotValidator.requireRevision(revision ?: error("workspaceRevision"), "workspaceRevision")
            return revision
        } catch (_: Exception) { throw invalidResponse() }
    }

    private fun parseBoolean(response: ApiHttpResponse, name: String) {
        try {
            require(response.contentType?.substringBefore(';')?.trim()?.equals("application/json", true) == true)
            val reader = JsonReader.of(Buffer().writeUtf8(response.body ?: error("body"))); var value: Boolean? = null; val fields = HashSet<String>(); reader.beginObject()
            while (reader.hasNext()) { val field = reader.nextName(); require(fields.add(field)); when (field) { name -> value = reader.nextBoolean(); else -> reader.skipValue() } }
            reader.endObject(); require(reader.peek() == JsonReader.Token.END_DOCUMENT); require(value == true)
        } catch (_: Exception) { throw invalidResponse() }
    }

    private fun validateUuid(value: String, field: String) = try { SharingSnapshotValidator.requireUuid(value, field) } catch (_: Exception) { throw invalidRequest() }
    private fun validateLabel(value: String) { if (value.isBlank() || value != value.trim() || value.codePointCount(0, value.length) !in 1..30 || value.codePoints().anyMatch { Character.isISOControl(it) }) throw invalidRequest() }
    private fun invalidRequest() = SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "Sharing request validation failed")
    private fun invalidResponse() = SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
}
