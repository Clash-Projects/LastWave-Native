package com.lastwave.wear.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Issues bounded <= 512 KB HTTP Range chunks for googlevideo/youtube streams so
 * standalone watch playback never hits YouTube's mid-song 403 on open-ended ranges.
 */
@UnstableApi
class WatchChunkedRangeDataSource(
    private val upstream: DataSource,
    private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
) : DataSource {

    private var currentDataSpec: DataSpec? = null
    private var currentPosition: Long = 0L
    private var requestedLength: Long = C.LENGTH_UNSET.toLong()
    private var bytesReadTotal: Long = 0L
    private var currentChunkRemaining: Long = 0L
    private var isCurrentChunkOpen: Boolean = false
    private var chunked: Boolean = false
    private var totalLength: Long = C.LENGTH_UNSET.toLong()

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        closeQuietly()
        currentDataSpec = dataSpec
        currentPosition = dataSpec.position
        requestedLength = dataSpec.length
        bytesReadTotal = 0L
        totalLength = C.LENGTH_UNSET.toLong()

        val host = dataSpec.uri.host.orEmpty()
        val isYouTube = host.contains("googlevideo.com") || host.contains("youtube.com")
        chunked = isYouTube && (dataSpec.length == C.LENGTH_UNSET.toLong() || dataSpec.length > chunkSize)
        if (!chunked) {
            return upstream.open(dataSpec)
        }

        openNextChunk()
        return when {
            requestedLength != C.LENGTH_UNSET.toLong() -> requestedLength
            totalLength != C.LENGTH_UNSET.toLong() -> (totalLength - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    private fun openNextChunk() {
        closeQuietly()
        val spec = currentDataSpec ?: return
        val chunkLength = when {
            requestedLength != C.LENGTH_UNSET.toLong() -> {
                val rem = requestedLength - bytesReadTotal
                if (rem <= 0L) return
                minOf(chunkSize, rem)
            }
            totalLength != C.LENGTH_UNSET.toLong() -> {
                val rem = totalLength - currentPosition
                if (rem <= 0L) return
                minOf(chunkSize, rem)
            }
            else -> chunkSize
        }

        val chunkSpec = spec.buildUpon()
            .setPosition(currentPosition)
            .setLength(chunkLength)
            .build()

        val openedLen = try {
            upstream.open(chunkSpec)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode == 416 && bytesReadTotal > 0L) {
                currentChunkRemaining = 0L
                isCurrentChunkOpen = false
                return
            }
            throw e
        }

        isCurrentChunkOpen = true
        if (totalLength == C.LENGTH_UNSET.toLong()) {
            val crHeader = upstream.responseHeaders["Content-Range"]?.firstOrNull()
                ?: upstream.responseHeaders["content-range"]?.firstOrNull()
            totalLength = parseContentRangeTotal(crHeader) ?: C.LENGTH_UNSET.toLong()
        }
        currentChunkRemaining = if (openedLen != C.LENGTH_UNSET.toLong()) openedLen else chunkLength
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (requestedLength != C.LENGTH_UNSET.toLong() && bytesReadTotal >= requestedLength) return C.RESULT_END_OF_INPUT
        if (totalLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalLength) return C.RESULT_END_OF_INPUT

        if (!isCurrentChunkOpen || currentChunkRemaining == 0L) {
            openNextChunk()
            if (!isCurrentChunkOpen || currentChunkRemaining == 0L) return C.RESULT_END_OF_INPUT
        }

        val toRead = minOf(length.toLong(), currentChunkRemaining).toInt()
        val bytesRead = upstream.read(buffer, offset, toRead)
        if (bytesRead == C.RESULT_END_OF_INPUT) {
            closeQuietly()
            if (totalLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalLength) {
                return C.RESULT_END_OF_INPUT
            }
            openNextChunk()
            if (!isCurrentChunkOpen || currentChunkRemaining == 0L) return C.RESULT_END_OF_INPUT
            val retryToRead = minOf(length.toLong(), currentChunkRemaining).toInt()
            val retryRead = upstream.read(buffer, offset, retryToRead)
            if (retryRead > 0) {
                currentPosition += retryRead
                bytesReadTotal += retryRead
                currentChunkRemaining -= retryRead
            }
            return retryRead
        }

        if (bytesRead > 0) {
            currentPosition += bytesRead
            bytesReadTotal += bytesRead
            currentChunkRemaining -= bytesRead
        }
        return bytesRead
    }

    override fun getUri(): Uri? = upstream.uri ?: currentDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        currentDataSpec = null
        closeQuietly()
    }

    private fun closeQuietly() {
        if (isCurrentChunkOpen || !chunked) {
            try {
                upstream.close()
            } catch (_: IOException) {
            }
            isCurrentChunkOpen = false
            currentChunkRemaining = 0L
        }
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        val totalPart = header?.substringAfter('/')?.trim() ?: return null
        return if (totalPart == "*") null else totalPart.toLongOrNull()
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 512L * 1024L
    }
}
