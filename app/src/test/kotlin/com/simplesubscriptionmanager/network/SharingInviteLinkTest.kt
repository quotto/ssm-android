package com.simplesubscriptionmanager.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharingInviteLinkTest {
    private val host = "share.example.invalid"
    private val token = "a".repeat(43)

    @Test
    fun acceptsOnlyExactHttpsInvitePathOnConfiguredHost() {
        assertEquals(token, SharingInviteLink.tokenFrom("https://$host/invite/$token", host))
        listOf(
            "http://$host/invite/$token",
            "https://other.example.invalid/invite/$token",
            "https://$host.evil.invalid/invite/$token",
            "https://$host:443/invite/$token",
            "https://$host/invite/$token?source=other",
            "https://$host/invite/$token#fragment",
            "https://$host/invite/$token/extra",
            "https://$host/invite/%61${"a".repeat(42)}",
            "https://user@$host/invite/$token",
        ).forEach { assertNull(SharingInviteLink.tokenFrom(it, host)) }
    }

    @Test
    fun rejectsEmptyShortAndMalformedTokens() {
        listOf("", "short", "a".repeat(129), "a".repeat(42) + ".").forEach {
            assertNull(SharingInviteLink.tokenFrom("https://$host/invite/$it", host))
        }
        assertNull(SharingInviteLink.tokenFrom(null, host))
    }
}
