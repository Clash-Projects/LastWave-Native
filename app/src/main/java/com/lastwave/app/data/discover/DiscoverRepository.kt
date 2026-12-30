package com.lastwave.app.data.discover

import android.content.Context
import android.util.Log
import com.lastwave.app.data.generate.GenerateRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.TasteProfile
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.util.normalizedDiscoveryKey
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.ArrayDeque
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

private const val TAG = "DiscoverRepository"
private const val MAX_REFILL_ATTEMPTS = 2
private const val MAX_EXPLORATION_SEEDS = 120
private const val MAX_TRACK_SEEDS = 6
private const val DISCOVER_ARTIST_CAP = 1
private const val MAX_SHOWN_KEYS = 3_000
private const val SAVED_TRACK_SCORE_PENALTY = 22.0

private val CURATED_GENRE_SEEDS = listOf(
    "indie", "electronic", "synthwave", "rock", "alternative", "pop",
    "hip-hop", "r&b", "chillwave", "dream pop", "shoegaze", "ambient", "jazz"
)

private data class TasteSeed(val track: GeneratedTrack, val weight: Int)
private data class SourceBatch(val tracks: List<GeneratedTrack>, val weight: Int, val source: String)
private data class RankedCandidate(
    var track: GeneratedTrack,
    var strongestWeight: Int,
    val sources: MutableSet<String> = mutableSetOf(),
)

