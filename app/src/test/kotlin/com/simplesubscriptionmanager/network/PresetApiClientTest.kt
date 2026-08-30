package com.simplesubscriptionmanager.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetApiClientTest {
    @Test
    fun `valid version and master response are parsed`() = runBlocking {
        val transport = RecordingTransport(
            ApiHttpResponse(200, "application/json; charset=utf-8", """
                {"version":1786838400000,"presets":[
                  {"serviceId":"example-video","serviceName":"Example Video","planId":"standard","planName":"","category":"動画配信","monthlyPrice":0,"annualPrice":12000,"currency":"JPY","future":"ignored"}
                ]}
            """),
        )
        val client = PresetApiClient("https://example.test", IdTokenProvider { "fake-token" }, transport)

        val response = client.getPresets()

        assertEquals(1786838400000L, response.version)
        assertEquals("example-video", response.presets.single().serviceId)
        assertEquals(0L, response.presets.single().monthlyPrice)
        assertEquals("https://example.test/v1/presets", transport.url)
        assertEquals("fake-token", transport.token)
    }

    @Test
    fun `version endpoint is parsed separately`() = runBlocking {
        val transport = RecordingTransport(ApiHttpResponse(200, "APPLICATION/JSON; charset=utf-8", "{\"version\":1}"))
        val client = PresetApiClient("https://example.test/", IdTokenProvider { "token" }, transport)

        assertEquals(1L, client.getPresetVersion().version)
        assertEquals("https://example.test/v1/preset-version", transport.url)
    }

    @Test
    fun `http failure does not expose response body`() = runBlocking {
        val client = PresetApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(500, "text/html", "secret infrastructure detail")),
        )

        val error = runCatching { client.getPresetVersion() }.exceptionOrNull() as PresetApiException

        assertEquals(ApiFailureKind.HTTP, error.kind)
        assertEquals("API request failed", error.message)
    }

    @Test
    fun `auth rate limit and server statuses are handled without parsing body`() = runBlocking {
        listOf(401, 429, 500, 503).forEach { status ->
            val client = PresetApiClient(
                tokenProvider = IdTokenProvider { "token" },
                transport = RecordingTransport(ApiHttpResponse(status, "application/json", "not safe to retain")),
            )

            val error = runCatching { client.getPresetVersion() }.exceptionOrNull() as PresetApiException

            assertEquals(ApiFailureKind.HTTP, error.kind)
            assertEquals("API request failed", error.message)
        }
    }

    @Test
    fun `transport failure is converted to a safe client exception`() = runBlocking {
        val client = PresetApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = ApiTransport { _, _ -> throw java.io.IOException("socket details") },
        )

        val error = runCatching { client.getPresetVersion() }.exceptionOrNull() as PresetApiException

        assertEquals(ApiFailureKind.TRANSPORT, error.kind)
        assertEquals("Network request failed", error.message)
    }

    @Test
    fun `non json success and malformed json are rejected`() = runBlocking {
        val wrongContentType = PresetApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "text/html", "{}")),
        )
        val malformed = PresetApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "not-json")),
        )

        assertEquals(ApiFailureKind.INVALID_RESPONSE, (runCatching { wrongContentType.getPresetVersion() }.exceptionOrNull() as PresetApiException).kind)
        assertEquals(ApiFailureKind.INVALID_RESPONSE, (runCatching { malformed.getPresetVersion() }.exceptionOrNull() as PresetApiException).kind)
    }

    @Test
    fun `authentication errors and header injection tokens are rejected`() = runBlocking {
        val authFailure = PresetApiClient(
            tokenProvider = IdTokenProvider { throw IllegalStateException("provider failure") },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}")),
        )
        val injectedToken = PresetApiClient(
            tokenProvider = IdTokenProvider { "token\r\nX-Leaked: value" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}")),
        )

        assertEquals(ApiFailureKind.AUTHENTICATION, (runCatching { authFailure.getPresetVersion() }.exceptionOrNull() as PresetApiException).kind)
        assertEquals(ApiFailureKind.AUTHENTICATION, (runCatching { injectedToken.getPresetVersion() }.exceptionOrNull() as PresetApiException).kind)
    }

    @Test
    fun `cancellation from authentication or transport is propagated`() = runBlocking {
        val authCancellation = CancellationException("cancelled")
        val authClient = PresetApiClient(
            tokenProvider = IdTokenProvider { throw authCancellation },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}")),
        )
        val transportCancellation = CancellationException("cancelled")
        val transportClient = PresetApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = ApiTransport { _, _ -> throw transportCancellation },
        )

        assertTrue(runCatching { authClient.getPresetVersion() }.exceptionOrNull() === authCancellation)
        assertTrue(runCatching { transportClient.getPresetVersion() }.exceptionOrNull() === transportCancellation)
    }

    @Test
    fun `base url must be absolute https without credentials or query`() {
        val token = IdTokenProvider { "token" }
        val transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}"))

        assertTrue(runCatching { PresetApiClient("http://example.test", token, transport) }.isFailure)
        assertTrue(runCatching { PresetApiClient("https://user:pass@example.test", token, transport) }.isFailure)
        assertTrue(runCatching { PresetApiClient("https://example.test?token=secret", token, transport) }.isFailure)
    }

    @Test
    fun `preset ordering duplicate and invalid fields are rejected`() {
        val invalidBodies = listOf(
            """{"version":1,"presets":[{"serviceId":"SVC","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":0,"annualPrice":null,"currency":"JPY"}]}""",
            """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":null,"annualPrice":null,"currency":"JPY"}]}""",
            """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":0,"annualPrice":null,"currency":"JPY"},{"serviceId":"svc","serviceName":"y","planId":"p","planName":"","category":"c","monthlyPrice":0,"annualPrice":null,"currency":"JPY"}]}""",
        )

        invalidBodies.forEach { body ->
            val error = runCatching { PresetJsonParser.parsePresets(body) }.exceptionOrNull()
            assertTrue(error is PresetApiException && (error as PresetApiException).kind == ApiFailureKind.INVALID_RESPONSE)
        }
    }

    @Test
    fun `prices at safe integer limit are accepted and values above it are rejected`() {
        val atLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":9007199254740991,"annualPrice":null,"currency":"JPY"}]}"""
        val aboveLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":9007199254740992,"annualPrice":null,"currency":"JPY"}]}"""

        assertEquals(9_007_199_254_740_991L, PresetJsonParser.parsePresets(atLimit).presets.single().monthlyPrice)
        val error = runCatching { PresetJsonParser.parsePresets(aboveLimit) }.exceptionOrNull()
        assertTrue(error is PresetApiException && (error as PresetApiException).kind == ApiFailureKind.INVALID_RESPONSE)
    }

    private class RecordingTransport(private val response: ApiHttpResponse) : ApiTransport {
        var url: String? = null
        var token: String? = null

        override suspend fun get(url: String, bearerToken: String): ApiHttpResponse {
            this.url = url
            this.token = bearerToken
            return response
        }
    }
}
