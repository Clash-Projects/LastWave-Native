package com.lastwave.app.playback

import android.util.Log
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.download.detectAudioContainer
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Snapshot of a cached or partially cached playback stream available for reuse
 * by offline downloads without re-fetching bytes already stored in [Cache].
 */
data class CachedPlaybackMatch(
    val cacheKey: String,
    val url: String,
    val mimeType: String,
    val requestHeaders: Map<String, String>,
    val qualityTier: Int?,
    val audioCodec: String?,
    val isLossless: Boolean,
    val bitDepth: Int?,
    val samplingRateKHz: Double?,
    val durationMs: Long?,
    val cachedPrefixBytes: Long,
    val expectedTotalBytes: Long?,
    val isComplete: Boolean,
)

/**
 * Inspects and exports contiguous cached playback byte prefixes from Media3
 * [Cache] so completed or mid-song liked downloads skip redundant transfers.
 */
internal object PlaybackMediaCacheExporter {
    private const val TAG = "PlaybackCacheExporter"
    private const val COPY_BUFFER_BYTES = 128 * 1024

    fun inspectCachedStream(
        mediaCache: Cache,
        cacheKey: String,
        url: String,
        mimeType: String,
        requestHeaders: Map<String, String>,
        qualityTier: Int?,
        audioCodec: String?,
        isLossless: Boolean,
        bitDepth: Int?,
        samplingRateKHz: Double?,
        durationMs: Long?,
        fallbackTotalBytes: Long? = null,
    ): CachedPlaybackMatch? {
        if (cacheKey.isBlank()) return null
        if (mimeType.equals("application/dash+xml", ignoreCase = true) ||
            mimeType.contains("mpegurl", ignoreCase = true)
        ) {
            return null
        }

        val metadataTotal = runCatching {
            ContentMetadata.getContentLength(mediaCache.getContentMetadata(cacheKey))
        }.getOrDefault(-1L).takeIf { it > 0L }
        val expectedTotal = metadataTotal ?: fallbackTotalBytes?.takeIf { it > 0L }
        val contiguousPrefix = measureContiguousPrefix(mediaCache, cacheKey)
        val clampedPrefix = if (expectedTotal != null) {
            minOf(contiguousPrefix, expectedTotal)
        } else {
            contiguousPrefix
        }
        val isComplete = expectedTotal != null &&
            expectedTotal >= TrackDownloadManager.MIN_VALID_AUDIO_BYTES &&
            clampedPrefix >= expectedTotal

        return CachedPlaybackMatch(
            cacheKey = cacheKey,
            url = url,
            mimeType = mimeType,
            requestHeaders = requestHeaders,
            qualityTier = qualityTier,
            audioCodec = audioCodec,
            isLossless = isLossless,
            bitDepth = bitDepth,
            samplingRateKHz = samplingRateKHz,
            durationMs = durationMs,
            cachedPrefixBytes = clampedPrefix,
            expectedTotalBytes = expectedTotal,
            isComplete = isComplete,
        )
    }

    fun measureContiguousPrefix(mediaCache: Cache, cacheKey: String): Long {
        val spans = runCatching { mediaCache.getCachedSpans(cacheKey) }.getOrNull() ?: return 0L
        var contiguousEnd = 0L
        for (span in spans) {
            if (!span.isCached) continue
            val spanFile = span.file ?: continue
            if (span.position > contiguousEnd) break
            val available = minOf(span.length, spanFile.length())
            if (available <= 0L) continue
            val spanEnd = span.position + available
            if (spanEnd > contiguousEnd) contiguousEnd = spanEnd
        }
        return contiguousEnd
    }

    /**
     * Copies `[0, maxBytes)` from contiguous cached spans into [target] and
     * verifies the resulting file header. Deletes [target] on mismatch or short read.
     */
    fun exportContiguousPrefix(
        mediaCache: Cache,
        cacheKey: String,
        maxBytes: Long,
        target: File,
        validateContainerHeader: (File) -> String? = ::detectAudioContainer,
    ): Long {
        if (maxBytes < TrackDownloadManager.MIN_VALID_AUDIO_BYTES) return 0L
        val spans = runCatching { mediaCache.getCachedSpans(cacheKey) }.getOrNull() ?: return 0L
        var written = 0L
        try {
            FileOutputStream(target, false).use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                for (span in spans) {
                    if (written >= maxBytes) break
                    if (!span.isCached) continue
                    val spanFile = span.file ?: continue
                    if (span.position > written) break
                    val spanAvailable = minOf(span.length, spanFile.length())
                    val spanEnd = minOf(span.position + spanAvailable, maxBytes)
                    if (spanEnd <= written) continue

                    val skipInSpan = written - span.position
                    var remaining = spanEnd - written
                    RandomAccessFile(spanFile, "r").use { input ->
                        input.seek(skipInSpan)
                        while (remaining > 0L) {
                            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (read <= 0) {
                                throw java.io.EOFException("Cached span truncated at $written/$maxBytes")
                            }
                            output.write(buffer, 0, read)
                            written += read
                            remaining -= read
                        }
                    }
                }
                output.flush()
                output.fd.sync()
            }
            if (written < maxBytes || target.length() != written || validateContainerHeader(target) == null) {
                runCatching { target.delete() }
                return 0L
            }
            return written
        } catch (t: Throwable) {
            Log.w(TAG, "Failed exporting cached prefix for $cacheKey: ${t.message}")
            runCatching { target.delete() }
            return 0L
        }
    }
}
