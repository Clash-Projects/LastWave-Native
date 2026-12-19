package com.lastwave.app.playback

import com.lastwave.app.data.lyrics.LyricLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class ColorOsLyricsTest {
    private val a = PlayableTrack(title = "A \"song\"", artist = "歌手", videoId = "a")
    private val b = a.copy(videoId = "b", title = "B")

    @Test fun urlsAreOpaqueStableAndDistinctInPublishedMetadata() {
        listOf("file:///storage/emulated/0/Music/private/song.flac",
            "content://media/external/audio/media/42",
            "https://example.com/song?token=secret").forEach { url ->
            val track = a.copy(videoId = null, playbackUrl = url)
            val state = ColorOsLyrics()
            val token = state.select(track)!!
            assertTrue(token.key.startsWith("url:"))
            assertEquals(token, state.select(track.copy(artworkUrl = "new")))
            val payload = Json.parseToJsonElement(state.payload(track, "com.lastwave.app")!!).jsonObject
            assertEquals(token.key, payload.getValue("songId").jsonPrimitive.content)
            assertEquals(token.key, payload.getValue("trackKey").jsonPrimitive.content)
            assertFalse(payload.toString().contains(url))
            assertNotEquals(token.key, ColorOsLyrics().select(track.copy(playbackUrl = url + "2"))!!.key)
        }
    }

    @Test fun alreadyLoadedScreenLyricsAreReusedWhenReturningToSong() = runTest {
        val saved = OriginOsMusicCard.PlayerLyrics(OriginOsMusicCard.trackKeyOf(a),
            listOf(LyricLine(timeMs = 1000, text = "Chosen lyrics")))
        val lyrics = MutableStateFlow<OriginOsMusicCard.PlayerLyrics?>(saved)
        assertEquals("[00:01.00]Chosen lyrics", colorOsPlayerLyrics(a, lyrics).first())
        lyrics.value = saved.copy()
        assertEquals("[00:01.00]Chosen lyrics", colorOsPlayerLyrics(a, lyrics).first())
    }

    @Test fun unrelatedCachedLyricsAreIgnoredUntilCurrentSongArrives() = runTest {
        val lyrics = MutableStateFlow<OriginOsMusicCard.PlayerLyrics?>(
            OriginOsMusicCard.PlayerLyrics(OriginOsMusicCard.trackKeyOf(b),
                listOf(LyricLine(timeMs = 1000, text = "Wrong song"))))
        val next = async { colorOsPlayerLyrics(a, lyrics).first() }
        yield()
        assertFalse(next.isCompleted)
        lyrics.value = OriginOsMusicCard.PlayerLyrics(OriginOsMusicCard.trackKeyOf(a),
            listOf(LyricLine(timeMs = 2000, text = "Right song")))
        assertEquals("[00:02.00]Right song", next.await())
    }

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
