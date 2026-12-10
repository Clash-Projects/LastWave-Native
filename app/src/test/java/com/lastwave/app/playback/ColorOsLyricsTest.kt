package com.lastwave.app.playback

import com.lastwave.app.data.lyrics.LyricLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class ColorOsLyricsTest {
    private val a = PlayableTrack(title = "A \"song\"", artist = "歌手", videoId = "a")
    private val b = a.copy(videoId = "b", title = "B")

    @Test fun detectsOplusOnly() {
        listOf("OPPO", "OnePlus", "realme", "REALME").forEach {
            assertTrue(ColorOsLyrics.isSupportedDevice(it))
        }
        listOf("vivo", "iQOO", "Samsung", "").forEach {
            assertFalse(ColorOsLyrics.isSupportedDevice(it))
        }
    }

    @Test fun switchingClearsLyricsAndRejectsLateResultsEvenAfterReturning() {
        val state = ColorOsLyrics()
        val first = state.select(a)!!
        assertTrue(state.accept(first, "[00:01.00]Old"))
        state.select(b)
        assertFalse(state.accept(first, "[00:01.00]Late"))
        assertTrue(state.payload(b, "com.lastwave.app")!!.contains("\"noLyric\":true"))
        val again = state.select(a)!!
        assertTrue(again.generation > first.generation)
        assertFalse(state.accept(first, "[00:01.00]Late"))
        state.select(null)
        assertNull(state.payload(null, "com.lastwave.app"))
    }

    @Test fun rebuildAndPauseKeepPayloadWhileNoLyricsClearsIt() {
        val state = ColorOsLyrics()
        val token = state.select(a)!!
        state.accept(token, "[00:01.00]歌词")
        val payload = state.payload(a, "com.lastwave.app")!!
        assertEquals(token, state.select(a.copy(artworkUrl = "new")))
        assertEquals(payload, state.payload(a, "com.lastwave.app"))
        val json = Json.parseToJsonElement(payload).jsonObject
        assertEquals(a.title, json.getValue("songName").jsonPrimitive.content)
        assertEquals("false", json.getValue("noLyric").jsonPrimitive.content)
        assertEquals("com.lastwave.app", json.getValue("provider").jsonPrimitive.content)
        state.accept(token, null)
        assertTrue(state.payload(a, "com.lastwave.app")!!.contains("\"noLyric\":true"))
    }

    @Test fun timelineSortsAndFiltersEmptyOrUntimedLyrics() {
        assertEquals("[00:01.00]First\n[00:02.00]Second", ColorOsLyrics.lrcOf(listOf(
            LyricLine(timeMs = 2000, text = "Second"),
            LyricLine(timeMs = -1, text = "Untimed"),
            LyricLine(timeMs = 1000, text = "First"),
            LyricLine(timeMs = 3000, text = " "),
        )))
        assertNull(ColorOsLyrics.lrcOf(listOf(LyricLine(timeMs = 0, text = "Plain"))))
    }

    @Test fun excessiveLyricsAreOmitted() {
        val state = ColorOsLyrics()
        state.accept(state.select(a)!!, "x".repeat(120001))
        assertTrue(state.payload(a, "com.lastwave.app")!!.contains("\"noLyric\":true"))
    }
}
