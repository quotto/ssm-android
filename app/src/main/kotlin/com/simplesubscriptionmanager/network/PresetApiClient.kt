package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

fun interface IdTokenProvider {
    suspend fun getIdToken(): String
}

data class ApiHttpResponse(
    val statusCode: Int,
    val contentType: String?,
    val body: String?,
)

fun interface ApiTransport {
    suspend fun get(url: String, bearerToken: String): ApiHttpResponse
}

class UrlConnectionTransport(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 10_000,
) : ApiTransport {
    override suspend fun get(url: String, bearerToken: String): ApiHttpResponse = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            doInput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            val contentType = connection.getHeaderField("Content-Type")
            val body = if (status == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                // Error bodies may contain infrastructure details. Do not read or retain them.
                null
            }
            ApiHttpResponse(status, contentType, body)
        } catch (error: IOException) {
            throw PresetApiException(ApiFailureKind.TRANSPORT, "Network request failed", error)
        } finally {
            connection.disconnect()
        }
    }
}

class PresetApiClient(
    baseUrl: String = BuildConfig.API_BASE_URL,
    private val tokenProvider: IdTokenProvider,
    private val transport: ApiTransport = UrlConnectionTransport(),
) : PresetApi {
    private val baseUrl = validateBaseUrl(baseUrl)

    override suspend fun getPresetVersion(): PresetVersionResponse =
        PresetJsonParser.parseVersion(request("/v1/preset-version"))

    override suspend fun getPresets(): PresetsResponse =
        PresetJsonParser.parsePresets(request("/v1/presets"))

    private suspend fun request(path: String): String {
        val token = try {
            tokenProvider.getIdToken()
        } catch (error: CancellationException) {
            throw error
        } catch (error: PresetApiException) {
            throw error
        } catch (error: Exception) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed", error)
        }
        if (token.isBlank() || token.any { it == '\r' || it == '\n' }) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        }
        val response = try {
            transport.get("$baseUrl$path", token)
        } catch (error: CancellationException) {
            throw error
        } catch (error: PresetApiException) {
            throw error
        } catch (error: Exception) {
            throw PresetApiException(ApiFailureKind.TRANSPORT, "Network request failed", error)
        }
        if (response.statusCode != HttpURLConnection.HTTP_OK) {
            throw PresetApiException(ApiFailureKind.HTTP, "API request failed", null)
        }
        if (!isJsonContentType(response.contentType)) {
            throw PresetApiException(ApiFailureKind.INVALID_RESPONSE, "API response validation failed")
        }
        return response.body ?: throw PresetApiException(ApiFailureKind.INVALID_RESPONSE, "API response validation failed")
    }

    private fun isJsonContentType(contentType: String?): Boolean {
        if (contentType == null) return false
        return contentType.substringBefore(';').trim().equals("application/json", ignoreCase = true)
    }

    private companion object {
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
