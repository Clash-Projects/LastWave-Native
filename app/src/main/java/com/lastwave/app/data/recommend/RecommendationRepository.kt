package com.lastwave.app.data.recommend

import android.util.Log
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YtRadioResult
import com.lastwave.app.data.repository.RelatedGraphRepository
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.spotify.SpotifyRecommendationApi
import com.lastwave.app.data.spotify.SpotifyWebSearchResponse.TracksContainer.TrackItem
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Songs like a given one, from YouTube Music or, when chosen and connected, from Spotify. */
@Singleton
class RecommendationRepository @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val relatedGraph: RelatedGraphRepository,
    private val spotifyRecommendations: SpotifyRecommendationApi,
    private val settingsPreferences: SettingsPreferences,
    private val spotifyPreferences: SpotifyPreferences,
    private val scope: CoroutineScope,
) {
    /** Spotify's picks for one song, each still being looked up on YouTube Music. */
    private class Station(val startedAtMs: Long, val matches: Deferred<List<Deferred<YouTubeMusicTrack?>>>)

    private val stations = ConcurrentHashMap<String, Station>()

    // Picks are per Spotify account: a different session must never be served the previous one's station.
    @Volatile private var stationsAccount: Int? = null

    /** Spotify's picks that were ready within [maxWaitMs], filled up to [limit] from YouTube Music within [totalWaitMs]. */
    suspend fun relatedFor(
        seedVideoId: String?,
        title: String,
        artist: String,
        limit: Int = 20,
        durationSeconds: Int? = null,
        maxWaitMs: Long = SPOTIFY_WAIT_MS,
        totalWaitMs: Long = maxWaitMs + FALLBACK_WAIT_MS,
    ): List<YouTubeMusicTrack> {
        var spotify: List<YouTubeMusicTrack> = emptyList()
        val filled = withTimeoutOrNull(totalWaitMs) {
            spotify = spotifyTracks(seedVideoId, title, artist, durationSeconds, minOf(maxWaitMs, totalWaitMs)).take(limit)
            if (spotify.size >= limit || seedVideoId.isNullOrBlank()) return@withTimeoutOrNull spotify
            val youtube = orNull { relatedGraph.relatedFor(seedVideoId, limit) }.orEmpty()
            (spotify + youtube).distinctBy { it.videoId }.take(limit)
        }
        return filled ?: spotify
    }

    /** The player's radio: Spotify's picks when there are any, else YouTube Music's own radio. */
    suspend fun radioFor(seedVideoId: String, title: String, artist: String, durationMs: Long?): YtRadioResult {
        val spotify = spotifyTracks(seedVideoId, title, artist, durationMs?.let { (it / 1000L).toInt() }, SPOTIFY_WAIT_MS)
        return if (spotify.isNotEmpty()) YtRadioResult(spotify) else innerTube.fetchRadio(seedVideoId)
    }

    suspend fun isSpotifyActive(): Boolean =
        // The TV app has no Spotify; a restored phone backup may still hold a session.
        !com.lastwave.app.BuildConfig.ANDROID_TV &&
            settingsPreferences.settings.first().recommendationSource == RecommendationSource.SPOTIFY &&
            spotifyPreferences.isConnected.first()

    private suspend fun spotifyTracks(
        seedVideoId: String?,
        title: String,
        artist: String,
        durationSeconds: Int?,
        maxWaitMs: Long,
    ): List<YouTubeMusicTrack> {
        if (!isSpotifyActive()) return emptyList()
        val account = spotifyPreferences.getSpdc().orEmpty().hashCode()
        if (stationsAccount != account) {
            stations.clear()
            stationsAccount = account
        }
        val key = "${title.trim().lowercase()}|${artist.trim().lowercase()}"
        if (stations.size >= MAX_STATIONS) stations.clear()
        // Runs in the app scope: a screen that stops waiting must not throw the work away.
        val station = stations.compute(key) { _, saved ->
            saved?.takeIf { System.currentTimeMillis() - it.startedAtMs < STATION_TTL_MS }
                ?: Station(System.currentTimeMillis(), scope.async { loadStation(title, artist, durationSeconds) })
        }!!
        val finished = withTimeoutOrNull(maxWaitMs) { station.matches.await().awaitAll() } != null
        if (!station.matches.isCompleted) return emptyList()
        val matches = station.matches.await()
        val tracks = matches.filter { it.isCompleted }.mapNotNull { it.await() }
            .distinctBy { it.videoId }
            .filter { it.videoId != seedVideoId }
        Log.i(TAG, "Spotify -> ${tracks.size}/${matches.size} tracks ready from YouTube Music")
        if (finished && tracks.isEmpty()) stations.remove(key, station)
        return tracks
    }

    private suspend fun loadStation(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): List<Deferred<YouTubeMusicTrack?>> {
        val picks = orNull {
            spotifyRecommendations.recommendationsFor(title, artist, durationSeconds?.times(1000L), STATION_SIZE)
        }.orEmpty()
        val permits = Semaphore(MAX_CONCURRENT_MATCHES)
        return picks.take(STATION_SIZE).map { pick ->
            scope.async { permits.withPermit { orNull { findOnYouTube(pick) } } }
        }
    }

    private suspend fun findOnYouTube(pick: TrackItem): YouTubeMusicTrack? {
        val name = pick.name?.takeIf { it.isNotBlank() } ?: return null
        val artists = pick.artists.mapNotNull { it.name?.takeIf(String::isNotBlank) }
        val credit = if (artists.size > 1 && !FEAT_REGEX.containsMatchIn(name)) {
            "${artists.first()} feat. ${artists.drop(1).joinToString(", ")}"
        } else {
            artists.firstOrNull().orEmpty()
        }
        return innerTube.findBestMatchOrNull(
            name,
            credit,
            prefetchStreams = false,
            expectedDurationMs = pick.duration_ms ?: pick.durationMs,
        )
    }

    private suspend fun <T> orNull(block: suspend () -> T?): T? = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Log.w(TAG, "Spotify pick unavailable: ${error.message}")
        null
    }

    private companion object {
        const val TAG = "RecommendationRepository"
        const val SPOTIFY_WAIT_MS = 10_000L
        const val FALLBACK_WAIT_MS = 2_000L
        const val STATION_TTL_MS = 60 * 60 * 1000L
        const val STATION_SIZE = 30
        const val MAX_STATIONS = 100
        const val MAX_CONCURRENT_MATCHES = 4
        val FEAT_REGEX = Regex("""\b(feat|ft|featuring)\b""", RegexOption.IGNORE_CASE)
    }
}
