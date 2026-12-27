package com.lastwave.app.data.download

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.addon.HybridMediaServer
import com.lastwave.app.data.local.HttpAddonConfig
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.lossless.NativeSecrets
import com.lastwave.app.data.plugin.ModuleManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LosslessDownloadReliabilityTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val manager = mockk<TrackDownloadManager>(relaxed = true)
    private val seenRequests = CopyOnWriteArrayList<Request>()

    @Before
    fun setUp() {
        every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns null
        every { manager.context } returns context
        every { manager.reconnectGenerations } returns ConcurrentHashMap<String, AtomicLong>().apply {
            put("dl_key", AtomicLong())
        }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun resolveStreamForDownload_fallsBackToStreamIntentWhenDownloadIntentRejected() = runBlocking {
        val streamIntents = CopyOnWriteArrayList<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            seenRequests += req
            val url = req.url.toString()
            when {
                url.contains("/search") -> jsonResponse(
                    req,
                    200,
                    """{"tracks":[{"id":"t1","title":"Midnight City","artist":"M83","album":"Hurry Up, We're Dreaming","duration":243,"audioQuality":"HI_RES_LOSSLESS","bitDepth":24}]}""",
                )
                url.contains("/stream/t1") -> {
                    val intent = req.header("X-LW-Intent").orEmpty()
                    streamIntents += intent
                    if (intent == "download") {
                        // Addons/proxies may block download intent while stream playback works.
                        jsonResponse(req, 429, """{"error":"download quota exhausted"}""")
                    } else {
                        jsonResponse(
                            req,
                            200,
                            """{"url":"https://cdn.example/midnight.flac","codec":"flac","bitDepth":24,"sampleRate":96000,"quality":"HI_RES_LOSSLESS"}""",
                        )
                    }
                }
                else -> jsonResponse(req, 404, """{"error":"unexpected"}""")
            }
        }.build()

        try {
            val api = createLosslessApi(http)
            val playback = api.resolveStream(
                title = "Midnight City",
                artist = "M83",
                expectedDurationSeconds = 243,
                preferredQuality = LosslessMusicApi.QUALITY_MAX_HI_RES,
                isDownload = false,
            )
            assertThat(playback).isNotNull()
            assertThat(playback!!.url).isEqualTo("https://cdn.example/midnight.flac")

            val download = api.resolveStream(
                title = "Midnight City",
                artist = "M83",
                expectedDurationSeconds = 243,
                preferredQuality = LosslessMusicApi.QUALITY_MAX_HI_RES,
                isDownload = true,
            )
            assertThat(download).isNotNull()
            assertThat(download!!.url).isEqualTo("https://cdn.example/midnight.flac")
            assertThat(api.isCoolingDown).isFalse()
            assertThat(streamIntents).contains("download")
            assertThat(streamIntents).contains("stream")
        } finally {
            shutdownClient(http)
        }
    }

    @Test
    fun dolbyRequestAnsweredWithAacGetsTheLosslessStream() = runBlocking {
        val aacManifest = android.util.Base64.encodeToString(
            """<MPD><Representation codecs="mp4a.40.2"/></MPD>""".toByteArray(), android.util.Base64.NO_WRAP,
        )
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            when {
                url.contains("/search") -> jsonResponse(
                    req,
                    200,
                    """{"tracks":[{"id":"t1","title":"Midnight City","artist":"M83","duration":243,"atmos":true}]}""",
                )
                // The addon flags the song as Dolby but its manifest is plain AAC.
                url.contains("quality=atmos") -> jsonResponse(
                    req, 200, """{"dataUrl":"data:application/dash+xml;base64,$aacManifest","atmos":true}""",
                )
                url.contains("/stream/t1") -> jsonResponse(
                    req,
                    200,
                    """{"url":"https://cdn.example/midnight.flac","codec":"flac","bitDepth":24,"sampleRate":96000}""",
                )
                else -> jsonResponse(req, 404, "{}")
            }
        }.build()

        try {
            val stream = createLosslessApi(http).resolveStream(
                title = "Midnight City",
                artist = "M83",
                expectedDurationSeconds = 243,
                preferredQuality = LosslessMusicApi.QUALITY_DOLBY_ATMOS,
                isDownload = true,
            )
            assertThat(stream!!.url).isEqualTo("https://cdn.example/midnight.flac")
            assertThat(stream.audioCodecOverride).isNull()
        } finally {
            shutdownClient(http)
        }
    }

    @Test
    fun parseTidalDashManifest_fetchesHttpManifestWithoutMpdOrDashInUrl() {
        val mpdXml = """
            <MPD>
              <Period>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation codecs="flac" bandwidth="3500000">
                    <SegmentTemplate initialization="https://cdn.example/init.mp4" media="https://cdn.example/seg_${'$'}Number${'$'}.m4s" startNumber="1" duration="4" timescale="1"/>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            if (req.url.toString() == "https://addon.example/manifest/12345") {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "application/dash+xml")
                    .body(mpdXml.toResponseBody("application/dash+xml".toMediaType()))
                    .build()
            } else {
                jsonResponse(req, 404, "{}")
            }
        }.build()

        try {
            every { manager.downloadClient } returns http
            val parsed = manager.parseTidalDashManifest("https://addon.example/manifest/12345")
            assertThat(parsed).isNotNull()
            assertThat(parsed!!.codec).isEqualTo("flac")
            assertThat(parsed.initUrl).isEqualTo("https://cdn.example/init.mp4")
        } finally {
            shutdownClient(http)
        }
    }

    @Test
    fun downloadDashSegments_supportsSegmentListExplicitUrls() = runBlocking {
        val mpdXml = """
            <MPD>
              <Period>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation codecs="flac">
                    <BaseURL>https://cdn.example/track/</BaseURL>
                    <SegmentList>
                      <Initialization sourceURL="init.mp4"/>
                      <SegmentURL media="seg-alpha.m4s"/>
                      <SegmentURL media="seg-beta.m4s"/>
                      <SegmentURL media="seg-gamma.m4s"/>
                    </SegmentList>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val initBytes = "INIT".toByteArray()
        val seg1 = "SEG1".toByteArray()
        val seg2 = "SEG2".toByteArray()
        val seg3 = "SEG3".toByteArray()

        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val payload = when (req.url.toString()) {
                "https://cdn.example/track/init.mp4" -> initBytes
                "https://cdn.example/track/seg-alpha.m4s" -> seg1
                "https://cdn.example/track/seg-beta.m4s" -> seg2
                "https://cdn.example/track/seg-gamma.m4s" -> seg3
                else -> return@addInterceptor jsonResponse(req, 404, "{}")
            }
            bytesResponse(req, 200, payload)
        }.build()

        try {
            every { manager.downloadClient } returns http
            val parsed = manager.parseTidalDashManifest(mpdXml)!!
            assertThat(parsed.segmentCount).isEqualTo(3)
            assertThat(parsed.segmentUrls).hasSize(3)
            val target = File(temp.root, "dash_seglist.m4a")
            val result = manager.downloadDashSegmentsToTempFile(
                downloadKey = "dl_key",
                notificationId = 1,
                title = "Midnight City",
                artist = "M83",
                formatBadge = "24/96kHz",
                initUrl = parsed.initUrl,
                mediaTemplate = parsed.mediaTemplate,
                segmentCount = parsed.segmentCount,
                startNumber = parsed.startNumber,
                segmentUrls = parsed.segmentUrls,
                headers = emptyMap(),
                target = target,
            )

            assertThat(result.completedSegments).isEqualTo(3)
            assertThat(target.readBytes()).isEqualTo(initBytes + seg1 + seg2 + seg3)
        } finally {
            shutdownClient(http)
        }
    }

    @Test
    fun downloadDashSegments_retriesTransientChunkErrorWithoutCorruptingOutput() = runBlocking {
        val initBytes = "INIT".toByteArray()
        val seg1 = "PART1".toByteArray()
        val seg2 = "PART2".toByteArray()
        val seg2Attempts = AtomicInteger(0)

        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            when (req.url.toString()) {
                "https://cdn.example/init.mp4" -> bytesResponse(req, 200, initBytes)
                "https://cdn.example/seg_1.m4s" -> bytesResponse(req, 200, seg1)
                "https://cdn.example/seg_2.m4s" -> {
                    if (seg2Attempts.incrementAndGet() == 1) {
                        jsonResponse(req, 503, """{"error":"transient"}""")
                    } else {
                        bytesResponse(req, 200, seg2)
                    }
                }
                else -> jsonResponse(req, 404, "{}")
            }
        }.build()

        try {
            every { manager.downloadClient } returns http
            val target = File(temp.root, "dash_retry.m4a")
            val result = manager.downloadDashSegmentsToTempFile(
                downloadKey = "dl_key",
                notificationId = 2,
                title = "Midnight City",
                artist = "M83",
                formatBadge = "24/96kHz",
                initUrl = "https://cdn.example/init.mp4",
                mediaTemplate = "https://cdn.example/seg_${'$'}Number${'$'}.m4s",
                segmentCount = 2,
                startNumber = 1,
                headers = emptyMap(),
                target = target,
            )

            assertThat(seg2Attempts.get()).isEqualTo(2)
            assertThat(result.completedSegments).isEqualTo(2)
            assertThat(target.readBytes()).isEqualTo(initBytes + seg1 + seg2)
        } finally {
            shutdownClient(http)
        }
    }

    private fun createLosslessApi(http: OkHttpClient): LosslessMusicApi {
        val settings = mockk<SettingsPreferences>()
        every { settings.settings } returns flowOf(
            MiscSettings(
                httpAddons = listOf(HttpAddonConfig(id = "a1", url = "https://addon.example", enabled = true)),
            ),
        )
        every { settings.addonRace } returns MutableStateFlow(false)
        val native = mockk<NativeSecrets>()
        every { native.signAddonRequest(any(), any()) } returns null
        return LosslessMusicApi(http, mockk<ModuleManager>(), native, settings, mockk<HybridMediaServer>(relaxUnitFun = true))
    }

    private fun jsonResponse(req: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", "application/json")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private fun bytesResponse(req: Request, code: Int, body: ByteArray): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .header("Content-Type", "audio/mp4")
            .body(body.toResponseBody("audio/mp4".toMediaType()))
            .build()

    private fun shutdownClient(client: OkHttpClient) {
        client.dispatcher.executorService.shutdown()
        client.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS)
        client.connectionPool.evictAll()
    }
}
