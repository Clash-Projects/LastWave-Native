package com.lastwave.wear.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLyricsClientTest {

    @Test
    fun parseLrc_parsesTimestampsAndSorts() {
        val raw = """
            [00:20.50] The night city grows
            [00:05.12] Waiting in a car
            [00:12.0] Waiting for a ride in the dark
            [00:25.000]
        """.trimIndent()

        val lines = WatchLyricsClient.parseLrc(raw)
        assertEquals(3, lines.size)
        assertEquals(5_120L, lines[0].timeMs)
        assertEquals("Waiting in a car", lines[0].text)
        assertEquals(12_000L, lines[1].timeMs)
        assertEquals("Waiting for a ride in the dark", lines[1].text)
        assertEquals(20_500L, lines[2].timeMs)
        assertEquals("The night city grows", lines[2].text)
    }

    @Test
    fun parseLrc_emptyOrBlankReturnsEmptyList() {
        assertTrue(WatchLyricsClient.parseLrc(null).isEmpty())
        assertTrue(WatchLyricsClient.parseLrc("   \n  ").isEmpty())
    }
}
