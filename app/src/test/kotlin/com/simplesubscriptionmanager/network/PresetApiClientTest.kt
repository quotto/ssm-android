package com.simplesubscriptionmanager.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            transport = ApiTransport { _, _ -> throw java.io.IOException("secret-token service-name") },
        )

        val error = runCatching { client.getPresetVersion() }.exceptionOrNull() as PresetApiException

        assertEquals(ApiFailureKind.TRANSPORT, error.kind)
        assertEquals("Network request failed", error.message)
        assertNull(error.cause)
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
            tokenProvider = IdTokenProvider { throw IllegalStateException("secret-token service-name") },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}")),
        )
        val injectedToken = PresetApiClient(
            tokenProvider = IdTokenProvider { "token\r\nX-Leaked: value" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{\"version\":1}")),
        )

        val authError = runCatching { authFailure.getPresetVersion() }.exceptionOrNull() as PresetApiException
        assertEquals(ApiFailureKind.AUTHENTICATION, authError.kind)
        assertNull(authError.cause)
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
    fun `preset prices normalize USD dollars to cents and reject invalid currency precision`() {
        val jpyAtLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":100000000,"annualPrice":null,"currency":"JPY"}]}"""
        val usdAtLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":1000000.00,"annualPrice":null,"currency":"USD"}]}"""
        val usdWithTwoDecimals = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":12.34,"annualPrice":12.3,"currency":"USD"}]}"""
        val usdWithoutDecimals = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":12,"annualPrice":null,"currency":"USD"}]}"""
        val jpyAboveLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":100000001,"annualPrice":null,"currency":"JPY"}]}"""
        val usdAboveLimit = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":1000000.01,"annualPrice":null,"currency":"USD"}]}"""
        val decimalJpy = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":12.34,"annualPrice":null,"currency":"JPY"}]}"""
        val usdWithThreeDecimals = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":12.345,"annualPrice":null,"currency":"USD"}]}"""
        val usdWithExponent = """{"version":1,"presets":[{"serviceId":"svc","serviceName":"x","planId":"p","planName":"","category":"c","monthlyPrice":1e1,"annualPrice":null,"currency":"USD"}]}"""

        assertEquals(100_000_000L, PresetJsonParser.parsePresets(jpyAtLimit).presets.single().monthlyPrice)
        assertEquals(100_000_000L, PresetJsonParser.parsePresets(usdAtLimit).presets.single().monthlyPrice)
        PresetJsonParser.parsePresets(usdWithTwoDecimals).presets.single().also { preset ->
            assertEquals(1_234L, preset.monthlyPrice)
            assertEquals(1_230L, preset.annualPrice)
        }
        assertEquals(1_200L, PresetJsonParser.parsePresets(usdWithoutDecimals).presets.single().monthlyPrice)
        listOf(jpyAboveLimit, usdAboveLimit, decimalJpy, usdWithThreeDecimals, usdWithExponent).forEach { body ->
            val error = runCatching { PresetJsonParser.parsePresets(body) }.exceptionOrNull()
            assertTrue(error is PresetApiException && (error as PresetApiException).kind == ApiFailureKind.INVALID_RESPONSE)
        }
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
