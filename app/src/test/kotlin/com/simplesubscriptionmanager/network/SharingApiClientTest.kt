package com.simplesubscriptionmanager.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingApiClientTest {
    @Test
    fun `valid workspace snapshot is parsed and workspace hint is sent`() = runBlocking {
        val transport = RecordingTransport(
            ApiHttpResponse(200, "application/json; charset=utf-8", validSnapshotJson()),
        )
        val client = SharingApiClient(
            baseUrl = "https://example.test/",
            tokenProvider = IdTokenProvider { "token-1" },
            transport = transport,
        )

        val snapshot = client.getWorkspaceSnapshot("00000000-0000-4000-8000-000000000010")

        assertEquals("00000000-0000-4000-8000-000000000010", snapshot.id)
        assertEquals(7L, snapshot.revision)
        assertEquals("00000000-0000-4000-8000-000000000001", snapshot.members.single().membershipId)
        assertEquals("00000000-0000-4000-8000-000000000001", snapshot.selfMembershipId)
        assertEquals("https://example.test/v1/sharing/workspace", transport.url)
        assertEquals("token-1", transport.token)
        assertEquals(
            mapOf(
                "Accept" to "application/json",
                "X-Workspace-Id" to "00000000-0000-4000-8000-000000000010",
            ),
            transport.headers,
        )
    }

    @Test
    fun `USD subscription amount is parsed as integer cents and decimal JSON is rejected`() = runBlocking {
        val usdSnapshot = validSnapshotJson().replace(
            "\"amount\":500,\"currency\":\"JPY\"",
            "\"amount\":1234,\"currency\":\"USD\"",
        )
        val client = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", usdSnapshot)),
        )

        assertEquals(1234L, client.getWorkspaceSnapshot().subscriptions.single().amount)

        val decimalSnapshot = usdSnapshot.replace("\"amount\":1234", "\"amount\":12.34")
        val decimalClient = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", decimalSnapshot)),
        )
        val error = runCatching { decimalClient.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException
        assertEquals(SharingApiFailureKind.INVALID_RESPONSE, error.kind)
    }

    @Test
    fun `401 refreshes token once and retries the identical request`() = runBlocking {
        val transport = RecordingTransport(
            ApiHttpResponse(401, "application/json", null),
            ApiHttpResponse(200, "application/json", validSnapshotJson()),
        )
        var refreshCount = 0
        val client = SharingApiClient(
            tokenProvider = object : IdTokenProvider {
                override suspend fun getIdToken() = "expired"
                override suspend fun refreshIdToken(): String {
                    refreshCount++
                    return "fresh"
                }
            },
            transport = transport,
        )

        client.getWorkspaceSnapshot()

        assertEquals(1, refreshCount)
        assertEquals(listOf("expired", "fresh"), transport.tokens)
        assertEquals(2, transport.calls)
    }

    @Test
    fun `second 401 is an authentication failure without another retry`() = runBlocking {
        val transport = RecordingTransport(
            ApiHttpResponse(401, "application/json", null),
            ApiHttpResponse(401, "application/json", null),
        )
        val client = SharingApiClient(
            tokenProvider = object : IdTokenProvider {
                override suspend fun getIdToken() = "expired"
                override suspend fun refreshIdToken() = "fresh"
            },
            transport = transport,
        )

        val error = runCatching { client.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException

        assertEquals(SharingApiFailureKind.AUTHENTICATION, error.kind)
        assertEquals(2, transport.calls)
        assertNull(error.cause)
    }

    @Test
    fun `status errors are classified without retaining response body`() = runBlocking {
        mapOf(
            408 to SharingApiFailureKind.RETRYABLE,
            429 to SharingApiFailureKind.RETRYABLE,
            503 to SharingApiFailureKind.RETRYABLE,
            403 to SharingApiFailureKind.NON_RETRYABLE,
            422 to SharingApiFailureKind.NON_RETRYABLE,
            410 to SharingApiFailureKind.NON_RETRYABLE,
        ).forEach { (status, expected) ->
            val client = SharingApiClient(
                tokenProvider = IdTokenProvider { "token" },
                transport = RecordingTransport(ApiHttpResponse(status, "application/json", "secret")),
            )

            val error = runCatching { client.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException

            assertEquals(expected, error.kind)
            assertTrue(error.message!!.contains("Sharing API request failed"))
        }

        val revokedClient = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(
                ApiHttpResponse(410, "application/json", "secret", errorCode = "SHARING_REVOKED"),
            ),
        )
        val revoked = runCatching { revokedClient.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException
        assertEquals(SharingApiFailureKind.REVOCATION, revoked.kind)

        val invalidSnapshotClient = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(
                ApiHttpResponse(500, "application/json", "{}", errorCode = "INVALID_SNAPSHOT"),
            ),
        )
        val invalidSnapshot = runCatching { invalidSnapshotClient.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException
        assertEquals(SharingApiFailureKind.NON_RETRYABLE, invalidSnapshot.kind)
    }

    @Test
    fun `invalid content type and malformed snapshot are rejected`() = runBlocking {
        val wrongContentType = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "text/html", validSnapshotJson())),
        )
        val malformed = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(ApiHttpResponse(200, "application/json", "{}")),
        )

        assertEquals(
            SharingApiFailureKind.INVALID_RESPONSE,
            (runCatching { wrongContentType.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException).kind,
        )
        assertEquals(
            SharingApiFailureKind.INVALID_RESPONSE,
            (runCatching { malformed.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException).kind,
        )

        val oversized = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = RecordingTransport(
                ApiHttpResponse(200, "application/json", "{" + "x".repeat(1_048_576) + "}"),
            ),
        )
        assertEquals(
            SharingApiFailureKind.INVALID_RESPONSE,
            (runCatching { oversized.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException).kind,
        )
    }

    @Test
    fun `self membership must identify exactly one member with the same role`() = runBlocking {
        val missing = validSnapshotJson().replace(
            ",\n  \"selfMembership\":{\"membershipId\":\"00000000-0000-4000-8000-000000000001\",\"role\":\"OWNER\"}",
            "",
        )
        val unknown = validSnapshotJson().replace(
            "00000000-0000-4000-8000-000000000001\",\"role\":\"OWNER\"}",
            "00000000-0000-4000-8000-000000000099\",\"role\":\"OWNER\"}",
        )
        val wrongRole = validSnapshotJson().replace(
            "\"selfMembership\":{\"membershipId\":\"00000000-0000-4000-8000-000000000001\",\"role\":\"OWNER\"}",
            "\"selfMembership\":{\"membershipId\":\"00000000-0000-4000-8000-000000000001\",\"role\":\"MEMBER\"}",
        )

        listOf(missing, unknown, wrongRole).forEach { body ->
            val client = SharingApiClient(
                tokenProvider = IdTokenProvider { "token" },
                transport = RecordingTransport(ApiHttpResponse(200, "application/json", body)),
            )
            assertEquals(
                SharingApiFailureKind.INVALID_RESPONSE,
                (runCatching { client.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException).kind,
            )
        }
    }

    @Test
    fun `transport failure is retryable`() = runBlocking {
        val client = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = ApiTransport { _, _ -> throw java.io.IOException("socket detail") },
        )

        val error = runCatching { client.getWorkspaceSnapshot() }.exceptionOrNull() as SharingApiException

        assertEquals(SharingApiFailureKind.RETRYABLE, error.kind)
        assertEquals("Sharing API request failed", error.message)
    }

    @Test
    fun `common request sends method body and shared headers`() = runBlocking {
        val transport = RequestRecordingTransport(ApiHttpResponse(201, "application/json", "{}"))
        val client = SharingApiClient(
            tokenProvider = IdTokenProvider { "token" },
            transport = transport,
        )

        val response = client.request(
            method = "POST",
            path = "/v1/sharing/workspaces/00000000-0000-4000-8000-000000000010/uploads",
            body = "{\"value\":1}",
            workspaceId = "00000000-0000-4000-8000-000000000010",
            mutationId = "00000000-0000-4000-8000-000000000011",
        )

        assertEquals(201, response.statusCode)
        assertEquals("POST", transport.method)
        assertEquals("{\"value\":1}", transport.body)
        assertEquals("token", transport.token)
        assertEquals("application/json; charset=utf-8", transport.headers["Content-Type"])
        assertEquals("00000000-0000-4000-8000-000000000010", transport.headers["X-Workspace-Id"])
        assertEquals("00000000-0000-4000-8000-000000000011", transport.headers["X-Mutation-Id"])
    }

    @Test
    fun `401 retries same method path body and mutation id after forced refresh`() = runBlocking {
        val transport = RequestRecordingTransport(
            ApiHttpResponse(401, "application/json", null),
            ApiHttpResponse(200, "application/json", "{\"ok\":true}"),
        )
        var refreshCount = 0
        val client = SharingApiClient(
            tokenProvider = object : IdTokenProvider {
                override suspend fun getIdToken() = "expired"
                override suspend fun refreshIdToken(): String {
                    refreshCount++
                    return "fresh"
                }
            },
            transport = transport,
        )

        client.request(
            method = "PATCH",
            path = "/v1/sharing/subscriptions/00000000-0000-4000-8000-000000000030",
            body = "{\"name\":\"updated\"}",
            workspaceId = "00000000-0000-4000-8000-000000000010",
            mutationId = "00000000-0000-4000-8000-000000000011",
        )

        assertEquals(1, refreshCount)
        assertEquals(2, transport.requests.size)
        assertEquals(transport.requests[0].copy(token = "fresh"), transport.requests[1])
    }

    @Test
    fun `all supported methods use the common transport`() = runBlocking {
        listOf("GET", "POST", "PUT", "PATCH", "DELETE").forEach { method ->
            val transport = RequestRecordingTransport(ApiHttpResponse(200, "application/json", "{}"))
            SharingApiClient(
                tokenProvider = IdTokenProvider { "token" },
                transport = transport,
            ).request(method, "/v1/sharing/workspace", body = if (method == "GET") null else "{}")
            assertEquals(method, transport.method)
        }
    }

    @Test
    fun `unsafe path and oversized request body are rejected before transport`() = runBlocking {
        val transport = RequestRecordingTransport(ApiHttpResponse(200, "application/json", "{}"))
        val client = SharingApiClient(tokenProvider = IdTokenProvider { "token" }, transport = transport)

        val unsafePath = runCatching { client.request("GET", "https://evil.test/v1/sharing/workspace") }
            .exceptionOrNull() as SharingApiException
        val oversizedBody = runCatching {
            client.request("POST", "/v1/sharing/workspace", body = "{" + "x".repeat(256 * 1024) + "}")
        }.exceptionOrNull() as SharingApiException

        assertEquals(SharingApiFailureKind.NON_RETRYABLE, unsafePath.kind)
        assertEquals(SharingApiFailureKind.NON_RETRYABLE, oversizedBody.kind)
        assertEquals(0, transport.requests.size)
    }

    private class RecordingTransport(
        private vararg val responses: ApiHttpResponse,
    ) : ApiTransport {
        var calls: Int = 0
        var url: String? = null
        var token: String? = null
        var headers: Map<String, String> = emptyMap()
        val tokens = mutableListOf<String>()

        override suspend fun get(url: String, bearerToken: String): ApiHttpResponse = get(url, bearerToken, emptyMap())

        override suspend fun get(
            url: String,
            bearerToken: String,
            headers: Map<String, String>,
        ): ApiHttpResponse {
            this.url = url
            this.token = bearerToken
            this.headers = headers
            tokens += bearerToken
            return responses.getOrElse(calls++) { responses.last() }
        }
    }

    private data class Request(
        val method: String,
        val url: String,
        val token: String,
        val headers: Map<String, String>,
        val body: String?,
    )

    private class RequestRecordingTransport(
        private vararg val responses: ApiHttpResponse,
    ) : ApiTransport {
        val requests = mutableListOf<Request>()
        var method: String? = null
        var body: String? = null
        var token: String? = null
        var headers: Map<String, String> = emptyMap()

        override suspend fun get(url: String, bearerToken: String): ApiHttpResponse =
            error("common request should use request transport")

        override suspend fun request(
            method: String,
            url: String,
            bearerToken: String,
            headers: Map<String, String>,
            body: String?,
            maxBodyBytes: Int,
        ): ApiHttpResponse {
            this.method = method
            this.body = body
            this.token = bearerToken
            this.headers = headers
            requests += Request(method, url, bearerToken, headers, body)
            return responses.getOrElse(requests.size - 1) { responses.last() }
        }
    }

    private fun validSnapshotJson() = """
        {"snapshot":{
          "workspaceId":"00000000-0000-4000-8000-000000000010",
          "workspaceRevision":7,
          "members":[{"membershipId":"00000000-0000-4000-8000-000000000001","role":"OWNER","label":null}],
          "categories":[{"id":"00000000-0000-4000-8000-000000000020","name":"動画","color":"#EF5350","revision":2,"createdAt":1000,"updatedAt":2000}],
          "subscriptions":[{"id":"00000000-0000-4000-8000-000000000030","serviceName":"動画サービス","billingCycle":"MONTHLY","amount":500,"currency":"JPY","categoryId":"00000000-0000-4000-8000-000000000020","status":"ACTIVE","revision":3,"createdAt":1000,"updatedAt":3000}]
        },
          "selfMembership":{"membershipId":"00000000-0000-4000-8000-000000000001","role":"OWNER"}
        }
    """.trimIndent()
}
