package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonReader.Token
import okio.Buffer
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

fun interface IdTokenProvider {
    suspend fun getIdToken(): String

    /** 401応答後だけ、現在のFirebase tokenを強制更新する。既存providerは通常取得へフォールバックする。 */
    suspend fun refreshIdToken(): String = getIdToken()
}

data class ApiHttpResponse(
    val statusCode: Int,
    val contentType: String?,
    val body: String?,
    val errorCode: String? = null,
)

fun interface ApiTransport {
    suspend fun get(url: String, bearerToken: String): ApiHttpResponse

    /** 共有APIのworkspace hintなどを付ける拡張。既存transportは従来のGETへフォールバックする。 */
    suspend fun get(
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
    ): ApiHttpResponse = get(url, bearerToken)

    suspend fun get(
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
        maxBodyBytes: Int,
    ): ApiHttpResponse = get(url, bearerToken, headers)

    suspend fun request(
        method: String,
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
        body: String?,
        maxBodyBytes: Int,
    ): ApiHttpResponse {
        if (method == "GET" && body == null) return get(url, bearerToken, headers, maxBodyBytes)
        throw PresetApiException(ApiFailureKind.HTTP, "API request failed")
    }
}

class UrlConnectionTransport(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 10_000,
) : ApiTransport {
    override suspend fun get(url: String, bearerToken: String): ApiHttpResponse = withContext(Dispatchers.IO) {
        getInternal(url, bearerToken, emptyMap())
    }

    override suspend fun get(
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
    ): ApiHttpResponse = withContext(Dispatchers.IO) {
        getInternal(url, bearerToken, headers)
    }

    override suspend fun get(
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
        maxBodyBytes: Int,
    ): ApiHttpResponse = withContext(Dispatchers.IO) {
        getInternal(url, bearerToken, headers, maxBodyBytes)
    }

    override suspend fun request(
        method: String,
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
        body: String?,
        maxBodyBytes: Int,
    ): ApiHttpResponse = withContext(Dispatchers.IO) {
        getInternal(url, bearerToken, headers, maxBodyBytes, method, body)
    }

    private fun getInternal(
        url: String,
        bearerToken: String,
        headers: Map<String, String>,
        maxBodyBytes: Int? = null,
        method: String = "GET",
        requestBody: String? = null,
    ): ApiHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            doInput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
            requestMethod = method
            if (requestBody != null) {
                doOutput = true
                val requestBytes = requestBody.toByteArray(Charsets.UTF_8)
                setFixedLengthStreamingMode(requestBytes.size)
            }
        }
        return try {
            requestBody?.let { requestBodyValue ->
                connection.outputStream.use { it.write(requestBodyValue.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val contentType = connection.getHeaderField("Content-Type")
            val body = if (status in 200..299) {
                readBody(connection, maxBodyBytes)
            } else {
                // Error bodies may contain infrastructure details. Do not read or retain them.
                null
            }
            val errorCode = if (status in 200..299) null else readErrorCode(connection)
            ApiHttpResponse(status, contentType, body, errorCode)
        } catch (error: IOException) {
            throw PresetApiException(ApiFailureKind.TRANSPORT, "Network request failed", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun readBody(connection: HttpURLConnection, maxBodyBytes: Int?): String {
        if (maxBodyBytes == null) {
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        val bytes = ByteArray(maxBodyBytes + 1)
        var count = 0
        connection.inputStream.use { stream ->
            while (count < bytes.size) {
                val read = stream.read(bytes, count, bytes.size - count)
                if (read <= 0) break
                count += read
            }
        }
        if (count > maxBodyBytes) {
            throw PresetApiException(ApiFailureKind.INVALID_RESPONSE, "API response validation failed")
        }
        return bytes.copyOf(count).toString(Charsets.UTF_8)
    }

    /** エラー本文全体を保存せず、共有APIの失効判定に必要なcodeだけを上限付きで取り出す。 */
    private fun readErrorCode(connection: HttpURLConnection): String? {
        val stream = connection.errorStream ?: return null
        val maxBytes = 16 * 1024
        val bytes = ByteArray(maxBytes + 1)
        var count = 0
        stream.use {
            while (count < bytes.size) {
                val read = it.read(bytes, count, bytes.size - count)
                if (read <= 0) break
                count += read
            }
        }
        if (count > maxBytes) return null
        return runCatching {
            val reader = JsonReader.of(Buffer().write(bytes, 0, count))
            var code: String? = null
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "error" -> {
                        if (reader.peek() != Token.BEGIN_OBJECT) return@runCatching null
                        reader.beginObject()
                        while (reader.hasNext()) {
                            if (reader.nextName() == "code" && reader.peek() == Token.STRING) {
                                code = reader.nextString().takeIf { it.length <= 64 }
                            } else {
                                reader.skipValue()
                            }
                        }
                        reader.endObject()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            code
        }.getOrNull()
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
