package com.simplesubscriptionmanager.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SharingLifecycleApiTest {
    @Test fun `remove member sends persisted mutation and workspace headers`() = runBlocking {
        val transport = LifecycleTransport(ApiHttpResponse(200, "application/json", "{\"workspaceRevision\":8}"))
        val api = SharingLifecycleApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, transport))

        assertEquals(8L, api.removeMember(WORKSPACE_ID, MEMBER_ID, MUTATION_ID))
        assertEquals("DELETE", transport.method)
        assertEquals("https://example.test/v1/sharing/members/$MEMBER_ID", transport.url)
        assertEquals(WORKSPACE_ID, transport.headers["X-Workspace-Id"])
        assertEquals(MUTATION_ID, transport.headers["X-Mutation-Id"])
    }

    @Test fun `cloud delete sends expected workspace revision`() = runBlocking {
        val transport = LifecycleTransport(ApiHttpResponse(200, "application/json", "{\"deleted\":true}"))
        val api = SharingLifecycleApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, transport))

        api.deleteWorkspace(WORKSPACE_ID, 9, MUTATION_ID)

        assertEquals("DELETE", transport.method)
        assertEquals("{\"expectedWorkspaceRevision\":9}", transport.body)
    }

    @Test fun `member label update sends normalized contract with mutation`() = runBlocking {
        val transport = LifecycleTransport(ApiHttpResponse(200, "application/json", "{\"workspaceRevision\":8}"))
        val api = SharingLifecycleApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, transport))

        assertEquals(8L, api.updateMemberLabel(WORKSPACE_ID, MEMBER_ID, "家族", MUTATION_ID))

        assertEquals("PATCH", transport.method)
        assertEquals("{\"label\":\"家族\"}", transport.body)
        assertEquals(MUTATION_ID, transport.headers["X-Mutation-Id"])
    }

    @Test fun `duplicate lifecycle response fields are rejected`() = runBlocking {
        val transport = LifecycleTransport(ApiHttpResponse(200, "application/json", "{\"left\":true,\"left\":true}"))
        val api = SharingLifecycleApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, transport))

        val error = runCatching { api.leave(WORKSPACE_ID, MUTATION_ID) }.exceptionOrNull() as SharingApiException
        assertEquals(SharingApiFailureKind.INVALID_RESPONSE, error.kind)
    }
}

private class LifecycleTransport(private val response: ApiHttpResponse) : ApiTransport {
    var method: String? = null
    var url: String? = null
    var headers = emptyMap<String, String>()
    var body: String? = null
    override suspend fun get(url: String, bearerToken: String) = response
    override suspend fun request(method: String, url: String, bearerToken: String, headers: Map<String, String>, body: String?, maxBodyBytes: Int): ApiHttpResponse {
        this.method = method; this.url = url; this.headers = headers; this.body = body
        return response
    }
}

private const val WORKSPACE_ID = "00000000-0000-4000-8000-000000000010"
private const val MEMBER_ID = "00000000-0000-4000-8000-000000000011"
private const val MUTATION_ID = "00000000-0000-4000-8000-000000000012"
