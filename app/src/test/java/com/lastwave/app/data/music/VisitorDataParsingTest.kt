package com.lastwave.app.data.music

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.IOException
import org.junit.Test

class VisitorDataParsingTest {
    @Test fun swJsDataSkipsImpressionStringsAndExtractsCgToken() {
        val realToken = "CgtZX19hQWpLTEJ2cyjgn9TZBjIKCgJJThIEGgAgJw%3D%3D"
        val payload = """
            )]}'
            [["IhMI8c6UzKb7mAMVtiaDAx1p8icy","foo"],["$realToken","bar"]]
        """.trimIndent()
        assertEquals(realToken, parseSwJsVisitorData(payload))
    }

    @Test fun swJsDataPrefersExplicitVisitorDataField() {
        val payload = """
            {"visitorData":"CgtNX0l0ZTJsY3RPRSjRmtTZBjIKCg","other":"CgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"}
        """.trimIndent()
        assertEquals("CgtNX0l0ZTJsY3RPRSjRmtTZBjIKCg", parseSwJsVisitorData(payload))
    }

    @Test fun swJsDataReturnsNullWhenOnlyImpressionStringPresent() {
        val payload = """[["IhMI8c6UzKb7mAMVtiaDAx1p8icy","foo"]]"""
        assertNull(parseSwJsVisitorData(payload))
    }

    @Test fun sentVisitorDataFallsBackToRequestBody() {
        val body = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("visitorData", "CgtZX19hQWpLTEJ2cyjgn9TZBjIKCg")
                })
            })
        }
        assertEquals("CgtZX19hQWpLTEJ2cyjgn9TZBjIKCg", sentVisitorData(null, body))
        assertEquals("CgtexplicitTokenValue1234567890", sentVisitorData("CgtexplicitTokenValue1234567890", body))
        assertNull(sentVisitorData(null, buildJsonObject {}))
    }

    @Test fun botCheckErrorMatchesCurlyAndStraightApostrophes() {
        assertTrue(isBotCheckError(IOException("Sign in to confirm you\u2019re not a bot")))
        assertTrue(isBotCheckError(IOException("Sign in to confirm you're not a bot")))
        assertFalse(isBotCheckError(IOException("This video is private")))
    }

    @Test fun updateVisitorIfUnchangedPreservesNewerConfigAndClearsMatchingToken() {
        val ref = java.util.concurrent.atomic.AtomicReference<InnerTubeMusicApi.WebConfig?>(
            InnerTubeMusicApi.WebConfig("key-new", "ver-new", "old-visitor"),
        )
        // Same visitor: keeps newer key/version and swaps visitor.
        updateVisitorIfUnchanged(ref, "old-visitor", "fresh-visitor")
        assertEquals(InnerTubeMusicApi.WebConfig("key-new", "ver-new", "fresh-visitor"), ref.get())

        // Stale expected visitor: does not overwrite newer config.
        updateVisitorIfUnchanged(ref, "old-visitor", "stale-write")
        assertEquals(InnerTubeMusicApi.WebConfig("key-new", "ver-new", "fresh-visitor"), ref.get())

        // Clear only when visitor still matches.
        updateVisitorIfUnchanged(ref, "fresh-visitor", null)
        assertEquals(InnerTubeMusicApi.WebConfig("key-new", "ver-new", null), ref.get())
    }

    @Test fun tryClaimBotCheckRefreshEnforcesCooldownAtomically() {
        val lastMs = java.util.concurrent.atomic.AtomicLong(0L)
        assertTrue(tryClaimBotCheckRefresh(lastMs, 10_000L, 10_000L))
        assertFalse(tryClaimBotCheckRefresh(lastMs, 19_999L, 10_000L))
        assertTrue(tryClaimBotCheckRefresh(lastMs, 20_000L, 10_000L))
    }
}
