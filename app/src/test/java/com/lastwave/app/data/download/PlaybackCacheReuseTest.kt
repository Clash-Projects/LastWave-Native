package com.lastwave.app.data.download

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.DefaultContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.playback.PlaybackMediaCacheExporter
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.TreeSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class PlaybackCacheReuseTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val manager = mockk<TrackDownloadManager>(relaxed = true)
    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        cacheDir = temp.newFolder("media_stream_cache")
        val ctx = RuntimeEnvironment.getApplication()
        every { manager.context } returns ctx
        every { manager.reconnectGenerations } returns ConcurrentHashMap<String, AtomicLong>().apply {
            put("dl_cache_key", AtomicLong())
        }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun completeSimpleCacheHit_exportsFullTrackWithZeroNetworkBytes() {
        val fullFlac = ByteArray(16_384) { i -> ((i * 13 + 5) and 0xFF).toByte() }.also {
            byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()).copyInto(it, 0)
        }
        val cacheKey = "lossless:vid1:27:999"
        val cachePair = createSimpleCache()
        val cache = cachePair.first
        try {
            writeToSimpleCache(cache, cacheKey, fullFlac, totalLength = fullFlac.size.toLong())

            val inspected = PlaybackMediaCacheExporter.inspectCachedStream(
                mediaCache = cache,
                cacheKey = cacheKey,
                url = "https://cdn.example/hi_res.flac",
                mimeType = "audio/flac",
                requestHeaders = emptyMap(),
                qualityTier = LosslessMusicApi.QUALITY_MAX_HI_RES,
                audioCodec = "24/96kHz",
                isLossless = true,
                bitDepth = 24,
                samplingRateKHz = 96.0,
                durationMs = 180_000L,
            )

            assertThat(inspected).isNotNull()
            assertThat(inspected!!.isComplete).isTrue()
            assertThat(inspected.cachedPrefixBytes).isEqualTo(fullFlac.size.toLong())

            val outFile = temp.newFile("complete_export.flac")
            val copied = PlaybackMediaCacheExporter.exportContiguousPrefix(
                mediaCache = cache,
                cacheKey = cacheKey,
                maxBytes = inspected.cachedPrefixBytes,
                target = outFile,
            )

            assertThat(copied).isEqualTo(fullFlac.size.toLong())
            assertThat(outFile.readBytes()).isEqualTo(fullFlac)
        } finally {
            cache.release()
            cachePair.second.close()
        }
    }

    @Test
    fun partialSimpleCachePrefix_exportsCachedBytesAndResumesOnlyRemainingRange() = runBlocking {
        val totalAudio = ByteArray(16_384) { i -> ((i * 7 + 19) and 0xFF).toByte() }.also {
            byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()).copyInto(it, 0)
        }
        val prefixSize = 6_144
        val cacheKey = "lossless:vid_partial:6:42"
        val requests = CopyOnWriteArrayList<Request>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            requests += req
            val rangeHeader = req.header("Range").orEmpty()
            val start = rangeHeader.substringAfter("bytes=").substringBefore('-').toInt()
            val end = totalAudio.lastIndex
            val slice = totalAudio.copyOfRange(start, totalAudio.size)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(206)
                .message("Partial Content")
                .header("Content-Type", "audio/flac")
                .header("Content-Range", "bytes $start-$end/${totalAudio.size}")
                .body(slice.toResponseBody("audio/flac".toMediaType()))
                .build()
        }.build()

        val cachePair = createSimpleCache()
        val cache = cachePair.first
        try {
            every { manager.downloadClient } returns http
            writeToSimpleCache(
                cache = cache,
                key = cacheKey,
                bytes = totalAudio.copyOfRange(0, prefixSize),
                totalLength = totalAudio.size.toLong(),
            )

            val inspected = PlaybackMediaCacheExporter.inspectCachedStream(
                mediaCache = cache,
                cacheKey = cacheKey,
                url = "https://cdn.example/partial.flac",
                mimeType = "audio/flac",
                requestHeaders = emptyMap(),
                qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS,
                audioCodec = "16/44.1kHz",
                isLossless = true,
                bitDepth = 16,
                samplingRateKHz = 44.1,
                durationMs = 200_000L,
            )!!

            assertThat(inspected.isComplete).isFalse()
            assertThat(inspected.cachedPrefixBytes).isEqualTo(prefixSize.toLong())
            assertThat(inspected.expectedTotalBytes).isEqualTo(totalAudio.size.toLong())

            val outFile = temp.newFile("partial_resume.flac")
            val copiedPrefix = PlaybackMediaCacheExporter.exportContiguousPrefix(
                mediaCache = cache,
                cacheKey = cacheKey,
                maxBytes = inspected.cachedPrefixBytes,
                target = outFile,
            )
            assertThat(copiedPrefix).isEqualTo(prefixSize.toLong())

            val transfer = manager.downloadSingleStream(
                downloadKey = "dl_cache_key",
                url = inspected.url,
                target = outFile,
                requestHeaders = inspected.requestHeaders,
                expectedContentLength = inspected.expectedTotalBytes,
                onConnectionStateChanged = {},
                onProgress = { _, _ -> },
            )

            assertThat(requests).hasSize(1)
            assertThat(requests.single().header("Range")).isEqualTo("bytes=$prefixSize-")
            assertThat(transfer.bytesDownloaded).isEqualTo(totalAudio.size.toLong())
            assertThat(outFile.readBytes()).isEqualTo(totalAudio)
        } finally {
            cache.release()
            cachePair.second.close()
            http.dispatcher.executorService.shutdown()
            http.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS)
            http.connectionPool.evictAll()
        }
    }

    @Test
    fun gapAfterFirstCachedWindow_stopsContiguousPrefixAtHole() {
        val chunk0 = ByteArray(2_048) { 0x11 }.also {
            byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()).copyInto(it, 0)
        }
        val chunk2 = ByteArray(2_048) { 0x22 }
        val f0 = temp.newFile("span0.bin").apply { writeBytes(chunk0) }
        val f2 = temp.newFile("span2.bin").apply { writeBytes(chunk2) }
        val spans = TreeSet<CacheSpan> { a, b -> a.position.compareTo(b.position) }.apply {
            add(CacheSpan("k", 0L, chunk0.size.toLong(), 0L, f0))
            // Intentional hole between 2048 and 4096
            add(CacheSpan("k", 4_096L, chunk2.size.toLong(), 0L, f2))
        }
        val mockCache = mockk<Cache>()
        every { mockCache.getCachedSpans("k") } returns spans
        every { mockCache.getContentMetadata("k") } returns DefaultContentMetadata(emptyMap())

        val prefix = PlaybackMediaCacheExporter.measureContiguousPrefix(mockCache, "k")
        assertThat(prefix).isEqualTo(2_048L)
    }

    @Test
    fun endToEndDownload_completeCacheHit_savesFromSimpleCacheWithZeroNetworkOrLosslessResolve() {
        runBlocking {
        val fullFlac = ByteArray(16_384) { i -> ((i * 11 + 3) and 0xFF).toByte() }.also {
            byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()).copyInto(it, 0)
        }
        val cacheKey = "lossless:vid_e2e:6:77"
        val cachePair = createSimpleCache()
        val cache = cachePair.first
        val inserted = mutableListOf<DownloadedTrackEntity>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val noNetworkClient = OkHttpClient.Builder().addInterceptor { chain ->
            throw AssertionError("Unexpected HTTP request during complete cache reuse: ${chain.request().url}")
        }.build()

        try {
            writeToSimpleCache(cache, cacheKey, fullFlac, totalLength = fullFlac.size.toLong())

            val testCacheDir = temp.newFolder("e2e_cache")
            val testFilesDir = temp.newFolder("e2e_files")
            val testNoBackupDir = temp.newFolder("e2e_nobackup")
            val savedAudioFile = temp.newFile("saved_midnight_city.flac")
            val fakeUri = Uri.parse("content://media/external/audio/media/42")
            val resolver = mockk<ContentResolver>(relaxed = true)
            every { resolver.query(any(), any(), any(), any(), any()) } returns null
            every { resolver.insert(any(), any()) } returns fakeUri
            every { resolver.openOutputStream(fakeUri) } answers { FileOutputStream(savedAudioFile) }
            every { resolver.openOutputStream(fakeUri, any()) } answers { FileOutputStream(savedAudioFile) }
            every { resolver.update(fakeUri, any(), any(), any()) } returns 1

            val ctx = mockk<Context>(relaxed = true)
            every { ctx.applicationContext } returns ctx
            every { ctx.contentResolver } returns resolver
            every { ctx.cacheDir } returns testCacheDir
            every { ctx.filesDir } returns testFilesDir
            every { ctx.noBackupFilesDir } returns testNoBackupDir
            every { ctx.getSystemService(any<String>()) } returns null

            val dao = mockk<DownloadedTrackDao>(relaxed = true)
            coEvery { dao.findByTrackKey(any()) } returns null
            coEvery { dao.findByTitleAndArtist(any(), any()) } returns null
            coEvery { dao.insert(any()) } coAnswers {
                val e = firstArg<DownloadedTrackEntity>()
                inserted += e
                1L
            }
            val settings = mockk<SettingsPreferences>(relaxed = true)
            every { settings.settings } returns flowOf(
                MiscSettings(
                    downloadLyrics = false,
                    downloadFolder = "LastWaveCacheTest",
                ),
            )
            val losslessApi = mockk<LosslessMusicApi>(relaxed = true)
            every { losslessApi.isCoolingDown } returns false
            val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
            val artworkRepo = mockk<ArtworkRepository>(relaxed = true)
            val artMap = MutableStateFlow(mapOf(ArtworkNormalizer.cacheKey("Midnight City", "M83") to ""))
            every { artworkRepo.resolved } returns artMap
            coEvery { artworkRepo.resolve(any(), any()) } returns Unit
            val tagWriter = mockk<AudioTagWriter>(relaxed = true)
            coEvery {
                tagWriter.embedMetadata(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } returns true

            val downloadManager = TrackDownloadManager(
                context = ctx,
                innerTube = innerTube,
                artworkRepository = artworkRepo,
                iTunesSearchClient = mockk(relaxed = true),
                lyricsRepository = mockk(relaxed = true),
                audioTagWriter = tagWriter,
                okHttpClient = noNetworkClient,
                downloadedTrackDao = dao,
                settingsPreferences = settings,
                applicationScope = scope,
                moduleResolver = mockk(relaxed = true),
                segBridge = mockk(relaxed = true),
                offlineLicense = mockk(relaxed = true),
                moduleManager = mockk(relaxed = true),
                flacTranscoder = mockk(relaxed = true),
                losslessMusicApi = losslessApi,
                cachedPlaybackProvider = { _, _, _, requestedQuality, targetFile ->
                    if (requestedQuality != LosslessMusicApi.QUALITY_CD_LOSSLESS) return@TrackDownloadManager null
                    val inspected = PlaybackMediaCacheExporter.inspectCachedStream(
                        mediaCache = cache,
                        cacheKey = cacheKey,
                        url = "https://cdn.example/cached.flac",
                        mimeType = "audio/flac",
                        requestHeaders = emptyMap(),
                        qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS,
                        audioCodec = "16/44.1kHz",
                        isLossless = true,
                        bitDepth = 16,
                        samplingRateKHz = 44.1,
                        durationMs = 195_000L,
                    )!!
                    val copied = PlaybackMediaCacheExporter.exportContiguousPrefix(
                        mediaCache = cache,
                        cacheKey = cacheKey,
                        maxBytes = inspected.cachedPrefixBytes,
                        target = targetFile,
                    )
                    inspected.copy(cachedPrefixBytes = copied)
                },
            )

            downloadManager.downloadTrack(
                title = "Midnight City",
                artist = "M83",
                album = "Hurry Up",
                qualityOverride = LosslessMusicApi.QUALITY_CD_LOSSLESS,
            )

            val key = downloadManager.makeDownloadKey("Midnight City", "M83")
            withTimeout(10_000L) {
                downloadManager.activeJobs[key]?.join()
            }

            assertThat(downloadManager.downloads.value[key]?.error).isNull()
            assertThat(inserted).hasSize(1)
            val saved = inserted.single()
            assertThat(saved.isLossless).isTrue()
            assertThat(saved.formatBadge).isEqualTo("16/44.1kHz")
            assertThat(saved.mediaStoreUri).isEqualTo(fakeUri.toString())
            assertThat(savedAudioFile.readBytes()).isEqualTo(fullFlac)
            coVerify(exactly = 0) {
                losslessApi.resolveStream(any(), any(), any(), any(), any(), any(), any(), any())
            }
            Unit
        } finally {
            scope.cancel()
            cache.release()
            cachePair.second.close()
            noNetworkClient.dispatcher.executorService.shutdown()
            noNetworkClient.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS)
            noNetworkClient.connectionPool.evictAll()
        }
        }
    }

    private fun createSimpleCache(): Pair<SimpleCache, StandaloneDatabaseProvider> {
        val ctx = RuntimeEnvironment.getApplication()
        val db = StandaloneDatabaseProvider(ctx)
        return SimpleCache(cacheDir, NoOpCacheEvictor(), db) to db
    }

    private fun writeToSimpleCache(cache: SimpleCache, key: String, bytes: ByteArray, totalLength: Long) {
        val hole = cache.startReadWrite(key, 0L, bytes.size.toLong())
        try {
            val file = cache.startFile(key, 0L, bytes.size.toLong())
            file.outputStream().use { it.write(bytes) }
            cache.commitFile(file, bytes.size.toLong())
            cache.applyContentMetadataMutations(
                key,
                ContentMetadataMutations().also { ContentMetadataMutations.setContentLength(it, totalLength) },
            )
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
