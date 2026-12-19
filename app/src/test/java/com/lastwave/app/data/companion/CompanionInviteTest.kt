package com.lastwave.app.data.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionInviteTest {
    private val secret = "A".repeat(43)

    @Test
    fun readsPrivateDesktopEndpoint() {
        val invite = CompanionInvite.parse("LW1|192.168.1.20:47457|$secret|$secret")
        assertEquals("192.168.1.20", invite.endpoint.host)
        assertEquals(47457, invite.endpoint.port)
        assertEquals(secret, invite.ticket)
    }

    @Test
    fun rejectsPublicOrAmbiguousEndpoints() {
        for (host in listOf("127.0.0.1", "8.8.8.8", "0.0.0.0", "172.32.0.10", "192.168.01.2", "example.com")) {
            assertTrue(runCatching {
                CompanionInvite.parse("LW1|$host:47457|$secret|$secret")
            }.isFailure)
        }
    }

    @Test
    fun rejectsTruncatedCredentials() {
        assertTrue(runCatching {
            CompanionInvite.parse("LW1|10.1.1.8:47457|$secret|short")
        }.isFailure)
    }
}
