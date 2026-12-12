package com.lastwave.app.data.companion

import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CompanionHandoffTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun sampleTrack(title: String, videoId: String, durationMs: Long = 180_000L) = PlayableTrack(
        title = title,
        artist = "Artist $title",
        album = "Album",
        artworkUrl = "https://example.com/art.jpg",
        videoId = videoId,
        durationMs = durationMs,
    )

    @Test
    fun payloadSerializationRoundTrip() {
        val track = HandoffTrack(
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            artworkUrl = "https://example.com/m83.jpg",
            videoId = "dX3k_QDnzHE",
            playbackUrl = "",
            durationMs = 243_000L,
        )
        val payload = HandoffPayload(
            protocolVersion = HANDOFF_PROTOCOL_VERSION,
            deviceName = "Pixel 9",
            platform = HANDOFF_PLATFORM_ANDROID,
            currentTrack = track,
            queue = listOf(track),
            currentIndex = 0,
            positionMs = 42_500L,
            isPlaying = true,
            shuffle = true,
            repeatMode = "all",
        )

        val encoded = json.encodeToString(payload)
        assertTrue(encoded.contains("\"protocolVersion\":1"))
        assertTrue(encoded.contains("\"platform\":\"android\""))
        assertTrue(encoded.contains("\"repeatMode\":\"all\""))

        val decoded = json.decodeFromString<HandoffPayload>(encoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun buildHandoffPayloadMapsQueueAndClampsPosition() {
        val t1 = sampleTrack("One", "vid1", 120_000L)
        val t2 = sampleTrack("Two", "vid2", 200_000L)
        val state = MusicPlayerState(
            current = t2,
            queue = listOf(t1, t2),
            currentIndex = 1,
            positionMs = 999_999L,
            durationMs = 200_000L,
            isPlaying = true,
            shuffleEnabled = true,
            repeatMode = Player.REPEAT_MODE_ONE,
        )

        val payload = buildHandoffPayload(state, deviceName = "Test Phone")
        assertNotNull(payload)
        payload!!
        assertEquals(HANDOFF_PROTOCOL_VERSION, payload.protocolVersion)
        assertEquals("Test Phone", payload.deviceName)
        assertEquals("android", payload.platform)
        assertEquals(2, payload.queue.size)
        assertEquals(1, payload.currentIndex)
        assertEquals("vid2", payload.currentTrack?.videoId)
        assertEquals(200_000L, payload.positionMs)
        assertTrue(payload.isPlaying)
        assertTrue(payload.shuffle)
        assertEquals("one", payload.repeatMode)
    }

    @Test
    fun resolveIncomingHandoffClampsPositionAndMapsRepeatModes() {
        val t1 = HandoffTrack(title = "Track A", artist = "Artist A", videoId = "a1", durationMs = 150_000L)
        val payload = HandoffPayload(
            protocolVersion = 1,
            deviceName = "Studio Mac",
            platform = "macos",
            currentTrack = t1,
            queue = listOf(t1),
            currentIndex = 0,
            positionMs = 250_000L,
            isPlaying = false,
            shuffle = true,
            repeatMode = "All",
        )

        val resolved = resolveIncomingHandoff(payload)
        assertNotNull(resolved)
        resolved!!
        assertEquals(1, resolved.queue.size)
        assertEquals(0, resolved.currentIndex)
        assertEquals(150_000L, resolved.positionMs)
        assertFalse(resolved.isPlaying)
        assertTrue(resolved.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, resolved.repeatMode)
        assertEquals("Handoff from Studio Mac", resolved.sourceLabel)
    }

    @Test
    fun resolveIncomingHandoffRejectsUnsupportedVersionAndOutOfBoundsIndex() {
        val t1 = HandoffTrack(title = "Track A", videoId = "a1", durationMs = 100_000L)
        assertNull(resolveIncomingHandoff(HandoffPayload(protocolVersion = 99, queue = listOf(t1), currentIndex = 0)))
        assertNull(resolveIncomingHandoff(HandoffPayload(protocolVersion = 1, queue = listOf(t1), currentIndex = 5)))
        assertNull(resolveIncomingHandoff(HandoffPayload(protocolVersion = 1, queue = emptyList(), currentTrack = null)))
    }

    @Test
    fun pushToDesktopPausesLocalPlaybackOnlyOnSuccess() = runBlocking {
        val t1 = sampleTrack("One", "vid1", 180_000L)
        var paused = false
        val playback = object : HandoffPlaybackAdapter {
            override fun currentState() = MusicPlayerState(
                current = t1,
                queue = listOf(t1),
                currentIndex = 0,
                positionMs = 30_000L,
                isPlaying = true,
            )
            override fun pauseLocal() {
                paused = true
            }
            override fun applyHandoff(handoff: ResolvedHandoff) = Unit
        }
        val controller = CompanionHandoffController(playback, deviceNameProvider = { "Test Phone" })

        val okTransport = object : HandoffTransport {
            override suspend fun pushHandoff(payload: HandoffPayload) = HandoffImportResponse(ok = true, appliedPositionMs = payload.positionMs)
            override suspend fun pullHandoff(pauseSource: Boolean) = throw UnsupportedOperationException()
        }

        val result = controller.pushToDesktop(okTransport)
        assertTrue(result.isSuccess)
        assertTrue(paused)
    }

    @Test
    fun pushToDesktopDoesNotPauseLocalPlaybackWhenUnreachable() = runBlocking {
        val t1 = sampleTrack("One", "vid1", 180_000L)
        var paused = false
        val playback = object : HandoffPlaybackAdapter {
            override fun currentState() = MusicPlayerState(
                current = t1,
                queue = listOf(t1),
                currentIndex = 0,
                positionMs = 30_000L,
                isPlaying = true,
            )
            override fun pauseLocal() {
                paused = true
            }
            override fun applyHandoff(handoff: ResolvedHandoff) = Unit
        }
        val controller = CompanionHandoffController(playback, deviceNameProvider = { "Test Phone" })

        val failingTransport = object : HandoffTransport {
            override suspend fun pushHandoff(payload: HandoffPayload): HandoffImportResponse {
                throw IOException("Desktop unreachable")
            }
            override suspend fun pullHandoff(pauseSource: Boolean) = throw UnsupportedOperationException()
        }

        val result = controller.pushToDesktop(failingTransport)
        assertTrue(result.isFailure)
        assertFalse(paused)
    }

    @Test
    fun pullFromDesktopAppliesQueuePositionShuffleAndRepeat() = runBlocking {
        var applied: ResolvedHandoff? = null
        val playback = object : HandoffPlaybackAdapter {
            override fun currentState() = MusicPlayerState()
            override fun pauseLocal() = Unit
            override fun applyHandoff(handoff: ResolvedHandoff) {
                applied = handoff
            }
        }
        val controller = CompanionHandoffController(playback)
        var requestedPauseSource = false
        val transport = object : HandoffTransport {
            override suspend fun pushHandoff(payload: HandoffPayload) = throw UnsupportedOperationException()
            override suspend fun pullHandoff(pauseSource: Boolean): HandoffPayload {
                requestedPauseSource = pauseSource
                val track = HandoffTrack(title = "Desk Song", artist = "Desk Artist", videoId = "desk1", durationMs = 210_000L)
                return HandoffPayload(
                    protocolVersion = 1,
                    deviceName = "Workstation",
                    platform = "linux",
                    currentTrack = track,
                    queue = listOf(track),
                    currentIndex = 0,
                    positionMs = 64_000L,
                    isPlaying = true,
                    shuffle = true,
                    repeatMode = "one",
                )
            }
        }

        val result = controller.pullFromDesktop(transport, pauseSource = true)
        assertTrue(result.isSuccess)
        assertTrue(requestedPauseSource)
        assertNotNull(applied)
        assertEquals(64_000L, applied!!.positionMs)
        assertTrue(applied!!.isPlaying)
        assertTrue(applied!!.shuffle)
        assertEquals(Player.REPEAT_MODE_ONE, applied!!.repeatMode)
        assertEquals("desk1", applied!!.queue.first().videoId)
    }

    @Test
    fun parseDiscoveredDesktopValidatesPrivateIpv4AndTxtRecords() {
        val attrs = mapOf(
            "deviceName" to "Arun MacBook".encodeToByteArray(),
            "platform" to "macos".encodeToByteArray(),
            "port" to "47457".encodeToByteArray(),
            "protocolVersion" to "1".encodeToByteArray(),
        )
        val parsed = parseDiscoveredDesktop("Arun MacBook", "/192.168.1.42", 47457, attrs)
        assertNotNull(parsed)
        parsed!!
        assertEquals("Arun MacBook", parsed.deviceName)
        assertEquals("macos", parsed.platform)
        assertEquals("192.168.1.42", parsed.host)
        assertEquals(47457, parsed.port)
        assertEquals(1, parsed.protocolVersion)

        // Public IPv4 must be rejected
        assertNull(parseDiscoveredDesktop("Public", "8.8.8.8", 47457, attrs))
        // Loopback must be rejected
        assertNull(parseDiscoveredDesktop("Local", "127.0.0.1", 47457, attrs))

        // TXT port must not override the service's announced port
        val spoofedPortAttrs = attrs + ("port" to "9999".encodeToByteArray())
        val parsedWithAnnouncedPort = parseDiscoveredDesktop("Arun MacBook", "/192.168.1.42", 47457, spoofedPortAttrs)
        assertNotNull(parsedWithAnnouncedPort)
        assertEquals(47457, parsedWithAnnouncedPort!!.port)
    }

    @Test
    fun buildHandoffPayloadPreservesDuplicateTrackIndex() {
        val trackA = sampleTrack("Track A", "vidA", 180_000L)
        val trackB = sampleTrack("Track B", "vidB", 180_000L)
        val trackC = sampleTrack("Track C", "vidC", 180_000L)
        val localOnly = PlayableTrack(
            title = "Local File",
            artist = "Unknown",
            playbackUrl = "/storage/emulated/0/Music/local.mp3",
            durationMs = 120_000L,
        )
        // Queue: [A, localOnly, B, A, C], playing the second A at raw index 3.
        // After filtering out localOnly, valid queue is [A, B, A, C] and current index must be 2.
        val state = MusicPlayerState(
            current = trackA,
            queue = listOf(trackA, localOnly, trackB, trackA, trackC),
            currentIndex = 3,
            positionMs = 15_000L,
            durationMs = 180_000L,
            isPlaying = true,
        )

        val payload = buildHandoffPayload(state, deviceName = "Test Phone")
        assertNotNull(payload)
        payload!!
        assertEquals(4, payload.queue.size)
        assertEquals(2, payload.currentIndex)
        assertEquals("vidA", payload.currentTrack?.videoId)
        assertEquals("vidC", payload.queue[payload.currentIndex + 1].videoId)
    }

    @Test
    fun buildHandoffPayloadCentersWindowForLargeQueues() {
        val total = MAX_HANDOFF_QUEUE_LEN + 1000
        val tracks = (0 until total).map { i -> sampleTrack("Song $i", "vid_$i", 200_000L) }
        val activeIndex = MAX_HANDOFF_QUEUE_LEN + 500
        val state = MusicPlayerState(
            current = tracks[activeIndex],
            queue = tracks,
            currentIndex = activeIndex,
            positionMs = 45_000L,
            durationMs = 200_000L,
            isPlaying = true,
        )

        val payload = buildHandoffPayload(state, deviceName = "Test Phone")
        assertNotNull(payload)
        payload!!
        assertEquals(MAX_HANDOFF_QUEUE_LEN, payload.queue.size)
        assertEquals("vid_$activeIndex", payload.currentTrack?.videoId)
        assertEquals("vid_$activeIndex", payload.queue[payload.currentIndex].videoId)
    }

    @Test
    fun deviceLocalPlaybackUrlsAreRejectedOrSanitized() {
        val localPathTrack = PlayableTrack(
            title = "Phone Song",
            artist = "Local",
            playbackUrl = "/storage/emulated/0/Download/song.mp3",
            durationMs = 180_000L,
        )
        val fileUriTrack = PlayableTrack(
            title = "File Song",
            artist = "Local",
            playbackUrl = "file:///sdcard/Music/song.flac",
            durationMs = 180_000L,
        )
        val contentUriTrack = PlayableTrack(
            title = "Content Song",
            artist = "Local",
            playbackUrl = "content://media/external/audio/media/42",
            durationMs = 180_000L,
        )
        val downloadedWithVideoId = PlayableTrack(
            title = "Cached Remote",
            artist = "Artist",
            videoId = "abc123",
            playbackUrl = "/storage/emulated/0/Android/data/com.lastwave.app/files/abc123.m4a",
            durationMs = 180_000L,
        )
        val remoteStreamTrack = PlayableTrack(
            title = "Remote Stream",
            artist = "Artist",
            playbackUrl = "https://cdn.example.com/stream.mp3",
            durationMs = 180_000L,
        )

        assertFalse(localPathTrack.toHandoffTrack().isValidForHandoff())
        assertFalse(fileUriTrack.toHandoffTrack().isValidForHandoff())
        assertFalse(contentUriTrack.toHandoffTrack().isValidForHandoff())

        val sanitized = downloadedWithVideoId.toHandoffTrack()
        assertTrue(sanitized.isValidForHandoff())
        assertEquals("abc123", sanitized.videoId)
        assertEquals("", sanitized.playbackUrl)

        val remote = remoteStreamTrack.toHandoffTrack()
        assertTrue(remote.isValidForHandoff())
        assertEquals("https://cdn.example.com/stream.mp3", remote.playbackUrl)

        // Direct HandoffTrack with local path and no videoId must also be rejected
        assertFalse(HandoffTrack(title = "Direct Local", playbackUrl = "content://media/1").isValidForHandoff())
    }

    @Test
    fun staleHandoffRepliesDoNotMutateLocalPlayback() = runBlocking {
        val t1 = sampleTrack("One", "vid1", 180_000L)
        var paused = false
        var applied: ResolvedHandoff? = null
        val playback = object : HandoffPlaybackAdapter {
            override fun currentState() = MusicPlayerState(
                current = t1,
                queue = listOf(t1),
                currentIndex = 0,
                positionMs = 30_000L,
                isPlaying = true,
            )
            override fun pauseLocal() {
                paused = true
            }
            override fun applyHandoff(handoff: ResolvedHandoff) {
                applied = handoff
            }
        }
        val controller = CompanionHandoffController(playback, deviceNameProvider = { "Test Phone" })
        val transport = object : HandoffTransport {
            override suspend fun pushHandoff(payload: HandoffPayload) = HandoffImportResponse(ok = true, appliedPositionMs = payload.positionMs)
            override suspend fun pullHandoff(pauseSource: Boolean): HandoffPayload {
                val track = HandoffTrack(title = "Desk Song", artist = "Desk Artist", videoId = "desk1", durationMs = 210_000L)
                return HandoffPayload(
                    protocolVersion = 1,
                    deviceName = "Workstation",
                    platform = "linux",
                    currentTrack = track,
                    queue = listOf(track),
                    currentIndex = 0,
                    positionMs = 64_000L,
                    isPlaying = true,
                )
            }
        }

        val pushResult = controller.pushToDesktop(transport, shouldApply = { false })
        assertTrue(pushResult.isSuccess)
        assertFalse(paused)

        val pullResult = controller.pullFromDesktop(transport, pauseSource = true, shouldApply = { false })
        assertTrue(pullResult.isSuccess)
        assertNull(applied)
    }
}
