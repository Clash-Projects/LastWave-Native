package com.lastwave.app.data.wrapped

import android.content.Context
import coil.ImageLoader
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val DEFAULT_TMDB_IMAGE_BASE = "https://image.tmdb.org/t/p/"

/**
 * Resolves and caches ONLY the matched fictional character's TMDB imagery using Coil,
 * preferring portrait-compatible profile photos before stills and backdrops, with bounded timeout.
 */
@Singleton
class WrappedCharacterArtworkResolver @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var imageLoaderOverride: ImageLoader? = null

    internal constructor(context: Context, imageLoader: ImageLoader) : this(context) {
        this.imageLoaderOverride = imageLoader
    }
    suspend fun resolveAndWarm(
        character: WrappedCharacterProfile?,
        tmdbImageBaseUrl: String = DEFAULT_TMDB_IMAGE_BASE,
        seedKey: String = "",
        timeoutMs: Long = 3_500L,
    ): WrappedCharacterArtworkResult = withContext(Dispatchers.IO) {
        if (character == null) {
            return@withContext WrappedCharacterArtworkResult(fallbackReason = "NoMatchedCharacter")
        }
        val candidates = buildOrderedCandidates(character.artwork, tmdbImageBaseUrl, seedKey)
        if (candidates.isEmpty()) {
            return@withContext WrappedCharacterArtworkResult(fallbackReason = "NoVerifiedTmdbImagePaths")
        }

        val result = withTimeoutOrNull(timeoutMs) {
            for ((sourceKind, url) in candidates) {
                val exec = runCatching {
                    (imageLoaderOverride ?: context.imageLoader).execute(
                        ImageRequest.Builder(context)
                            .data(url)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .allowHardware(false)
                            .build(),
                    )
                }.getOrNull()
                if (exec is SuccessResult) {
                    val isCacheHit = exec.dataSource != coil.decode.DataSource.NETWORK
                    return@withTimeoutOrNull WrappedCharacterArtworkResult(
                        selectedUrl = url,
                        sourceKind = sourceKind,
                        cacheHit = isCacheHit,
                        fallbackReason = null,
                    )
                }
            }
            null
        }

        result ?: WrappedCharacterArtworkResult(
            selectedUrl = null,
            sourceKind = "NONE",
            cacheHit = false,
            fallbackReason = "ImageFetchTimedOutOrFailed",
        )
    }

    companion object {
        fun buildOrderedCandidates(
            artwork: CharacterArtwork,
            tmdbImageBaseUrl: String = DEFAULT_TMDB_IMAGE_BASE,
            seedKey: String = "",
        ): List<Pair<String, String>> {
            val base = tmdbImageBaseUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
                .ifBlank { DEFAULT_TMDB_IMAGE_BASE }
            val ordered = ArrayList<Pair<String, String>>()

            fun pickOrdered(paths: List<String>, size: String, kind: String) {
                val clean = paths.filter(WrappedCharacterCatalogRepository::isValidArtworkRef)
                if (clean.isEmpty()) return
                val startIdx = if (seedKey.isBlank()) 0 else (seedKey.hashCode() and 0x7fffffff) % clean.size
                for (offset in clean.indices) {
                    val ref = clean[(startIdx + offset) % clean.size]
                    val url = if (ref.startsWith("https://")) ref else "$base$size$ref"
                    ordered += kind to url
                }
            }

            // Prefer portrait profile imagery first for Card 10's vertical portrait mask, then stills & backdrops.
            pickOrdered(artwork.profilePaths, "w780", "TMDB_PROFILE")
            pickOrdered(artwork.stillPaths, "w780", "TMDB_STILL")
            pickOrdered(artwork.backdropPaths, "w1280", "TMDB_BACKDROP")
            return ordered.distinctBy { it.second.lowercase(Locale.ROOT) }
        }
    }
}
