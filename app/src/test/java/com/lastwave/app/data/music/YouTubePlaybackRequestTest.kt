package com.lastwave.app.data.music

import io.mockk.mockk
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class YouTubePlaybackRequestTest {
    private val context = buildJsonObject {
        put("client", buildJsonObject { put("clientName", "WEB_REMIX") })
    }

    @Test fun dataSaverRequiresAKnownCappedAudioRendition() {
        val audio = YouTubeAudioStream(
            videoId = "video-id", url = "https://example.com/audio", itag = 249,
            mimeType = "audio/webm", codec = "opus", bitrate = 96_000, sampleRateHz = null,
            durationMs = null, contentLength = null, isAdaptive = true, clientProfile = "test", authScope = "",
        )
        assertTrue(audio.meetsBitrateLimit(96_000))
        assertFalse(audio.copy(bitrate = 96_001).meetsBitrateLimit(96_000))
        assertFalse(audio.copy(bitrate = 0).meetsBitrateLimit(96_000))
        assertFalse(audio.copy(url = "https://example.com/live.m3u8?token=test").meetsBitrateLimit(96_000))
        assertTrue(audio.copy(bitrate = 256_000).meetsBitrateLimit(null))
    }

    @Test fun playerTokenIsSentAtRootAlongsideContext() {
        val body = playbackPlayerBody("video-id", context, 20345, "player-token")
        assertEquals("player-token", body["serviceIntegrityDimensions"]!!.jsonObject["poToken"]!!.jsonPrimitive.content)
        assertFalse(body["context"]!!.jsonObject.containsKey("serviceIntegrityDimensions"))
        assertEquals(context, body["context"])
        assertEquals(20345, body["playbackContext"]!!.jsonObject["contentPlaybackContext"]!!.jsonObject["signatureTimestamp"]!!.jsonPrimitive.int)
        assertTrue(body["videoCheckOk"]!!.jsonPrimitive.boolean)
    }

    @Test fun musicEndpointClientOmitsVideoCheckAndHtml5Pref() {
        val body = playbackPlayerBody("video-id", context, null, null, useMusicPlayerEndpoint = true)
        assertFalse(body.containsKey("videoCheckOk"))
        assertFalse(body.containsKey("playbackContext"))
    }

    @Test fun missingTokenAndTimestampAreOmitted() {
        val body = playbackPlayerBody("video-id", context, null, null)
        assertFalse(body.containsKey("serviceIntegrityDimensions"))
        assertFalse(body.containsKey("playbackContext"))
        assertFalse(playbackPlayerBody("video-id", context, null, "  ").containsKey("serviceIntegrityDimensions"))
    }

    // Cipher clients (WEB_REMIX, TVHTML5, ...) share one rank, so they keep the caller's order.
    @Test fun visionOsLeadsEvenWhenSignedInAndProgressiveTrailsLast() {
        val ordered = listOf("IOS_PRODUCER", "WEB_REMIX", "TVHTML5", "ANDROID_VR", "VISIONOS", "VISIONOS_1_02", "WEB_CREATOR", "WEB_EMBEDDED_PLAYER")
            .sortedBy { playbackClientPriority(it, connected = true, lastSuccessful = "ANDROID_VR") }
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "VISIONOS_1_02", "WEB_REMIX", "TVHTML5", "WEB_CREATOR", "WEB_EMBEDDED_PLAYER", "IOS_PRODUCER"), ordered)
    }

    @Test fun signedInWebRemixWinnerDoesNotSkipVisionOsOrAndroidVr() {
        val ordered = listOf("WEB_REMIX", "ANDROID_VR", "VISIONOS", "TVHTML5")
            .sortedBy { playbackClientPriority(it, connected = true, lastSuccessful = "WEB_REMIX") }
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX", "TVHTML5"), ordered)
    }

    @Test fun nonWebClientsOmitMusicOriginAndRefererHeadersAndMatchMetrolistIds() {
        val visionOs = PLAYER_CLIENTS.first { it.id == "VISIONOS" }
        val androidVr = PLAYER_CLIENTS.first { it.name == "ANDROID_VR" }
        val webRemix = PLAYER_CLIENTS.first { it.name == "WEB_REMIX" }
        val webCreator = PLAYER_CLIENTS.first { it.name == "WEB_CREATOR" }
        assertEquals("https://music.youtube.com/youtubei/v1", visionOs.playerApiBase)
        assertEquals("https://studio.youtube.com/youtubei/v1", webCreator.playerApiBase)
        assertEquals("2", CLIENT_IDS["MWEB"])
        assertEquals("62", CLIENT_IDS["WEB_CREATOR"])
        assertEquals("92", CLIENT_IDS["IOS_PRODUCER"])
        assertFalse(visionOs.streamRequestHeaders.containsKey("Origin"))
        assertFalse(visionOs.streamRequestHeaders.containsKey("Referer"))
        assertFalse(androidVr.streamRequestHeaders.containsKey("Origin"))
        assertFalse(androidVr.streamRequestHeaders.containsKey("Referer"))
        assertEquals("https://music.youtube.com", webRemix.streamRequestHeaders["Origin"])
        assertEquals("https://music.youtube.com/", webRemix.streamRequestHeaders["Referer"])
        assertEquals("https://studio.youtube.com", webCreator.streamRequestHeaders["Origin"])
    }

    @Test fun primaryArtistAndCoreTitleHelpersMatchDesktopFallbacks() {
        assertEquals("Alan Walker", primaryArtistForMatch("Alan Walker, Ava Max"))
        assertEquals("DJ Gollum", primaryArtistForMatch("DJ Gollum & Scarlet feat. Someone"))
        assertEquals("The Weeknd, The", primaryArtistForMatch("The Weeknd, The"))
        assertEquals("Blinding Lights", coreSongTitle("The Weeknd - Blinding Lights (Official Video) [4K]", "The Weeknd"))
        assertTrue(
            candidateSharesArtist(
                YouTubeMusicTrack("vid1", "Alone (feat. Ava Max)", "Alan Walker"),
                "Alan Walker, Ava Max",
            ),
        )
        assertFalse(
            candidateSharesArtist(
                YouTubeMusicTrack("vid2", "Mr. Brightside (Live)", "The Guinness Brothers"),
                "The Killers",
            ),
        )
    }

    @Test fun visionOsIsFirstInFastOrderAndOggVorbisAreRejected() {
        // visionOS direct only; everything else is InnerTubeX's job.
        assertEquals(listOf("VISIONOS", "VISIONOS_1_02"), DIRECT_FAST_CLIENT_ORDER)
        val api = InnerTubeMusicApi(
            http = mockk(relaxed = true),
            innerTubeXExtractor = mockk(relaxed = true),
            ytAuth = mockk(relaxed = true),
            settingsPreferences = mockk(relaxed = true),
            appContext = mockk(relaxed = true),
        )
        val opus = YouTubeAudioStream("vid", "https://example.test/a", 251, "audio/webm", "opus", 145_000, null, null, null, true, "VISIONOS", "anonymous")
        val aac = opus.copy(itag = 140, mimeType = "audio/mp4", codec = "mp4a.40.2", bitrate = 128_000)
        val ogg = opus.copy(itag = 171, mimeType = "audio/ogg", codec = "vorbis", bitrate = 128_000)
        val webmVorbis = opus.copy(itag = 171, mimeType = "audio/webm", codec = "vorbis", bitrate = 128_000)
        assertTrue(api.isCompatibleAudioCandidate(opus))
        assertTrue(api.isCompatibleAudioCandidate(aac))
        assertFalse(api.isCompatibleAudioCandidate(ogg))
        assertFalse(api.isCompatibleAudioCandidate(webmVorbis))
    }
}
