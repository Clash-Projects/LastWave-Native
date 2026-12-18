package com.lastwave.app.data.generate

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GenresRepository"
private const val ARTIST_LIMIT = 50
private val DEFAULT_GENRES =
    listOf("rock", "indie", "pop", "electronic", "hip-hop", "synthwave", "alternative", "rnb")

@Immutable
data class GenreStat(val name: String, val count: Long, val percentOfTop: Float)

/**
 * Genre rankings: the listener's top artists weighted by plays, each with its
 * iTunes genre. Genre Detail's songs and "Discover More" come only from
 * YouTube Music.
 */
@Singleton
class GenresRepository @Inject constructor(
    private val generateRepository: GenerateRepository,
    private val tasteProfileProvider: TasteProfileProvider,
    private val localStatsRepository: LocalStatsRepository,
    private val innerTube: InnerTubeMusicApi,
    private val iTunes: ITunesSearchClient,
    @ApplicationContext private val context: Context,
) {
    private val statsCache = ConcurrentHashMap<String, Pair<List<GenreStat>, Long>>()
    private val inFlightStats = ConcurrentHashMap<String, CompletableDeferred<List<GenreStat>>>()
    private val inFlightMutex = Mutex()
    // Kept on the phone so each artist is looked up only once.
    private val artistGenres by lazy { context.getSharedPreferences("artist_genres", Context.MODE_PRIVATE) }
    private val detailTracksCache = ConcurrentHashMap<String, Pair<List<GeneratedTrack>, Long>>()
    
    /** Cached genre rankings for [period] if fresh within the 5-minute TTL. */
    fun peekCachedGenreStats(period: String): List<GenreStat>? =
        statsCache[period]?.takeIf { System.currentTimeMillis() - it.second < 300_000L && it.first.isNotEmpty() }?.first

    /** Returns an immutable snapshot of artist -> genre already saved by Statistics genre lookups. */
    fun snapshotArtistGenres(): Map<String, String> = artistGenres.all.mapValues { it.value.toString() }

    private fun savedGenre(artist: String): String? = artistGenres.getString(artist.trim().lowercase(), null)

    private fun saveGenre(artist: String, genre: String) =
        artistGenres.edit().putString(artist.trim().lowercase(), genre.trim().lowercase()).apply()

    private fun periodCutoffMillis(period: String): Long? = when (period) {
        "7day" -> System.currentTimeMillis() - 7L * 86_400_000L
        "1month" -> System.currentTimeMillis() - 30L * 86_400_000L
        "12month" -> System.currentTimeMillis() - 365L * 86_400_000L
        else -> null
    }

    private suspend fun localPeriodArtists(period: String): List<HomeArtistItem> {
        val cutoff = periodCutoffMillis(period)
        if (cutoff == null) {
            val local = runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
                ?: return emptyList()
            return local.topArtists.filter { it.name.isNotBlank() && it.playCount > 0L }.take(ARTIST_LIMIT)
        }
        val periodTracks = runCatching { localStatsRepository.loadPeriodTracks(cutoff, limit = Int.MAX_VALUE) }.getOrNull().orEmpty()
        if (periodTracks.isNotEmpty()) {
            val counts = HashMap<String, Pair<String, Long>>()
            for (track in periodTracks) {
                val artist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                if (artist.isBlank()) continue
                val key = artist.lowercase()
                val prev = counts[key]
                counts[key] = (prev?.first ?: artist) to ((prev?.second ?: 0L) + track.playCount.toLong())
            }
            if (counts.isNotEmpty()) {
                return counts.values.map { HomeArtistItem(it.first, it.second) }
                    .sortedByDescending { it.playCount }
                    .take(ARTIST_LIMIT)
            }
        }
        val local = runCatching { localStatsRepository.loadFast() }.getOrNull() ?: return emptyList()
        val counts = HashMap<String, Pair<String, Long>>()
        for (event in local.history) {
            if (event.listenedAtMillis < cutoff) continue
            val artist = ArtistHelper.primaryArtist(event.artist).ifBlank { event.artist }.trim()
            if (artist.isBlank()) continue
            val key = artist.lowercase()
            val prev = counts[key]
            counts[key] = (prev?.first ?: artist) to ((prev?.second ?: 0L) + 1L)
        }
        if (counts.isEmpty()) {
            for (track in local.topTracks) {
                val ts = track.timestampMillis ?: continue
                if (ts < cutoff) continue
                val artist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                if (artist.isBlank()) continue
                val key = artist.lowercase()
                val prev = counts[key]
                counts[key] = (prev?.first ?: artist) to ((prev?.second ?: 0L) + track.playCount.coerceAtLeast(1).toLong())
            }
        }
        return counts.values
            .map { (name, count) -> HomeArtistItem(name, count) }
            .sortedByDescending { it.playCount }
            .take(ARTIST_LIMIT)
    }

    /** Periods use plays saved on this phone; missing period history stays empty.
     *  Overall falls back to taste and defaults. */
    suspend fun fetchGenreStats(period: String): List<GenreStat> = withContext(Dispatchers.Default) {
        val key = period
        val now = System.currentTimeMillis()
        statsCache[key]?.takeIf { now - it.second < 300_000L }?.let { return@withContext it.first }
        var created = false
        val deferred = inFlightMutex.withLock {
            inFlightStats[key] ?: CompletableDeferred<List<GenreStat>>().also {
                inFlightStats[key] = it
                created = true
            }
        }
        if (!created) return@withContext deferred.await()
        try {
            val stats = deriveGenreStats(period)
            if (stats.isNotEmpty()) {
                val finishedAt = System.currentTimeMillis()
                statsCache.entries.removeAll { finishedAt - it.value.second >= 300_000L }
                statsCache[key] = stats to finishedAt
            }
            deferred.complete(stats)
            stats
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightStats.remove(key, deferred)
        }
    }

    private suspend fun deriveGenreStats(period: String): List<GenreStat> {
        val overall = period == "overall"
        return try {
            val rankedArtists = localPeriodArtists(period).map { it.name to it.playCount }
            currentCoroutineContext().ensureActive()

            val profileArtists = if (overall && rankedArtists.isEmpty()) {
                val profile = runCatching { tasteProfileProvider.get() }.getOrNull()
                currentCoroutineContext().ensureActive()
                (profile?.topArtistsRaw.orEmpty() + profile?.ytMusicFeedRaw.orEmpty().map { it.artist })
                    .filter(String::isNotBlank)
                    .distinctBy { it.trim().lowercase() }
                    .mapIndexed { index, artist -> artist to (ARTIST_LIMIT.toLong() - index).coerceAtLeast(1L) }
            } else emptyList()

            val combinedArtists = (rankedArtists + profileArtists)
                .distinctBy { it.first.trim().lowercase() }
                .take(ARTIST_LIMIT)
            val weighted = mutableMapOf<String, Long>()
            // Few at a time: iTunes refuses bursts. Artists it skips are asked for again on a later load.
            val gate = Semaphore(4)
            withTimeoutOrNull(15_000L) {
                combinedArtists.filter { savedGenre(it.first) == null }.map { (artist, _) ->
                    async { gate.withPermit { iTunes.artistGenre(artist)?.let { saveGenre(artist, it) } } }
                }.awaitAll()
            }

            for ((artist, playcount) in combinedArtists) {
                val genre = savedGenre(artist) ?: continue
                weighted[genre] = (weighted[genre] ?: 0L) + playcount
            }
            val sorted = weighted.entries.sortedByDescending { it.value }.take(15).map { it.key to it.value }
            if (sorted.isNotEmpty() || !overall) {
                normalizeStats(sorted)
            } else {
                DEFAULT_GENRES
                    .mapIndexed { idx, tag -> tag to (18L - idx).coerceAtLeast(1L) }
                    .let(::normalizeStats)
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.d(TAG, "genre derivation failed for $period", e)
            if (overall) emptyList() else throw e
        }
    }

    private fun normalizeStats(tags: List<Pair<String, Long>>): List<GenreStat> {
        if (tags.isEmpty()) return emptyList()
        val top = tags.maxOf { it.second }.coerceAtLeast(1)
        return tags.map { (name, count) -> GenreStat(name, count, (count.toFloat() / top.toFloat())) }
    }

    private suspend fun searchYouTubeGenreTracks(genre: String, limit: Int): List<GeneratedTrack> =
        runCatching {
            innerTube.searchSongs("$genre music", limit, prefetchStreams = false).map {
                GeneratedTrack(
                    name = it.title,
                    artist = it.artist,
                    artworkUrl = it.artworkUrl,
                    url = "https://music.youtube.com/watch?v=${it.videoId}",
                    album = it.album,
                )
            }
        }.getOrDefault(emptyList())

    /** Songs for [genre] from YouTube Music. */
    suspend fun fetchGenreTracks(genre: String, page: Int): List<GeneratedTrack> = withContext(Dispatchers.Default) {
        val cacheKey = "${genre.trim().lowercase()}|$page"
        val now = System.currentTimeMillis()
        detailTracksCache[cacheKey]?.takeIf { now - it.second < 180_000L }?.let { return@withContext it.first }
        val query = if (page == 1) genre else "$genre top hits $page"
        val tracks = rankByTaste(searchYouTubeGenreTracks(query, 30), tasteProfile())
        if (tracks.isNotEmpty()) detailTracksCache[cacheKey] = tracks to now
        tracks
    }

    /** Fresh songs for [genre]: a YouTube Music search plus the radio of one random hit. */
    suspend fun discoverMore(genre: String): List<GeneratedTrack> = withContext(Dispatchers.Default) {
        val found = searchYouTubeGenreTracks("$genre discovery", 28)
        val radio = found.randomOrNull()?.let {
            generateRepository.fetchSimilarTracks(it.name, it.artist, 30, it.youtubeVideoIdOrNull())
        }.orEmpty()
        val profile = tasteProfile()
        val heard = profile?.topTrackKeys.orEmpty() + profile?.recentTrackKeys.orEmpty()
        val pool = (found + radio).shuffled()
        rankByTaste(pool.filterNot { it.key in heard }.ifEmpty { pool }, profile).take(35)
    }

    private suspend fun tasteProfile(): TasteProfile? {
        val profile = runCatching { tasteProfileProvider.get() }.getOrNull()
        currentCoroutineContext().ensureActive()
        return profile
    }

    /** Drops excluded songs and repeats, then puts artists the listener already plays first. */
    private suspend fun rankByTaste(tracks: List<GeneratedTrack>, profile: TasteProfile?): List<GeneratedTrack> =
        generateRepository.filterRecommendationExclusions(tracks)
            .distinctBy { it.key }
            .sortedByDescending { profile?.artistAffinity?.get(it.artist.trim().lowercase()) ?: 0.0 }
}
