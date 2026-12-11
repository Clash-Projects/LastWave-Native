package com.lastwave.app.playback.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Serves only artwork registered by the app, never a caller-supplied path or URL. */
class AndroidAutoArtworkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = sourceFor(uri)?.let { "image/jpeg" }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Artwork is read only")
        val source = sourceFor(uri) ?: throw FileNotFoundException("Artwork is no longer available")
        val appContext = context?.applicationContext ?: throw FileNotFoundException("Artwork is unavailable")
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            workers.execute {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { output ->
                    try {
                        val bytes = encoded.get(source) ?: runBlocking {
                            withTimeout(10_000L) {
                                val result = appContext.imageLoader.execute(
                                    ImageRequest.Builder(appContext)
                                        .data(source)
                                        .size(MAX_SIZE)
                                        .allowHardware(false)
                                        .build(),
                                ) as? SuccessResult ?: return@withTimeout null
                                val drawable = result.drawable
                                val (width, height) = artworkSize(drawable.intrinsicWidth, drawable.intrinsicHeight)
                                ByteArrayOutputStream().use { buffer ->
                                    drawable.toBitmap(width, height, Bitmap.Config.ARGB_8888)
                                        .compress(Bitmap.CompressFormat.JPEG, 88, buffer)
                                    buffer.toByteArray().also { encoded.put(source, it) }
                                }
                            }
                        }
                        if (bytes != null) output.write(bytes)
                    } catch (_: Exception) {
                        // Closing the pipe lets the host use its missing-art fallback.
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            pipe.forEach { it.close() }
            throw FileNotFoundException("Artwork is busy; try again")
        }
        return pipe[0]
    }

    private fun sourceFor(uri: Uri): String? {
        val appContext = context ?: return null
        if (uri.scheme != "content" || uri.authority != authority(appContext) || uri.pathSegments.size != 1) return null
        return synchronized(sources) { sources[uri.lastPathSegment] }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read only")

    companion object {
        private const val MAX_SIZE = 512
        private val sources = object : LinkedHashMap<String, String>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 512
        }
        private val encoded = object : LruCache<String, ByteArray>(4 * 1024 * 1024) {
            override fun sizeOf(key: String, value: ByteArray): Int = value.size
        }
        // Threads are created only on an actual host read and expire while idle.
        private val workers by lazy {
            ThreadPoolExecutor(2, 2, 30L, TimeUnit.SECONDS, ArrayBlockingQueue(16)) { task ->
                Thread(task, "AutoArtwork").apply { isDaemon = true }
            }.apply { allowCoreThreadTimeOut(true) }
        }

        private fun authority(context: Context) = "${context.packageName}.auto.artwork"

        fun uriFor(context: Context, source: String?): Uri? {
            val clean = source?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val parsed = Uri.parse(clean)
            if (parsed.scheme !in setOf("https", "http", "content", "file", "android.resource")) return null
            if (parsed.scheme == "content" && parsed.authority == authority(context)) return parsed
            val token = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            synchronized(sources) { sources[token] = clean }
            return Uri.Builder().scheme("content").authority(authority(context)).appendPath(token).build()
        }

        internal fun artworkSize(width: Int, height: Int): Pair<Int, Int> {
            val safeWidth = width.takeIf { it > 0 } ?: MAX_SIZE
            val safeHeight = height.takeIf { it > 0 } ?: MAX_SIZE
            val scale = minOf(1f, MAX_SIZE.toFloat() / maxOf(safeWidth, safeHeight))
            return (safeWidth * scale).toInt().coerceAtLeast(1) to (safeHeight * scale).toInt().coerceAtLeast(1)
        }
    }
}