@Singleton
class DiscoverRepository @Inject constructor(
    private val generateRepository: GenerateRepository,
    private val tasteProfileProvider: TasteProfileProvider,
    private val innerTube: InnerTubeMusicApi,
    private val ytAuth: YtMusicAuthManager,
    private val recommendationRepository: RecommendationRepository,
    private val listeningHistoryDao: ListeningHistoryDao,
    private val songPlayStatsDao: SongPlayStatsDao,
    private val downloadedTrackDao: DownloadedTrackDao,
    private val playlistRepository: PlaylistRepository,
    @ApplicationContext context: Context,
) {
    private fun YouTubeMusicTrack.toGeneratedTrack() = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = artworkUrl,
        url = "https://music.youtube.com/watch?v=$videoId",
        album = album,
        isExplicit = isExplicit,
    )

    private val mutex = Mutex()
    private var queue: MutableList<GeneratedTrack> = mutableListOf()
    private val discoveryPreferences by lazy { context.getSharedPreferences("discovery_history", Context.MODE_PRIVATE) }
    private val shownHistoryLock = Any()
    @Volatile private var shownKeysLoaded = false
    @Volatile private var shownKeys: Set<String> = emptySet()

    init {
        CoroutineScope(Dispatchers.IO).launch {
            ensureShownKeysLoaded()
        }
    }

    private fun ensureShownKeysLoaded(): Set<String> {
        if (shownKeysLoaded) return shownKeys
        return synchronized(shownHistoryLock) {
            if (shownKeysLoaded) return@synchronized shownKeys
            val persisted = runCatching {
                discoveryPreferences.getString("shown_keys", "").orEmpty()
                    .lineSequence()
                    .filter(String::isNotBlank)
                    .take(MAX_SHOWN_KEYS)
                    .toSet()
            }.getOrDefault(emptySet())
            shownKeys = persisted
            shownKeysLoaded = true
            persisted
        }
    }
    private val explorationSeeds = ArrayDeque<GeneratedTrack>()
    private val _feed = MutableStateFlow<List<GeneratedTrack>>(emptyList())
    val feed: StateFlow<List<GeneratedTrack>> = _feed.asStateFlow()

    fun getCachedFeed(): List<GeneratedTrack> = _feed.value

    fun shownRecommendationKeys(): Set<String> = ensureShownKeysLoaded()

    suspend fun rememberShownRecommendations(tracks: List<GeneratedTrack>) = rememberShown(tracks)

    suspend fun allowedCachedFeed(): List<GeneratedTrack> = mutex.withLock {
        val allowed = generateRepository.filterRecommendationExclusions(_feed.value)
        if (allowed.size != _feed.value.size) _feed.value = allowed
        allowed
    }

    suspend fun recommendationExclusionKeys(): Set<String> = generateRepository.recommendationExclusionKeys()

    fun observeRecommendationExclusions() = generateRepository.observeRecommendationExclusions()

    suspend fun filterRecommendationExclusions(tracks: List<GeneratedTrack>): List<GeneratedTrack> =
        generateRepository.filterRecommendationExclusions(tracks)

    private suspend fun collectHeardSignals(profile: TasteProfile? = null, loadProfile: Boolean = true): Pair<Set<String>, Set<String>> = coroutineScope {
        val profileDef = async { profile ?: if (loadProfile) runCatching { tasteProfileProvider.get() }.getOrNull() else null }
        val historyDef = async { runCatching { listeningHistoryDao.getTrackSummaries() }.getOrDefault(emptyList()) }
        val playStatsDef = async { runCatching { songPlayStatsDao.getSummaries() }.getOrDefault(emptyList()) }
        val downloadsDef = async { runCatching { downloadedTrackDao.getAllList() }.getOrDefault(emptyList()) }
        val playlistsDef = async { runCatching { playlistRepository.getAll() }.getOrDefault(emptyList()) }

        val resolvedProfile = profileDef.await()
        val history = historyDef.await()
        val playStats = playStatsDef.await()
        val downloads = downloadsDef.await()
        val playlists = playlistsDef.await()

        val keys = HashSet<String>(history.size + playStats.size + 128)
        val videoIds = HashSet<String>(playStats.size + 64)
        val seenPairs = HashSet<String>(history.size + 64)

        fun addSong(title: String, artist: String) {
            if (title.isBlank() && artist.isBlank()) return
            keys += GeneratedTrack(title, artist).key
            if (seenPairs.add("$title\u0000$artist")) {
                keys += normalizedDiscoveryKey(title, artist)
            }
        }

        resolvedProfile?.let { p ->
            keys.addAll(p.topTrackKeys)
            keys.addAll(p.recentTrackKeys)
            (p.topTracksRaw + p.recentTracksRaw + p.ytMusicRecentRaw + p.ytMusicLikedRaw).forEach {
                addSong(it.name, it.artist)
                it.youtubeVideoIdOrNull()?.let(videoIds::add)
            }
        }
        history.forEach {
            if (it.trackKey.isNotBlank()) keys += it.trackKey
            addSong(it.title, it.artist)
        }
        playStats.forEach {
            if (it.playCount <= 0L && it.totalPlayTimeMs <= 0L && it.lastPlayedAtMillis <= 0L) return@forEach
            if (it.trackKey.isNotBlank()) keys += it.trackKey
            addSong(it.title, it.artist)
            it.videoId?.takeIf(String::isNotBlank)?.let(videoIds::add)
        }
        downloads.forEach { addSong(it.title, it.artist) }
        playlists.forEach { pl ->
            pl.tracks.forEach {
                addSong(it.name, it.artist)
                it.youtubeVideoIdOrNull()?.let(videoIds::add)
            }
        }
        keys to videoIds
    }

    suspend fun heardDiscoveryKeys(): Set<String> = collectHeardSignals().first

    suspend fun heardDiscoveryVideoIds(): Set<String> = collectHeardSignals().second

    suspend fun heardDiscoverySignals(): Pair<Set<String>, Set<String>> = collectHeardSignals()

    suspend fun heardLocalDiscoverySignals(): Pair<Set<String>, Set<String>> = collectHeardSignals(loadProfile = false)

    private suspend fun refillQueue() = coroutineScope {
        val profile = runCatching { tasteProfileProvider.get() }.getOrNull()
        val jobs = mutableListOf<kotlinx.coroutines.Deferred<SourceBatch>>()

        val frontier = buildList {
            repeat(minOf(2, explorationSeeds.size)) {
                add(explorationSeeds.removeFirst())
            }
        }
        val feedSeeds = _feed.value.shuffled()
        val trackSeeds = buildList {
            addAll(profile?.recentTracksRaw.orEmpty().shuffled().take(2).map { TasteSeed(it, 100) })
            addAll(profile?.topTracksRaw.orEmpty().shuffled().take(2).map { TasteSeed(it, 88) })
            addAll(profile?.ytMusicRecentRaw.orEmpty().shuffled().take(1).map { TasteSeed(it, 78) })
            addAll(profile?.ytMusicLikedRaw.orEmpty().shuffled().take(1).map { TasteSeed(it, 72) })
            addAll(profile?.ytMusicFeedRaw.orEmpty().shuffled().take(1).map { TasteSeed(it, 68) })
            addAll(frontier.take(1).map { TasteSeed(it, 58) })
            addAll(feedSeeds.take(1).map { TasteSeed(it, 48) })
        }
            .filter { it.track.name.isNotBlank() && it.track.artist.isNotBlank() }
            .groupBy { it.track.key }
            .map { (_, seeds) -> seeds.maxBy { it.weight } }
            .sortedByDescending(TasteSeed::weight)
            // Every Spotify pick costs a YouTube search.
            .take(if (recommendationRepository.isSpotifyActive()) 3 else MAX_TRACK_SEEDS)

        for (seed in trackSeeds) {
            jobs += async(Dispatchers.IO) {
                try {
                    SourceBatch(
                        tracks = generateRepository.fetchSimilarTracks(seed.track.name, seed.track.artist, 24),
                        weight = seed.weight,
                        source = "track:${seed.track.key}",
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "refillQueue similar-tracks miss", e)
                    SourceBatch(emptyList(), seed.weight, "track:${seed.track.key}")
                }
            }
        }

        val artistSeeds = buildList {
            addAll(
                profile?.topArtistsRaw.orEmpty()
                    .distinctBy { it.trim().lowercase() }
                    .sortedByDescending { profile?.artistAffinity?.get(it.trim().lowercase()) ?: 0.0 }
                    .take(2),
            )
            if (profile?.hasPersonalSignals != true) addAll(feedSeeds.map(GeneratedTrack::artist).take(1))
        }
            .filter(String::isNotBlank)
            .distinctBy { it.trim().lowercase() }
            .take(4)
        for (artistName in artistSeeds) {
            jobs += async(Dispatchers.IO) {
                val normalizedArtist = artistName.trim().lowercase()
                val affinity = profile?.artistAffinity?.get(normalizedArtist) ?: 0.0
                val weight = 62 + (affinity * 20).toInt()
                try {
                    SourceBatch(
                        tracks = generateRepository.fetchSimilarArtistTracks(artistName, 14),
                        weight = weight,
                        source = "artist:${normalizedArtist}",
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "refillQueue similar-artists miss", e)
                    SourceBatch(emptyList(), weight, "artist:${normalizedArtist}")
                }
            }
        }

        // Genres only stand in until there is listening to go on.
        val availableTags =
            if (profile?.hasPersonalSignals == true) emptyList() else CURATED_GENRE_SEEDS.shuffled().take(2)

        for (tag in availableTags) {
            jobs += async(Dispatchers.IO) {
                try {
                    SourceBatch(
                        tracks = generateRepository.fetchTagTracks(tag, 18),
                        weight = 38,
                        source = "tag:$tag",
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "refillQueue tag miss", e)
                    SourceBatch(emptyList(), 38, "tag:$tag")
                }
            }
        }

        val isYtConnected = ytAuth.connection.value.isConnected
        if (isYtConnected) {
            jobs += async(Dispatchers.IO) {
                try {
                    val tracks = innerTube.fetchHomeSongs().ifEmpty { innerTube.fetchCharts() }
                    SourceBatch(
                        tracks = tracks.map { it.toGeneratedTrack() },
                        weight = 64,
                        source = "yt-new",
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "refillQueue yt-new tracks fetch failed", e)
                    SourceBatch(emptyList(), 94, "yt-new")
                }
            }
        }

        val savedPlaylistKeys = generateRepository.savedPlaylistTrackKeys()
        val (extraHeardKeys, _) = collectHeardSignals(profile)
        val listenedKeys = buildSet {
            addAll(extraHeardKeys)
            addAll(savedPlaylistKeys)
        }
        val listenedTitlesByArtist = buildMap<String, MutableSet<String>> {
            fun record(artist: String, title: String) {
                val a = artist.trim().lowercase()
                val t = title.trim().lowercase()
                if (a.isNotBlank() && t.isNotBlank()) {
                    getOrPut(a) { mutableSetOf() }.add(t)
                }
            }
            profile?.recentTracksRaw?.forEach { record(it.artist, it.name) }
            profile?.topTracksRaw?.forEach { record(it.artist, it.name) }
            profile?.ytMusicRecentRaw?.forEach { record(it.artist, it.name) }
            profile?.ytMusicLikedRaw?.forEach { record(it.artist, it.name) }
        }

        fun isAlreadyListened(track: GeneratedTrack): Boolean {
            if (track.key in listenedKeys || normalizedDiscoveryKey(track.name, track.artist) in listenedKeys) return true
            val a = track.artist.trim().lowercase()
            val t = track.name.trim().lowercase()
            return listenedTitlesByArtist[a]?.contains(t) == true
        }

        val queuedKeys = queue.mapTo(mutableSetOf()) { normalizedDiscoveryKey(it.name, it.artist) }
        val candidates = LinkedHashMap<String, RankedCandidate>()
        val sourceBatches = jobs.awaitAll().toMutableList()
        for (batch in sourceBatches) {
            for (track in batch.tracks) {
                if (track.youtubeVideoIdOrNull() == null) continue
                if (track.name.isBlank() || track.artist.isBlank() || normalizedDiscoveryKey(track.name, track.artist) in queuedKeys || isAlreadyListened(track)) continue
                val key = normalizedDiscoveryKey(track.name, track.artist)
                val current = candidates[key]
                if (current == null) {
                    candidates[key] = RankedCandidate(
                        track = track,
                        strongestWeight = batch.weight,
                        sources = mutableSetOf(batch.source),
                    )
                } else {
                    current.strongestWeight = maxOf(current.strongestWeight, batch.weight)
                    current.sources += batch.source
                    if (current.track.artworkUrl.isNullOrBlank() && !track.artworkUrl.isNullOrBlank()) {
                        current.track = track
                    }
                }
            }
        }

        val allowedKeys = generateRepository.filterRecommendationExclusions(
            candidates.values.map(RankedCandidate::track),
        ).mapTo(mutableSetOf(), GeneratedTrack::key)

        class ScoredCandidate(val candidate: RankedCandidate, val score: Double)

        val ranked = candidates.values
            .filterNot { normalizedDiscoveryKey(it.track.name, it.track.artist) in ensureShownKeysLoaded() || isAlreadyListened(it.track) }
            .map { candidate ->
                val affinity = profile?.artistAffinity?.get(candidate.track.artist.trim().lowercase()) ?: 0.0
                val consensus = minOf(24, (candidate.sources.size - 1).coerceAtLeast(0) * 8)
                val savedPenalty = if (candidate.track.key in savedPlaylistKeys) SAVED_TRACK_SCORE_PENALTY else 0.0
                val jitter = Random.nextDouble() * 3.0
                val finalScore = candidate.strongestWeight + consensus +
                    affinity * 26.0 - savedPenalty + jitter
                ScoredCandidate(candidate, finalScore)
            }
            .sortedByDescending { it.score }
            .map { it.candidate }

        val preferred = ranked.filter { it.track.key in allowedKeys }
        val trendingCandidates = preferred.filter { "yt-new" in it.sources }
        val similarCandidates = preferred.filterNot { "yt-new" in it.sources }
        val balanced = buildList {
            var simIndex = 0
            var trendIndex = 0
            while (simIndex < similarCandidates.size || trendIndex < trendingCandidates.size) {
                repeat(2) {
                    if (simIndex < similarCandidates.size) add(similarCandidates[simIndex++])
                }
                if (trendIndex < trendingCandidates.size) add(trendingCandidates[trendIndex++])
            }
        }
        val artistCounts = mutableMapOf<String, Int>()
        val toAdd = balanced.filter { candidate ->
            val artist = ArtistHelper.primaryArtist(candidate.track.artist).trim().lowercase()
            val count = artistCounts[artist] ?: 0
            if (count >= DISCOVER_ARTIST_CAP) false
            else {
                artistCounts[artist] = count + 1
                true
            }
        }.map(RankedCandidate::track)

        queue.addAll(toAdd)
        queue.take(24).forEach(explorationSeeds::addLast)
        while (explorationSeeds.size > MAX_EXPLORATION_SEEDS) explorationSeeds.removeFirst()
    }

    /** Chunk-shuffled batch of [count] tracks for the feed — refills the
     *  underlying pool transparently when running low. */
    suspend fun nextBatch(count: Int = 8): List<GeneratedTrack> = mutex.withLock {
        val (heardKeys, _) = collectHeardSignals(loadProfile = false)
        val currentShownKeys = ensureShownKeysLoaded()
        queue = freshDiscoveryTracks(generateRepository.filterRecommendationExclusions(queue), heardKeys + currentShownKeys).toMutableList()
        var attempts = 0
        while (queue.size < count && attempts < MAX_REFILL_ATTEMPTS) {
            refillQueue()
            attempts++
        }

        if (queue.size < count) {
            try {
                val queuedKeys = queue.mapTo(mutableSetOf()) { normalizedDiscoveryKey(it.name, it.artist) }
                val fallbackMix = generateRepository.filterRecommendationExclusions(
                    generateRepository.fetchLocalFallbackMix(count * 2),
                ).filter { it.youtubeVideoIdOrNull() != null }
                queue.addAll(freshDiscoveryTracks(fallbackMix, shownKeys + heardKeys + queuedKeys))
            } catch (_: Exception) {}
        }

        queue = freshDiscoveryTracks(queue, shownKeys + heardKeys)
            .filter { it.youtubeVideoIdOrNull() != null }
            .toMutableList()
        val batch = generateRepository.preferPlaylistFreshness(
            tracks = queue,
            limit = count,
            savedKeys = generateRepository.savedPlaylistTrackKeys(),
        )
        val batchKeys = batch.mapTo(mutableSetOf(), GeneratedTrack::key)
        queue = queue.filterNot { it.key in batchKeys }.toMutableList()
        rememberShown(batch)
        if (batch.isNotEmpty()) {
            _feed.value = (_feed.value + batch).takeLast(500)
        }
        batch
    }

    /** "Surprise Me" — one genuinely random track from a fresh pull,
     *  distinct from the passive infinite-scroll batches. */
    suspend fun surpriseMe(): GeneratedTrack? = mutex.withLock {
        val (heardKeys, _) = collectHeardSignals(loadProfile = false)
        val currentShownKeys = ensureShownKeysLoaded()
        queue = freshDiscoveryTracks(generateRepository.filterRecommendationExclusions(queue), heardKeys + currentShownKeys).toMutableList()
        var attempts = 0
        while (queue.isEmpty() && attempts < MAX_REFILL_ATTEMPTS) {
            refillQueue()
            attempts++
        }
        if (queue.isEmpty()) {
            try {
                val chartFallback = generateRepository.filterRecommendationExclusions(
                    generateRepository.fetchChartTracks(10),
                ).filter { it.youtubeVideoIdOrNull() != null }
                queue.addAll(freshDiscoveryTracks(chartFallback, heardKeys + shownKeys))
            } catch (_: Exception) {}
        }
        queue = freshDiscoveryTracks(queue, heardKeys + shownKeys)
            .filter { it.youtubeVideoIdOrNull() != null }
            .toMutableList()
        val savedPlaylistKeys = generateRepository.savedPlaylistTrackKeys()
        val freshPool = queue.filterNot { it.key in savedPlaylistKeys }
        val candidatePool = if (freshPool.isNotEmpty() && Random.nextInt(100) < 85) freshPool else queue
        candidatePool.randomOrNull()?.also {
            queue.remove(it)
            rememberShown(listOf(it))
        }
    }

    private fun rememberShown(tracks: List<GeneratedTrack>) {
        synchronized(shownHistoryLock) {
            ensureShownKeysLoaded()
            val updated = shownKeys.toMutableSet()
            tracks.forEach { updated += normalizedDiscoveryKey(it.name, it.artist) }
            while (updated.size > MAX_SHOWN_KEYS) updated.remove(updated.first())
            shownKeys = updated.toSet()
            discoveryPreferences.edit().putString("shown_keys", shownKeys.joinToString("\n")).apply()
        }
    }

    suspend fun reset(clearShown: Boolean = true) = mutex.withLock {
        queue = mutableListOf()
        if (clearShown) synchronized(shownHistoryLock) {
            shownKeysLoaded = true
            shownKeys = emptySet()
            discoveryPreferences.edit().remove("shown_keys").apply()
        }
        explorationSeeds.clear()
        _feed.value = emptyList()
    }

    suspend fun clearRecommendationExclusions() {
        generateRepository.clearRecommendationExclusions()
        reset()
    }

    /** Persists an explicit dislike and removes it from every live Discover
     * surface immediately. Saved playlists and search results are untouched. */
    suspend fun excludeFromRecommendations(trackName: String, artistName: String): Boolean {
        if (!generateRepository.excludeFromRecommendations(trackName, artistName)) return false
        val key = GeneratedTrack(trackName, artistName, artworkUrl = null).key
        mutex.withLock {
            queue.removeAll { it.key == key }
            _feed.value = _feed.value.filterNot { it.key == key }
            val retainedSeeds = explorationSeeds.filterNot { it.key == key }
            explorationSeeds.clear()
            explorationSeeds.addAll(retainedSeeds)
            rememberShown(listOf(GeneratedTrack(trackName, artistName)))
        }
        return true
    }

}

internal fun freshDiscoveryTracks(tracks: List<GeneratedTrack>, excludedKeys: Set<String>): List<GeneratedTrack> {
    val seen = mutableSetOf<String>()
    return tracks.filter { track ->
        val key = normalizedDiscoveryKey(track.name, track.artist)
        track.name.isNotBlank() && track.artist.isNotBlank() &&
            track.key !in excludedKeys && key !in excludedKeys && seen.add(key)
    }
}
