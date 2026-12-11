package com.lastwave.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SentryPrivacyTest {
    @Test
    fun lastFmKeysAndSessionAreFiltered() {
        val url = "https://ws.audioscrobbler.com/2.0/?method=track.getInfo&api_key=abc123def456&sk=sessionKey99&api_sig=f00d&format=json"
        val clean = SentryPrivacy.scrub("Request failed: $url")!!
        assertFalse(clean.contains("abc123def456"))
        assertFalse(clean.contains("sessionKey99"))
        assertFalse(clean.contains("f00d"))
        assertEquals(
            "Request failed: https://ws.audioscrobbler.com/2.0/?method=track.getInfo&api_key=[Filtered]&sk=[Filtered]&api_sig=[Filtered]&format=json",
            clean,
        )
    }

    @Test
    fun bearerTokensAreFiltered() {
        assertEquals("Authorization: Bearer [Filtered]", SentryPrivacy.scrub("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload"))
    }

    @Test
    fun ordinaryTextIsUntouched() {
        val text = "Artwork miss for Blinding Lights by The Weeknd (HTTP 404)"
        assertEquals(text, SentryPrivacy.scrub(text))
    }
}
