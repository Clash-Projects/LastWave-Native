package com.lastwave.app.data.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.artwork.ArtworkRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves and pre-caches top-5 track covers and top-5 artist portraits before
 * the timed Stories sequence starts, plus prepares a cached blurred ImageBitmap
 * on Android versions below API 31.
 */
@Singleton
class WrappedArtworkPreparer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val artworkRepository: ArtworkRepository,
) {
    private val lookupSemaphore = Semaphore(5)
    private var cachedBlurKey: String? = null
    private var cachedBlurBitmap: ImageBitmap? = null

    suspend fun enrichSnapshotVisuals(snapshot: WrappedSnapshot): WrappedSnapshot = withContext(Dispatchers.IO) {
        val top5Tracks = snapshot.topTracks.take(5)
        val top5Artists = snapshot.topArtists.take(5)
        if (top5Tracks.isEmpty() && top5Artists.isEmpty()) return@withContext snapshot

        // Filled as each lookup finishes, so a timeout keeps every result found before it.
        val resolvedTrackUrls = java.util.concurrent.ConcurrentHashMap<String, String>(top5Tracks.size)
        val resolvedArtistUrls = java.util.concurrent.ConcurrentHashMap<String, String>(top5Artists.size)

        withTimeoutOrNull(20_000L) {
            coroutineScope {
                val trackJobs = top5Tracks.map { track ->
                    async {
                        // Apple Music -> Tidal -> Deezer -> Spotify -> YouTube Music, then the cover the player saved.
                        val url = lookupSemaphore.withPermit {
                            runCatching { artworkRepository.resolve(track.title, track.artist) }
                            val key = ArtworkNormalizer.cacheKey(track.title, track.artist)
                            artworkRepository.resolved.value[key]?.takeIf { isMusicServiceCover(it) }
                        } ?: track.artworkUrl?.takeIf { isMusicServiceCover(it) }
                        if (!url.isNullOrBlank()) resolvedTrackUrls[track.canonicalTrackKey] = url
                    }
                }
                val artistJobs = top5Artists.map { artist ->
                    async {
                        val url = lookupSemaphore.withPermit {
                            runCatching { artworkRepository.resolveArtist(artist.name) }
                                .getOrNull()
                                ?.takeIf { isMusicServiceCover(it) }
                        } ?: artist.portraitUrl?.takeIf { isMusicServiceCover(it) }
                        if (!url.isNullOrBlank()) resolvedArtistUrls[artist.canonicalArtistKey] = url
                    }
                }
                (trackJobs + artistJobs).awaitAll()
            }
        }

        val updatedTracks = snapshot.topTracks.map { track ->
            if (track.rank > 5) track else track.copy(
                // A lookup that ran out of time keeps the cover the player saved.
                artworkUrl = resolvedTrackUrls[track.canonicalTrackKey] ?: track.artworkUrl?.takeIf { isMusicServiceCover(it) },
            )
        }
        val updatedArtists = snapshot.topArtists.map { artist ->
            if (artist.rank > 5) artist else artist.copy(
                portraitUrl = resolvedArtistUrls[artist.canonicalArtistKey] ?: artist.portraitUrl?.takeIf { isMusicServiceCover(it) },
            )
        }

        val urlsToWarm = (resolvedTrackUrls.values + resolvedArtistUrls.values).distinct()
        if (urlsToWarm.isNotEmpty()) {
            withTimeoutOrNull(9_000L) {
                coroutineScope {
                    urlsToWarm.map { url ->
                        async {
                            runCatching {
                                context.imageLoader.execute(
                                    ImageRequest.Builder(context)
                                        .data(url)
                                        // Warms the disk cache; a small decode keeps ten covers from filling memory.
                                        .size(256)
                                        .allowHardware(false)
                                        .build(),
                                )
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        val enrichedTop5Tracks = updatedTracks.take(5)
        val enrichedTop5Artists = updatedArtists.take(5)
        val updatedAudit = snapshot.audit.copy(
            artworkResolvedTracks = enrichedTop5Tracks.count { !it.artworkUrl.isNullOrBlank() },
            artworkTotalTracks = enrichedTop5Tracks.size,
            portraitResolvedArtists = enrichedTop5Artists.count { !it.portraitUrl.isNullOrBlank() },
            portraitTotalArtists = enrichedTop5Artists.size,
        )
        snapshot.copy(
            topTracks = updatedTracks,
            topArtists = updatedArtists,
            audit = updatedAudit,
        )
    }

    /**
     * Prepares a downscaled, blurred software ImageBitmap of [artworkUrl] once
     * for pre-Android 12 (API < 31) Card 09 ambient backdrop fallback.
     */
    suspend fun prepareLegacyBlurBitmap(artworkUrl: String?): ImageBitmap? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || artworkUrl.isNullOrBlank()) return@withContext null
        if (cachedBlurKey == artworkUrl && cachedBlurBitmap != null) return@withContext cachedBlurBitmap
        val bitmap = withTimeoutOrNull(4_000L) {
            runCatching {
                val res = context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(artworkUrl)
                        .size(220)
                        .allowHardware(false)
                        .build(),
                )
                ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            }.getOrNull()
        } ?: return@withContext null
        // Match Card 09's ~55-60% fullscreen blur reduction on pre-API 31 devices.
        val blurred = runCatching { fastBoxBlur(bitmap, radius = 6) }.getOrNull()?.asImageBitmap()
        if (blurred != null) {
            cachedBlurKey = artworkUrl
            cachedBlurBitmap = blurred
        }
        blurred
    }
}

private fun fastBoxBlur(source: Bitmap, radius: Int): Bitmap {
    val w = source.width.coerceIn(16, 220)
    val h = source.height.coerceIn(16, 220)
    val scaled = if (source.width != w || source.height != h) {
        Bitmap.createScaledBitmap(source, w, h, true)
    } else {
        source.copy(Bitmap.Config.ARGB_8888, true)
    }
    val pixels = IntArray(w * h)
    scaled.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = IntArray(w * h)
    val r = radius.coerceIn(2, 20)
    val window = r * 2 + 1

    repeat(2) {
        // Horizontal pass
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                var a = 0; var red = 0; var g = 0; var b = 0
                for (dx in -r..r) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val c = pixels[rowOffset + sx]
                    a += (c ushr 24) and 0xFF
                    red += (c ushr 16) and 0xFF
                    g += (c ushr 8) and 0xFF
                    b += c and 0xFF
                }
                out[rowOffset + x] = ((a / window) shl 24) or ((red / window) shl 16) or ((g / window) shl 8) or (b / window)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            for (y in 0 until h) {
                var a = 0; var red = 0; var g = 0; var b = 0
                for (dy in -r..r) {
                    val sy = (y + dy).coerceIn(0, h - 1)
                    val c = out[sy * w + x]
                    a += (c ushr 24) and 0xFF
                    red += (c ushr 16) and 0xFF
                    g += (c ushr 8) and 0xFF
                    b += c and 0xFF
                }
                pixels[y * w + x] = ((a / window) shl 24) or ((red / window) shl 16) or ((g / window) shl 8) or (b / window)
            }
        }
    }
    val mutable = if (scaled.isMutable && scaled.config == Bitmap.Config.ARGB_8888) {
        scaled
    } else {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }
    mutable.setPixels(pixels, 0, w, 0, 0, w, h)
    return mutable
}

private val SCROBBLER_IMAGE_HOSTS = listOf("last.fm", "lastfm", "libre.fm", "listenbrainz", "coverartarchive.org")

/** True for a real cover from a music service; scrobbler-hosted images never count as covers. */
internal fun isMusicServiceCover(url: String?): Boolean =
    ArtworkNormalizer.isRealImage(url) &&
        SCROBBLER_IMAGE_HOSTS.none { url!!.substringAfter("://").substringBefore('/').lowercase().contains(it) }
