package com.simplesubscriptionmanager.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SharingStartResponseTest {
    @Test
    fun startResponseRequiresServerIssuedIdsAndExpiry() {
        val response = SharingJsonParser.parseStartResponse(
            """{"workspaceId":"11111111-1111-4111-8111-111111111111","uploadId":"22222222-2222-4222-8222-222222222222","expiresAt":1786838400000}""",
        )
        assertEquals(1_786_838_400_000L, response.expiresAt)
        assertThrows(SharingApiException::class.java) {
            SharingJsonParser.parseStartResponse("""{"workspaceId":"invalid","uploadId":"22222222-2222-4222-8222-222222222222","expiresAt":1786838400000}""")
        }
    }

    @Test
    fun chunkAcceptanceMustBeExplicit() {
        SharingJsonParser.requireAccepted("""{"accepted":true}""")
        assertThrows(SharingApiException::class.java) { SharingJsonParser.requireAccepted("""{"accepted":false}""") }
        assertThrows(SharingApiException::class.java) { SharingJsonParser.requireAccepted("{}") }
    }
}
