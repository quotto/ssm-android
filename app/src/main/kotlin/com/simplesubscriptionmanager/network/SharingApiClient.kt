package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.BuildConfig
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import com.simplesubscriptionmanager.data.SharingSnapshotValidator
import kotlinx.coroutines.CancellationException
import java.net.HttpURLConnection
import java.net.URI

private const val MAX_WORKSPACE_SNAPSHOT_BYTES = 1 * 1024 * 1024
private const val MAX_MUTATION_BODY_BYTES = 256 * 1024

enum class SharingApiFailureKind {
    AUTHENTICATION,
    RETRYABLE,
    NON_RETRYABLE,
    INVALID_RESPONSE,
    REVOCATION,
}

class SharingApiException(
    val kind: SharingApiFailureKind,
    message: String,
    val statusCode: Int? = null,
    val errorCode: String? = null,
    internal val responseBody: String? = null,
) : Exception(message)

fun interface SharingSnapshotApi {
    suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot
}

class SharingApiClient(
    baseUrl: String = BuildConfig.API_BASE_URL,
    private val tokenProvider: IdTokenProvider,
    private val transport: ApiTransport = UrlConnectionTransport(),
) : SharingSnapshotApi {
    private val baseUrl = validateBaseUrl(baseUrl)

    override suspend fun getWorkspaceSnapshot(workspaceId: String?): SharingWorkspaceSnapshot {
        val response = request(
            method = "GET",
            path = "/v1/sharing/workspace",
            workspaceId = workspaceId,
        )
        if (!isJsonContentType(response.contentType) || response.body == null) {
            throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
        }
        return SharingJsonParser.parseWorkspace(response.body).snapshot
    }

    suspend fun getWorkspaceSnapshot(): SharingWorkspaceSnapshot = getWorkspaceSnapshot(null)

    /** #84以降のmutation実装が同じ認証・再送・分類経路を利用できる共通request。 */
    suspend fun request(
        method: String,
        path: String,
        body: String? = null,
        workspaceId: String? = null,
        mutationId: String? = null,
    ): ApiHttpResponse {
        validateRequest(method, path, body, workspaceId, mutationId)
        val headers = buildMap {
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json; charset=utf-8")
            workspaceId?.let { put("X-Workspace-Id", it) }
            mutationId?.let { put("X-Mutation-Id", it) }
        }
        val response = execute(method, "$baseUrl$path", headers, body)
        if (response.statusCode !in 200..299) throw classify(response)
        if (response.body?.toByteArray(Charsets.UTF_8)?.size?.let { it > MAX_WORKSPACE_SNAPSHOT_BYTES } == true) {
            throw SharingApiException(SharingApiFailureKind.INVALID_RESPONSE, "Sharing response validation failed")
        }
        return response
    }

    private suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): ApiHttpResponse {
        var token = getToken(forceRefresh = false)
        var refreshed = false
        while (true) {
            val response = try {
                transport.request(
                    method = method,
                    url = url,
                    bearerToken = token,
                    headers = headers,
                    body = body,
                    maxBodyBytes = MAX_WORKSPACE_SNAPSHOT_BYTES,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: PresetApiException) {
                throw SharingApiException(
                    if (error.kind == ApiFailureKind.AUTHENTICATION) {
                        SharingApiFailureKind.AUTHENTICATION
                    } else if (error.kind == ApiFailureKind.INVALID_RESPONSE) {
                        SharingApiFailureKind.INVALID_RESPONSE
                    } else {
                        SharingApiFailureKind.RETRYABLE
                    },
                    "Sharing API request failed",
                )
            } catch (error: Exception) {
                throw SharingApiException(
                    SharingApiFailureKind.RETRYABLE,
                    "Sharing API request failed",
                )
            }
            if (response.statusCode != HttpURLConnection.HTTP_UNAUTHORIZED || refreshed) return response
            refreshed = true
            token = getToken(forceRefresh = true)
        }
    }

    private fun validateRequest(
        method: String,
        path: String,
        body: String?,
        workspaceId: String?,
        mutationId: String?,
    ) {
        try {
            require(method in SUPPORTED_METHODS) { "method" }
            val uri = URI(path)
            require(path.startsWith("/") && !uri.isAbsolute && uri.rawQuery == null && uri.rawFragment == null) { "path" }
            require(path.none { it.isISOControl() || it == '\\' }) { "path" }
            require(!path.contains("//")) { "path" }
            require(path.split('/').none { it == "." || it == ".." }) { "path" }
            body?.let { require(it.toByteArray(Charsets.UTF_8).size <= MAX_MUTATION_BODY_BYTES) { "body" } }
            workspaceId?.let { SharingSnapshotValidator.requireUuid(it, "workspace ID") }
            mutationId?.let { SharingSnapshotValidator.requireUuid(it, "mutation ID") }
        } catch (_: Exception) {
            throw SharingApiException(SharingApiFailureKind.NON_RETRYABLE, "Sharing request validation failed")
        }
    }

    private suspend fun getToken(forceRefresh: Boolean): String {
        val token = try {
            if (forceRefresh) tokenProvider.refreshIdToken() else tokenProvider.getIdToken()
        } catch (error: CancellationException) {
            throw error
        } catch (error: PresetApiException) {
            throw SharingApiException(SharingApiFailureKind.AUTHENTICATION, "Sharing authentication failed")
        } catch (error: Exception) {
            throw SharingApiException(SharingApiFailureKind.AUTHENTICATION, "Sharing authentication failed")
        }
        if (token.isBlank() || token.any { it == '\r' || it == '\n' }) {
            throw SharingApiException(SharingApiFailureKind.AUTHENTICATION, "Sharing authentication failed")
        }
        return token
    }

    private fun classify(response: ApiHttpResponse): SharingApiException {
        val kind = when {
            response.errorCode == "INVALID_SNAPSHOT" -> SharingApiFailureKind.NON_RETRYABLE
            response.statusCode == HttpURLConnection.HTTP_UNAUTHORIZED -> SharingApiFailureKind.AUTHENTICATION
            response.statusCode == HttpURLConnection.HTTP_GONE &&
                response.errorCode in REVOCATION_CODES -> SharingApiFailureKind.REVOCATION
            response.statusCode == 408 || response.statusCode == 425 || response.statusCode == 429 ||
                response.statusCode in 500..599 -> SharingApiFailureKind.RETRYABLE
            else -> SharingApiFailureKind.NON_RETRYABLE
        }
        return SharingApiException(
            kind = kind,
            message = "Sharing API request failed",
            statusCode = response.statusCode,
            errorCode = response.errorCode,
            responseBody = if (response.errorCode == "ITEM_CONFLICT") response.body else null,
        )
    }

    private fun isJsonContentType(contentType: String?): Boolean =
        contentType?.substringBefore(';')?.trim()?.equals("application/json", ignoreCase = true) == true

    private companion object {
        val SUPPORTED_METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE")
        val REVOCATION_CODES = setOf("SHARING_REVOKED", "WORKSPACE_DELETED")

        fun validateBaseUrl(raw: String): String {
            val uri = try {
                URI(raw)
            } catch (_: Exception) {
                throw IllegalArgumentException("API base URL is invalid")
            }
            require(uri.scheme.equals("https", ignoreCase = true)) { "API base URL must use HTTPS" }
            require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null) {
                "API base URL is invalid"
            }
            return raw.trimEnd('/')
        }
    }
}
