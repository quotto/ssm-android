package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonReader.Token
import okio.Buffer

data class SharingInvitationPreview(
    val label: String,
    val expiresAt: Long,
    val canAccept: Boolean,
)

interface SharingInvitationApi {
    suspend fun preview(token: String): SharingInvitationPreview
    suspend fun accept(token: String, mutationId: String): SharingWorkspaceSnapshot
}

/** 招待tokenは引数の処理中だけ扱い、フィールドや永続化層へ保存しない。 */
class SharingInvitationApiClient(
    private val client: SharingApiClient,
) : SharingInvitationApi {
    override suspend fun preview(token: String): SharingInvitationPreview {
        validateToken(token)
        val response = client.request("GET", "/v1/sharing/invitations/$token")
        if (!isJson(response.contentType) || response.body == null) throw invalidResponse()
        return parsePreview(response.body)
    }

    override suspend fun accept(token: String, mutationId: String): SharingWorkspaceSnapshot {
        validateToken(token)
        val response = client.request(
            method = "POST",
            path = "/v1/sharing/invitations/$token/accept",
            mutationId = mutationId,
        )
        if (!isJson(response.contentType) || response.body == null) throw invalidResponse()
        return SharingJsonParser.parseWorkspace(response.body).snapshot
    }

    private fun validateToken(token: String) {
        if (!TOKEN_PATTERN.matches(token)) throw SharingApiException(
            SharingApiFailureKind.NON_RETRYABLE,
            "Sharing invitation request validation failed",
        )
    }

    private fun parsePreview(body: String): SharingInvitationPreview {
        try {
            val reader = JsonReader.of(Buffer().writeUtf8(body))
            var label: String? = null
            var expiresAt: Long? = null
            var canAccept: Boolean? = null
            val fields = HashSet<String>()
            if (reader.peek() != Token.BEGIN_OBJECT) throw IllegalArgumentException()
            reader.beginObject()
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (!fields.add(field)) throw IllegalArgumentException()
                when (field) {
                    "label" -> {
                        if (reader.peek() != Token.STRING) throw IllegalArgumentException()
                        label = reader.nextString()
                    }
                    "expiresAt" -> {
                        if (reader.peek() != Token.NUMBER) throw IllegalArgumentException()
                        expiresAt = reader.nextString().toLongOrNull() ?: throw IllegalArgumentException()
                    }
                    "canAccept" -> {
                        if (reader.peek() != Token.BOOLEAN) throw IllegalArgumentException()
                        canAccept = reader.nextBoolean()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (reader.peek() != Token.END_DOCUMENT) throw IllegalArgumentException()
            val validLabel = label ?: throw IllegalArgumentException()
            if (validLabel.isBlank() || validLabel != validLabel.trim() ||
                validLabel.codePointCount(0, validLabel.length) !in 1..30 ||
                validLabel.codePoints().anyMatch { Character.isISOControl(it) }
            ) throw IllegalArgumentException()
            val validExpiresAt = expiresAt ?: throw IllegalArgumentException()
            SharingSnapshotValidator.requireEpochMillis(validExpiresAt, "expiresAt")
            return SharingInvitationPreview(validLabel, validExpiresAt, canAccept ?: throw IllegalArgumentException())
        } catch (_: SharingApiException) {
            throw invalidResponse()
        } catch (_: Exception) {
            throw invalidResponse()
        }
    }

    private fun isJson(contentType: String?): Boolean =
        contentType?.substringBefore(';')?.trim()?.equals("application/json", ignoreCase = true) == true

    private companion object {
        val TOKEN_PATTERN = Regex("[A-Za-z0-9_-]{43,128}")
    }
}

private fun invalidResponse() = SharingApiException(
    SharingApiFailureKind.INVALID_RESPONSE,
    "Sharing response validation failed",
)
