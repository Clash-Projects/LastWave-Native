package com.lastwave.app.data.music

import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

class StreamClientFallbackTest {
    private val extractor = mockk<InnerTubeXStreamExtractor>(relaxed = true)
    private val clients = Collections.synchronizedList(mutableListOf<String>())
    private val apis = mutableListOf<InnerTubeMusicApi>()
    private var playerResponse: (String) -> String = { unavailable }
    private var probeStatus = 206

    @After
    fun tearDown() {
        apis.forEach { api ->
            api.apiScope.cancel()
            api.innerTubeClient.dispatcher.executorService.shutdownNow()
            api.innerTubeClient.connectionPool.evictAll()
        }
    }

    @Test
    fun unavailableFirstClientStillTriesNextDirectClient() = runBlocking {
        playerResponse = { version -> if (version == "0.1") unavailable else playable }
        val api = api()

        val stream = api.resolveAudioStream(videoId)

        assertEquals(videoId, stream.videoId)
        assertEquals(audioUrl, stream.url)
        assertEquals(listOf("0.1", "1.02"), clients)
        assertEquals(stream, api.peekCachedStream(videoId))
        coVerify(exactly = 0) { extractor.resolve(any(), any(), any(), any(), any()) }
    }

    @Test
    fun unavailableDirectClientsStillTrySignedInExtractor() = runBlocking {
        val api = api(signedIn = true)
        val fallback = fallbackStream().copy(authScope = api.playbackAuthScope())
        coEvery { extractor.resolve(videoId, null, fallback.authScope, 160_000, false) } returns fallback

        val stream = api.resolveAudioStream(videoId, maxBitrateBps = 160_000)

        assertEquals(fallback, stream)
        assertEquals(listOf("0.1", "1.02"), clients)
        assertEquals(stream, api.peekCachedStream(videoId, maxBitrateBps = 160_000))
        coVerify(exactly = 1) { extractor.resolve(videoId, null, fallback.authScope, 160_000, false) }
    }

    @Test
    fun unavailableTrackKeepsItsReasonAfterAllFallbacksFail() = runBlocking {
        val api = api()
        coEvery { extractor.resolve(videoId, null, any(), null, false) } returns null

        try {
            api.resolveAudioStream(videoId)
            fail("An unavailable track must fail after trying every client")
        } catch (error: ConfirmedUnplayableMediaException) {
            assertEquals(unavailableReason, error.message)
        }

        assertEquals(listOf("0.1", "1.02"), clients)
        assertTrue(api.streamCache.isEmpty())
        coVerify(exactly = 1) { extractor.resolve(videoId, null, any(), null, false) }
    }

    @Test
    fun unavailableTrackKeepsFirstReasonWhenClientsDiffer() = runBlocking {
        val secondReason = "Playback on other websites has been disabled"
        playerResponse = { version ->
            if (version == "0.1") unavailable
            else """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"$secondReason"}}"""
        }
        val api = api()
        coEvery { extractor.resolve(videoId, null, any(), null, false) } returns null

        try {
            api.resolveAudioStream(videoId)
            fail("An unavailable track must fail after trying every client")
        } catch (error: ConfirmedUnplayableMediaException) {
            assertEquals(unavailableReason, error.message)
        }

        assertEquals(listOf("0.1", "1.02"), clients)
    }

    @Test
    fun rejectedExtractorStreamIsNotCachedAfterDirectClientsFail() = runBlocking {
        val api = api()
        probeStatus = 403
        coEvery { extractor.resolve(videoId, null, any(), null, false) } returns fallbackStream()

        try {
            api.resolveAudioStream(videoId)
            fail("A forbidden stream must not resolve")
        } catch (error: ConfirmedUnplayableMediaException) {
            assertEquals(unavailableReason, error.message)
        }

        assertTrue(api.streamCache.isEmpty())
        coVerify(exactly = 1) { extractor.reportPlaybackFailure(videoId, any(), "ANDROID_VR") }
    }

    @Test
    fun extractorCancellationStillStopsResolution() = runBlocking {
        val api = api()
        val cancellation = CancellationException("Playback stopped")
        coEvery { extractor.resolve(videoId, null, any(), null, false) } throws cancellation

        try {
            api.resolveAudioStreamInternal(videoId, ANONYMOUS_AUTH_SCOPE, 0L, null)
            fail("Cancellation must stop resolution")
        } catch (error: CancellationException) {
            assertEquals(cancellation.message, error.message)
        }

        assertTrue(api.streamCache.isEmpty())
    }

    @Test
    fun ordinaryClientFailureStillTriesNextDirectClient() = runBlocking {
        playerResponse = { version ->
            if (version == "0.1") """{"playabilityStatus":{"status":"ERROR","reason":"Try again"}}"""
            else playable
        }

        val stream = api().resolveAudioStream(videoId)

        assertEquals(audioUrl, stream.url)
        assertEquals(listOf("0.1", "1.02"), clients)
    }

    private fun api(signedIn: Boolean = false): InnerTubeMusicApi {
        val account = if (signedIn) {
            YtConnection(cookies = mapOf("test" to "fixture"), accountName = "Fixture account")
        } else YtConnection.DISCONNECTED
        val auth = mockk<YtMusicAuthManager>(relaxed = true) {
            every { connection } returns MutableStateFlow(account)
        }
        val settings = mockk<SettingsPreferences> { every { readLanguageTagSync() } returns "en" }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when {
                request.url.encodedPath.endsWith("/player") -> {
                    val version = requireNotNull(request.header("X-YouTube-Client-Version"))
                    clients += version
                    playerResponse(version)
                }
                request.url.encodedPath.endsWith("/navigation/resolve_url") -> "{}"
                request.url.toString() == audioUrl -> "fixture bytes"
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
            val isProbe = request.url.toString() == audioUrl
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(if (isProbe) probeStatus else 200)
                .message("Fixture response")
                .header("Content-Type", if (isProbe) "audio/webm" else "application/json")
                .body(body.toResponseBody((if (isProbe) "audio/webm" else "application/json").toMediaType()))
                .build()
        }.build()
        return InnerTubeMusicApi(http, extractor, auth, settings, mockk(relaxed = true)).also { api ->
            api.webConfig = InnerTubeMusicApi.WebConfig("fixture-key", "fixture-version", null)
            api.lastVisitorBootstrapAttemptMs = System.currentTimeMillis()
            api.lastConfigFetchAttemptMs = System.currentTimeMillis()
            apis += api
        }
    }

    private fun fallbackStream() = YouTubeAudioStream(
        videoId, audioUrl, 251, "audio/webm", "opus", 145_000, 48_000,
        180_000L, null, true, "ANDROID_VR", ANONYMOUS_AUTH_SCOPE,
    )

    private companion object {
        const val videoId = "fixture0001"
        const val audioUrl = "https://fixture.invalid/audio"
        const val unavailableReason = "This video is not available in your country"
        const val unavailable = """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"$unavailableReason"}}"""
        const val playable = """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[{"itag":251,"url":"$audioUrl","mimeType":"audio/webm","bitrate":145000}]}}"""
    }
}
