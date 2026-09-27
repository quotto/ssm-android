package com.simplesubscriptionmanager.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SharingInvitationApiTest {
    private val token = "A".repeat(43)

    @Test
    fun previewAndAcceptUseValidatedTokenAndExpectedRequests() = runBlocking {
        val transport = InvitationTransport(
            ApiHttpResponse(200, "application/json; charset=utf-8", """{"label":"家族","expiresAt":1786838400000,"canAccept":true}"""),
            ApiHttpResponse(200, "application/json; charset=utf-8", snapshotJson()),
        )
        val api = SharingInvitationApiClient(
            SharingApiClient(tokenProvider = IdTokenProvider { "token" }, transport = transport),
        )

        val preview = api.preview(token)
        val snapshot = api.accept(token, "00000000-0000-4000-8000-000000000011")

        assertEquals("家族", preview.label)
        assertEquals(true, preview.canAccept)
        assertEquals("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", snapshot.id)
        assertEquals("/v1/sharing/invitations/$token", transport.paths[0])
        assertEquals("/v1/sharing/invitations/$token/accept", transport.paths[1])
        assertEquals("POST", transport.methods[1])
        assertEquals("00000000-0000-4000-8000-000000000011", transport.mutationIds[1])
    }

    @Test
    fun invalidTokenIsRejectedBeforeTransportAndMalformedPreviewIsRejected() = runBlocking {
        val transport = InvitationTransport(ApiHttpResponse(200, "application/json", "{}"))
        val api = SharingInvitationApiClient(SharingApiClient(tokenProvider = IdTokenProvider { "token" }, transport = transport))

        assertThrows(SharingApiException::class.java) { runBlocking { api.preview("short") } }
        assertNull(transport.paths.firstOrNull())
        assertThrows(SharingApiException::class.java) { runBlocking { api.preview(token) } }
        Unit
    }

    private fun snapshotJson() = """
        {"snapshot":{"workspaceId":"aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa","workspaceRevision":1,
        "members":[{"membershipId":"bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb","role":"OWNER","label":"所有者"},
        {"membershipId":"cccccccc-cccc-4ccc-8ccc-cccccccccccc","role":"MEMBER","label":"参加者"}],
        "categories":[],"subscriptions":[]},
        "selfMembership":{"membershipId":"cccccccc-cccc-4ccc-8ccc-cccccccccccc","role":"MEMBER"}}
    """.trimIndent()
}

private class InvitationTransport(private vararg val responses: ApiHttpResponse) : ApiTransport {
    val paths = mutableListOf<String>()
    val methods = mutableListOf<String>()
    val mutationIds = mutableListOf<String?>()
    private var index = 0
    override suspend fun get(url: String, bearerToken: String): ApiHttpResponse = error("unexpected GET")
    override suspend fun request(method: String, url: String, bearerToken: String, headers: Map<String, String>, body: String?, maxBodyBytes: Int): ApiHttpResponse {
        paths += java.net.URI(url).rawPath
        methods += method
        mutationIds += headers["X-Mutation-Id"]
        return responses[index++]
    }
}
