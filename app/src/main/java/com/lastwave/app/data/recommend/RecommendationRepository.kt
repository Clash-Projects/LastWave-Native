package com.lastwave.app.data.recommend

import android.util.Log
import com.lastwave.app.data.generate.GenerateJson
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.local.db.RecommendationExclusionDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.repository.RelatedGraphRepository
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.spotify.SpotifyRecommendationApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecommendationRepository @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val relatedGraph: RelatedGraphRepository,
    private val spotifyRecommendations: SpotifyRecommendationApi,
    private val settingsPreferences: SettingsPreferences,
    private val spotifyPreferences: SpotifyPreferences,
    private val lastFmApi: LastFmApiService,
    private val sessionPreferences: SessionPreferences,
    private val exclusionDao: RecommendationExclusionDao,
    private val songPlayStatsDao: SongPlayStatsDao,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun relatedFor(
        seedVideoId: String?,
        title: String,
        artist: String,
        limit: Int = 20,
        durationSeconds: Int? = null,
    ): List<YouTubeMusicTrack> {
        val source = settingsPreferences.settings.first().recommendationSource
        if (source == RecommendationSource.HYBRID) {
            return hybridTracks(seedVideoId, title, artist, durationSeconds, limit)
        }
        if (source == RecommendationSource.SPOTIFY && spotifyPreferences.isConnected.first()) {
            val matched = spotifyTracks(title, artist, durationSeconds, limit)
            if (matched.size >= 3) return matched
            if (matched.size in 1..2 && !seedVideoId.isNullOrBlank()) {
                val needed = (limit - matched.size).coerceAtLeast(0)
                val fallback = if (needed > 0) {
                    relatedGraph.relatedFor(seedVideoId, limit = needed, prefetchStreams = false)
                } else {
                    emptyList()
                }
                val existingIds = matched.mapTo(mutableSetOf()) { it.videoId }
                return matched + fallback.filter { existingIds.add(it.videoId) }
            }
            if (matched.isNotEmpty()) return matched
        }
        return seedVideoId?.takeIf { it.isNotBlank() }
            ?.let { relatedGraph.relatedFor(it, limit, prefetchStreams = false) }
            .orEmpty()
    }

    suspend fun isSpotifyActive(): Boolean =
        settingsPreferences.settings.first().recommendationSource == RecommendationSource.SPOTIFY &&
            spotifyPreferences.isConnected.first()

    suspend fun isHybridActive(): Boolean =
        settingsPreferences.settings.first().recommendationSource == RecommendationSource.HYBRID

    suspend fun usesCustomRecommendationPipeline(): Boolean =
        isSpotifyActive() || isHybridActive()

    private suspend fun hybridTracks(
        seedVideoId: String?,
        title: String,
        artist: String,
        durationSeconds: Int?,
        limit: Int,
    ): List<YouTubeMusicTrack> = coroutineScope {
        val spotifyConnected = runCatching { spotifyPreferences.isConnected.first() }.getOrDefault(false)
        val spotifyDef = async {
            if (spotifyConnected) {
                spotifyTracks(title, artist, durationSeconds, limit)
            } else {
                emptyList()
            }
        }
        val ytmDef = async {
            if (!seedVideoId.isNullOrBlank()) {
                try {
                    relatedGraph.relatedFor(seedVideoId, limit = limit, prefetchStreams = false)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Log.w(TAG, "YouTube Music related graph unavailable in hybrid mode: ${error.message}")
                    emptyList()
                }
            } else {
                emptyList()
            }
        }
        val lastFmDef = async {
            lastFmSimilarTracks(title, artist, limit)
        }
        val exclusionsDef = async {
            runCatching { exclusionDao.getAll() }.getOrDefault(emptyList())
        }
        val statsDef = async {
            runCatching { songPlayStatsDao.getAll() }.getOrDefault(emptyList())
        }

        val spotifyList = spotifyDef.await()
        val ytmList = ytmDef.await()
        val lastFmList = lastFmDef.await()
        val exclusions = HybridRecommendationRanker.exclusionKeysFrom(exclusionsDef.await())
        val signals = HybridRecommendationRanker.signalsFromStats(statsDef.await())

        val candidates = buildList(spotifyList.size + ytmList.size + lastFmList.size) {
            spotifyList.forEachIndexed { idx, track ->
                add(HybridCandidate(track = track, source = HybridCandidateSource.SPOTIFY, sourceRank = idx))
            }
            ytmList.forEachIndexed { idx, track ->
                add(HybridCandidate(track = track, source = HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = idx))
            }
            lastFmList.forEachIndexed { idx, (track, match) ->
                add(
                    HybridCandidate(
                        track = track,
                        source = HybridCandidateSource.LASTFM,
                        sourceRank = idx,
                        sourceMatchScore = match,
                    ),
                )
            }
        }

        val ranked = HybridRecommendationRanker.rank(
            candidates = candidates,
            excludedKeys = exclusions,
            localSignals = signals,
            limit = limit,
        )
        Log.i(
            TAG,
            "Hybrid -> spotify=${spotifyList.size}, ytm=${ytmList.size}, lastfm=${lastFmList.size} -> ranked=${ranked.size}",
        )
        ranked
    }

    private suspend fun lastFmSimilarTracks(
        title: String,
        artist: String,
        limit: Int,
    ): List<Pair<YouTubeMusicTrack, Double?>> = try {
        val apiKey = sessionPreferences.awaitLoadedSession().apiKey
        if (apiKey.isBlank() || title.isBlank() || artist.isBlank()) {
            emptyList()
        } else {
            val response = withTimeout(LASTFM_TIMEOUT_MS) {
                lastFmApi.get(
                    mapOf(
                        "method" to "track.getsimilar",
                        "track" to title,
                        "artist" to artist,
                        "limit" to limit.coerceIn(1, MAX_LASTFM_CANDIDATES).toString(),
                        "api_key" to apiKey,
                        "format" to "json",
                    ),
                )
            }
            val body = response.body()?.string()
            if (!response.isSuccessful || body.isNullOrBlank()) {
                emptyList()
            } else {
                val parsed = json.parseToJsonElement(body).jsonObject
                if (parsed["error"] != null) {
                    emptyList()
                } else {
                    val raw = GenerateJson.normalise(parsed["similartracks"]?.jsonObject?.get("track"))
                        .take(MAX_LASTFM_MATCHES_PER_CALL)
                    coroutineScope {
                        val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
                        raw.map { candidate ->
                            async {
                                semaphore.withPermit {
                                    innerTube.findBestMatchOrNull(
                                        candidate.name,
                                        candidate.artist,
                                        prefetchStreams = false,
                                    )?.let { it to candidate.match }
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }.distinctBy { it.first.videoId }
                }
            }
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Log.w(TAG, "Last.fm similar tracks unavailable in hybrid mode: ${error.message}")
        emptyList()
    }

    private suspend fun spotifyTracks(
        title: String,
        artist: String,
        durationSeconds: Int?,
        limit: Int,
    ): List<YouTubeMusicTrack> = try {
        val candidates = spotifyRecommendations.recommendationsFor(
            title = title,
            artist = artist,
            durationMs = durationSeconds?.toLong()?.times(1000L),
            limit = limit,
        )
        val matched = coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
            candidates.take(MAX_MATCHES_PER_CALL).map { candidate ->
                async {
                    val name = candidate.name?.takeIf { it.isNotBlank() } ?: return@async null
                    val primaryArtist = candidate.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: ""
                    val additionalArtists = candidate.artists.drop(1).mapNotNull { it.name?.takeIf(String::isNotBlank) }
                    val artists = if (additionalArtists.isNotEmpty() && !FEAT_REGEX.containsMatchIn(name)) {
                        if (primaryArtist.isNotBlank()) "$primaryArtist feat. ${additionalArtists.joinToString(", ")}" else additionalArtists.joinToString(", ")
                    } else {
                        primaryArtist.ifBlank {
                            candidate.artists.mapNotNull { it.name?.takeIf(String::isNotBlank) }.joinToString(", ")
                        }
                    }
                    val expectedDurationMs = candidate.duration_ms ?: candidate.durationMs
                    semaphore.withPermit {
                        innerTube.findBestMatchOrNull(
                            name,
                            artists,
                            prefetchStreams = false,
                            expectedDurationMs = expectedDurationMs,
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }.distinctBy { it.videoId }
        Log.i(TAG, "Spotify -> ${matched.size}/${candidates.size} tracks matched on YouTube Music")
        matched
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Log.w(TAG, "Spotify seeds unavailable, keeping YouTube Music: ${error.message}")
        emptyList()
    }

    private companion object {
        const val TAG = "RecommendationRepository"
        const val MAX_CONCURRENT_MATCHES = 4
        const val MAX_MATCHES_PER_CALL = 24
        const val MAX_LASTFM_CANDIDATES = 20
        const val MAX_LASTFM_MATCHES_PER_CALL = 12
        const val LASTFM_TIMEOUT_MS = 8_000L
        val FEAT_REGEX = Regex("""\b(feat|ft|featuring)\b""", RegexOption.IGNORE_CASE)
    }
}
