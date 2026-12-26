package com.lastwave.app.widget.wave

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.File
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WaveWidgetArt {
    data class Result(
        val art: Bitmap?,
        val backdrop: Bitmap?,
        val colors: WaveWidgetColors?,
        val recentArt: Map<String, Bitmap> = emptyMap(),
        val nextArt: Map<String, Bitmap> = emptyMap(),
    )

    private const val ART_SIZE = 384
    private const val PALETTE_SIZE = 48
    private const val BLUR_SIZE = 192
    private const val THUMBNAIL_SIZE = 144
    private const val CACHE_SIZE = 8
    private const val THUMBNAIL_CACHE_SIZE = 16
    private val cache = object : LinkedHashMap<String, Result>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result>?): Boolean = size > CACHE_SIZE
    }
    private val thumbnailCache = object : LinkedHashMap<String, Bitmap>(THUMBNAIL_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > THUMBNAIL_CACHE_SIZE
    }

    private data class Source(val bitmap: Bitmap, val owned: Boolean) {
        fun release() {
            if (owned && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    private const val RETRY_MS = 30_000L

    @Volatile
    private var lastFailure: Pair<String, Long>? = null

    @Volatile
    private var retryAt = 0L

    /** True once when a cover that failed to load is worth another try. */
    fun takeRetry(): Boolean {
        if (retryAt == 0L || SystemClock.elapsedRealtime() < retryAt) return false
        retryAt = 0L
        return true
    }

    suspend fun resolve(
        context: Context,
        trackId: String,
        artworkUri: String?,
        artworkPath: String?,
        bitmap: Bitmap? = null,
    ): Result = withContext(Dispatchers.IO) {
        val key = buildString {
            append(trackId).append('|').append(artworkUri).append('|').append(artworkPath)
            bitmap?.takeIf { !it.isRecycled }?.let {
                append('|').append(System.identityHashCode(it)).append(':').append(it.width).append('x').append(it.height)
            }
        }
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        // Karaoke asks every second; without the pause a missing cover would be fetched each time.
        val failure = lastFailure
        if (failure != null && failure.first == key && SystemClock.elapsedRealtime() - failure.second < RETRY_MS) {
            return@withContext Result(null, null, null)
        }
        val source = loadSource(context, artworkUri, artworkPath, bitmap, ART_SIZE) ?: run {
            val now = SystemClock.elapsedRealtime()
            lastFailure = key to now
            retryAt = now + RETRY_MS
            return@withContext Result(null, null, null)
        }
        val square = squareSource(source, ART_SIZE)
            ?: return@withContext Result(null, null, null)
        val paletteBitmap = Bitmap.createScaledBitmap(square, PALETTE_SIZE, PALETTE_SIZE, true)
        val palette = try {
            runCatching { Palette.from(paletteBitmap).maximumColorCount(12).generate() }.getOrNull()
        } finally {
            paletteBitmap.recycle()
        }
        val swatch = palette?.vibrantSwatch?.rgb
            ?: palette?.dominantSwatch?.rgb
            ?: palette?.mutedSwatch?.rgb
        val result = Result(
            // Each layout applies its own surface, circle or rounded mask.
            art = square,
            backdrop = Bitmap.createScaledBitmap(square, BLUR_SIZE, BLUR_SIZE, true).also(::blur),
            // Dynamic layouts use a deliberately dark artwork scrim so their
            // typography remains readable across bright and mixed covers.
            colors = swatch?.let { WaveWidgetColors.derive(it, dark = true) },
        )
        synchronized(cache) { cache[key] = result }
        result
    }

    /** Each library row uses up to four small covers. Failed loads remain retryable. */
    suspend fun resolveRecent(context: Context, tracks: List<WaveQueueTrack>): Map<String, Bitmap> =
        withContext(Dispatchers.IO) {
            val result = LinkedHashMap<String, Bitmap>()
            for (track in tracks.filter { it.trackId.isNotBlank() }.distinctBy { it.trackId }.take(4)) {
                val uri = track.artworkUri?.takeIf(String::isNotBlank) ?: continue
                val key = "${track.trackId}|$uri"
                val cached = synchronized(thumbnailCache) { thumbnailCache[key] }
                if (cached != null && !cached.isRecycled) {
                    result[track.trackId] = cached
                    continue
                }
                val source = loadSource(context, uri, null, null, THUMBNAIL_SIZE)
                if (source == null) {
                    retryAt = SystemClock.elapsedRealtime() + RETRY_MS
                    continue
                }
                val thumbnail = squareSource(source, THUMBNAIL_SIZE) ?: continue
                synchronized(thumbnailCache) { thumbnailCache[key] = thumbnail }
                result[track.trackId] = thumbnail
            }
            result
        }

    private suspend fun loadSource(
        context: Context,
        artworkUri: String?,
        artworkPath: String?,
        bitmap: Bitmap?,
        size: Int,
    ): Source? {
        bitmap?.takeIf { !it.isRecycled }?.let { return Source(it, owned = false) }
        artworkPath?.takeIf(String::isNotBlank)?.let { path ->
            val file = File(path)
            if (file.isFile) decodeSampledFile(path, size * 2)?.let { return Source(it, owned = true) }
        }
        val uri = artworkUri?.takeIf(String::isNotBlank) ?: return null
        val result = runCatching {
            context.imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(uri)
                    .size(size)
                    .allowHardware(false)
                    .build(),
            )
        }.getOrNull() as? SuccessResult
        val drawable = result?.drawable ?: return null
        val decoded = drawable.toBitmap(config = Bitmap.Config.ARGB_8888)
        val sharedBitmap = (drawable as? BitmapDrawable)?.bitmap
        return Source(decoded, owned = decoded !== sharedBitmap)
    }

    private fun decodeSampledFile(path: String, maximumSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maximumSide * 2) {
            sampleSize *= 2
        }
        return BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        )
    }

    /** Squeezes a non-square cover into the tile: cropping cuts the titles off video thumbnails. */
    private fun squeeze(source: Bitmap, size: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { output ->
            Canvas(output).drawBitmap(
                source,
                null,
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
        }

    private fun squareSource(source: Source, size: Int): Bitmap? {
        val software = if (android.os.Build.VERSION.SDK_INT >= 26 && source.bitmap.config == Bitmap.Config.HARDWARE) {
            source.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source.bitmap
        }
        return try {
            software?.let { squeeze(it, size) }
        } finally {
            if (software != null && software !== source.bitmap) software.recycle()
            source.release()
        }
    }

    /** A light frost softens the cover without losing its faces, lettering or detail. */
    private fun blur(bitmap: Bitmap) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        val scratch = IntArray(pixels.size)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(2) {
            boxBlur(pixels, scratch, width, height, horizontal = true, radius = 1)
            boxBlur(scratch, pixels, width, height, horizontal = false, radius = 1)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun boxBlur(
        source: IntArray,
        target: IntArray,
        width: Int,
        height: Int,
        horizontal: Boolean,
        radius: Int,
    ) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val step = if (horizontal) 1 else width
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            val start = if (horizontal) line * width else line
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val color = source[start + offset.coerceIn(0, length - 1) * step]
                alpha += color ushr 24
                red += (color ushr 16) and 0xFF
                green += (color ushr 8) and 0xFF
                blue += color and 0xFF
            }
            for (position in 0 until length) {
                target[start + position * step] = ((alpha / window) shl 24) or
                    ((red / window) shl 16) or ((green / window) shl 8) or (blue / window)
                val removed = source[start + (position - radius).coerceIn(0, length - 1) * step]
                val added = source[start + (position + radius + 1).coerceIn(0, length - 1) * step]
                alpha += (added ushr 24) - (removed ushr 24)
                red += ((added ushr 16) and 0xFF) - ((removed ushr 16) and 0xFF)
                green += ((added ushr 8) and 0xFF) - ((removed ushr 8) and 0xFF)
                blue += (added and 0xFF) - (removed and 0xFF)
            }
        }
    }
}
