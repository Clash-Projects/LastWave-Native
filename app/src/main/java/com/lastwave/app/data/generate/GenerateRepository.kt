package com.lastwave.app.data.generate

import android.util.Log
import com.lastwave.app.data.local.db.RecommendationExclusionDao
import com.lastwave.app.data.local.db.RecommendationExclusionEntity
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.recommend.RecommendationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GenerateRepository"
private val YOUTUBE_VIDEO_ID_REGEX = Regex("[A-Za-z0-9_-]{11}")

@Singleton
class GenerateRepository @Inject constructor(
    private val recommendationExclusionDao: RecommendationExclusionDao,
    private val playlistRepository: PlaylistRepository,
    private val innerTube: com.lastwave.app.data.music.InnerTubeMusicApi,
    private val recommendationRepository: RecommendationRepository,
) {
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val exclusionMutex = Mutex()
    private val savedPlaylistKeysMutex = Mutex()
    @Volatile private var exclusionKeysCache: Set<String>? = null
    @Volatile private var savedPlaylistKeysCache: Set<String>? = null

    init {
        requestScope.launch {
            playlistRepository.changes.collect {
                savedPlaylistKeysMutex.withLock { savedPlaylistKeysCache = null }
            }
        }
    }

    // ── Shared helpers — exact ports of shuffleArray / deduplicateTracks / _precheckTracks ──

    fun deduplicate(tracks: List<GeneratedTrack>): List<GeneratedTrack> {
        val seen = mutableSetOf<String>()
        return tracks.filter { seen.add(it.key) }
    }

    /** List-time videoId pinning: every reco/queue emission leaves here carrying
     *  its YouTube id (resolved once, strictly), so playback never searches.
     *  Already-pinned rows pass through with zero network; strict misses drop. */
    suspend fun filterPlayable(tracks: List<GeneratedTrack>): List<GeneratedTrack> =
        tracks.pinnedWithVideoIds(innerTube)

    private fun YouTubeMusicTrack.toGeneratedTrack() = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = artworkUrl,
        url = "https://music.youtube.com/watch?v=$videoId",
        album = album,
        isExplicit = isExplicit,
    )

    /**
     * Local-first seed pool for guest/offline mixes: liked songs + saved
     * playlist tracks from Room (the on-device listening history proxy),
     * shuffled. Callers combine this with accountless InnerTube charts /
     * home songs when YouTube Music is unavailable.
     */
    private suspend fun localSeedPool(limit: Int = 40): List<GeneratedTrack> {
        if (limit <= 0) return emptyList()
        return try {
            val liked = try {
                playlistRepository.getLikedSongs()?.tracks.orEmpty()
            } catch (_: Exception) { emptyList() }
            val saved = try {
                playlistRepository.getAll().flatMap { it.tracks }
            } catch (_: Exception) { emptyList() }
            (liked + saved)
                .filter { it.name.isNotBlank() && it.artist.isNotBlank() }
                .distinctBy { it.key }
                .shuffled()
                .take(limit)
        } catch (_: Exception) { emptyList() }
    }

    /** Accountless public fallback: home songs, then charts. Never throws. */
    private suspend fun publicChartsFallback(limit: Int): List<GeneratedTrack> {
        if (limit <= 0) return emptyList()
        return try {
            val home = runCatching { innerTube.fetchHomeSongs() }.getOrDefault(emptyList())
            val charts = if (home.size < limit) {
                runCatching { innerTube.fetchCharts() }.getOrDefault(emptyList())
            } else emptyList()
            (home + charts).map { it.toGeneratedTrack() }.distinctBy { it.key }.take(limit)
        } catch (_: Exception) { emptyList() }
    }

    /**
     * Guest / offline mix builder: local Room seeds (liked + saved) expanded
     * through accountless YouTube radio, padded with public charts.
     */
    suspend fun fetchLocalFallbackMix(limit: Int): List<GeneratedTrack> {
        val seeds = localSeedPool(limit = 8)
        val radio = mutableListOf<GeneratedTrack>()
        for (seed in seeds.take(3)) {
            try {
                radio += fetchYouTubeRadio(seed.name, seed.artist, seed.youtubeVideoIdOrNull(), limit = 12)
            } catch (_: Exception) { }
            if (radio.size >= limit) break
        }
        val charts = publicChartsFallback(limit)
        return deduplicate(filterRecommendationExclusions(radio + seeds + charts)).take(limit)
    }

    private suspend fun resolveSeedVideoId(
        track: String,
        artist: String,
        seedVideoId: String? = null,
    ): String? {
        if (!seedVideoId.isNullOrBlank() && YOUTUBE_VIDEO_ID_REGEX.matches(seedVideoId)) {
            return seedVideoId
        }
        // 1. Strict best match with scoring
        innerTube.findBestMatchOrNull(track, artist, prefetchStreams = false)?.videoId?.let { return it }

        // 2. Direct search "$track $artist"
        val query1 = listOf(track, artist).filter { it.isNotBlank() }.joinToString(" ")
        if (query1.isNotBlank()) {
            runCatching {
                innerTube.searchSongs(query1, limit = 5, prefetchStreams = false)
            }.getOrNull()?.firstOrNull()?.videoId?.let { return it }
        }

        // 3. Direct search "$artist $track"
        val query2 = listOf(artist, track).filter { it.isNotBlank() }.joinToString(" ")
        if (query2.isNotBlank() && query2 != query1) {
            runCatching {
                innerTube.searchSongs(query2, limit = 5, prefetchStreams = false)
            }.getOrNull()?.firstOrNull()?.videoId?.let { return it }
        }

        return null
    }

    private fun cleanTitleForComparison(title: String): String {
        return title.lowercase()
            .replace(Regex("\\s*[({\\[][^)\\]]*[)}\\]]"), " ")
            .replace(Regex("(?i)\\b(official\\s+video|official\\s+audio|lyrics?|remix|mix|edit|bootleg|flip|vip|slowed|reverb|sped\\s+up|speed\\s+up|cover|version|live|acoustic|instrumental|feat\\.?|ft\\.?)\\b.*"), " ")
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
    }

    private fun isSameSongOrEdit(
        candidateName: String,
        candidateArtist: String,
        seedTrack: String,
        seedArtist: String,
    ): Boolean {
        val cleanSeed = cleanTitleForComparison(seedTrack)
        val cleanCandidate = cleanTitleForComparison(candidateName)
        if (cleanCandidate.isBlank() || cleanSeed.isBlank()) return false

        // 1. Identical normalized base title (e.g. "Deep Swim" vs "Deep Swim (VIP)" or "Deep Swim (Remix)" or covers)
        if (cleanCandidate == cleanSeed) return true

        // 2. Candidate raw title mentions seed track AND has remix/cover/edit/version indicators
        val lowerCandidate = candidateName.lowercase()
        val lowerSeed = seedTrack.lowercase().trim()
        if (lowerSeed.length >= 3 && lowerCandidate.contains(lowerSeed)) {
            val editIndicators = listOf(
                "remix", "edit", "mix", "cover", "version", "flip", "bootleg",
                "vip", "slowed", "reverb", "sped", "speed", "acoustic", "instrumental",
                "tribute", "karaoke", "live", "rework", "dub", "mashup", "rendition",
            )
            if (editIndicators.any { lowerCandidate.contains(it) }) return true

            val lowerArtist = seedArtist.lowercase().trim()
            if (lowerArtist.length >= 3 && lowerCandidate.contains(lowerArtist)) return true
        }

        // 3. For long specific titles (>= 10 chars), check direct containment
        if (cleanSeed.length >= 10 && cleanCandidate.contains(cleanSeed)) return true
        if (cleanCandidate.length >= 10 && cleanSeed.contains(cleanCandidate)) return true

        return false
    }

    private suspend fun fetchYouTubeRadio(
        track: String,
        artist: String,
        seedVideoId: String? = null,
        limit: Int,
    ): List<GeneratedTrack> {
        val seed = resolveSeedVideoId(track, artist, seedVideoId)
        return recommendationRepository.relatedFor(seed, track, artist, limit)
            .map { it.toGeneratedTrack() }
    }

    suspend fun excludeFromRecommendations(trackName: String, artistName: String): Boolean {
        if (trackName.isBlank() || artistName.isBlank()) return false
        val track = GeneratedTrack(trackName, artistName, artworkUrl = null)
        return exclusionMutex.withLock {
            try {
                recommendationExclusionDao.upsert(
                    RecommendationExclusionEntity(
                        trackKey = track.key,
                        excludedAtMillis = System.currentTimeMillis(),
                        trackName = trackName.trim(),
                        artistName = artistName.trim(),
                    ),
                )
                exclusionKeysCache = (exclusionKeysCache ?: recommendationExclusionDao.getAll()
                    .mapTo(mutableSetOf()) { it.trackKey }) + track.key
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to exclude track from recommendations", e)
                false
            }
        }
    }

    /** All songs already saved in any local playlist. This is a soft
     *  familiarity signal only; callers must never turn it into a blacklist. */
    suspend fun savedPlaylistTrackKeys(): Set<String> {
        savedPlaylistKeysCache?.let { return it }
        return savedPlaylistKeysMutex.withLock {
            savedPlaylistKeysCache?.let { return@withLock it }
            try {
                playlistRepository.getAll().flatMapTo(mutableSetOf()) { playlist ->
                    playlist.tracks.map { it.key }
                }.also { savedPlaylistKeysCache = it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.d(TAG, "Could not read saved-playlist tracks", error)
                emptySet()
            }
        }
    }

    /** Keeps ranked relevance while limiting familiar songs to roughly one
     *  in six when enough new candidates exist. Familiar songs fill any
     *  shortage, so this deliberately remains a preference, not exclusion. */
    fun preferPlaylistFreshness(
        tracks: List<GeneratedTrack>,
        limit: Int,
        savedKeys: Set<String>,
    ): List<GeneratedTrack> {
        if (limit <= 0) return emptyList()
        val unique = deduplicate(tracks.filter { it.name.isNotBlank() && it.artist.isNotBlank() })
        val target = minOf(limit, unique.size)
        if (target == 0 || savedKeys.isEmpty()) return unique.take(target)

        val familiarCap = maxOf(1, target / 6)
        val selected = ArrayList<GeneratedTrack>(target)
        val deferredFamiliar = ArrayList<GeneratedTrack>()
        var familiarCount = 0
        for (track in unique) {
            if (track.key in savedKeys && familiarCount >= familiarCap) {
                deferredFamiliar += track
                continue
            }
            selected += track
            if (track.key in savedKeys) familiarCount++
            if (selected.size == target) return selected
        }
        selected += deferredFamiliar.take(target - selected.size)
        return selected
    }

    suspend fun recommendationExclusionKeys(): Set<String> {
        exclusionKeysCache?.let { return it }
        return exclusionMutex.withLock {
            exclusionKeysCache ?: try {
                recommendationExclusionDao.getAll().mapTo(mutableSetOf()) { it.trackKey }
                    .also { exclusionKeysCache = it }
            } catch (e: Exception) {
                Log.e(TAG, "Recommendation-exclusion read failed", e)
                emptySet()
            }
        }
    }

    /** Hard exclusion: these tracks never return until the list is cleared. */
    suspend fun filterRecommendationExclusions(tracks: List<GeneratedTrack>): List<GeneratedTrack> {
        if (tracks.isEmpty()) return emptyList()
        val exclusions = recommendationExclusionKeys()
        return tracks.filterNot { it.key in exclusions }
    }

    suspend fun clearRecommendationExclusions() = exclusionMutex.withLock {
        try {
            recommendationExclusionDao.clear()
            exclusionKeysCache = emptySet()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear recommendation exclusions", e)
        }
    }

    suspend fun recommendationExclusionCount(): Int = recommendationExclusionKeys().size

    fun observeRecommendationExclusions() = recommendationExclusionDao.observeAll()

    suspend fun removeRecommendationExclusion(trackKey: String): Boolean = exclusionMutex.withLock {
        try {
            recommendationExclusionDao.delete(trackKey)
            exclusionKeysCache = exclusionKeysCache?.minus(trackKey)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore excluded recommendation", e)
            false
        }
    }

    fun invalidateRecommendationExclusionCache() {
        exclusionKeysCache = null
    }

    // ── Fetch modes ──

    /** Global chart from YouTube Music (its home songs when charts are empty). */
    suspend fun fetchChartTracks(limit: Int = 30): List<GeneratedTrack> {
        val charts = innerTube.fetchCharts()
        val fallback = if (charts.isNotEmpty()) charts else innerTube.fetchHomeSongs()
        return filterRecommendationExclusions(fallback.map { it.toGeneratedTrack() }).take(limit)
    }

    suspend fun fetchSimilarTracks(
        track: String,
        artist: String,
        limit: Int,
        seedVideoId: String? = null,
    ): List<GeneratedTrack> {
        val targetSize = limit.coerceIn(25, 35)
        val resolvedVideoId = resolveSeedVideoId(track, artist, seedVideoId)

        // 1. Songs like it
        var youtubeTracks: List<YouTubeMusicTrack> = emptyList()
        // Spotify needs only the title and artist.
        if (resolvedVideoId != null || recommendationRepository.isSpotifyActive()) {
            try {
                val list = recommendationRepository.relatedFor(resolvedVideoId, track, artist, limit = maxOf(targetSize * 2, 50)).toMutableList()
                if (list.size < 40 && list.isNotEmpty()) {
                    val branchSeed = list.firstOrNull { it.videoId != resolvedVideoId }
                    if (branchSeed != null) {
                        val branchRadio = recommendationRepository.relatedFor(
                            seedVideoId = branchSeed.videoId,
                            title = branchSeed.title,
                            artist = branchSeed.artist,
                            limit = 35,
                            durationSeconds = branchSeed.durationSeconds,
                        )
                        val existingIds = list.mapTo(mutableSetOf()) { it.videoId }
                        for (item in branchRadio) {
                            if (existingIds.add(item.videoId)) {
                                list.add(item)
                            }
                        }
                    }
                }
                youtubeTracks = list
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.d(TAG, "YouTube Music radio error", error)
            }
        }

        // 2. Strict filtering:
        //    - No exact seed track
        //    - No edits/remixes/covers of the seed track ("not same song of different artist edit n all")
        //    - Truly different similar songs of that song related taste!
        val seedKey = GeneratedTrack(track, artist, null).key

        val filtered = youtubeTracks.map { it.toGeneratedTrack() }.filter { candidate ->
            if (candidate.name.isBlank() || candidate.artist.isBlank()) return@filter false
            if (candidate.key == seedKey) return@filter false
            if (resolvedVideoId != null && candidate.youtubeVideoIdOrNull() == resolvedVideoId) return@filter false
            if (isSameSongOrEdit(candidate.name, candidate.artist, track, artist)) return@filter false
            true
        }

        // 3. Unique songs only (no duplicate song titles with different edits/remixes)
        val seenTitles = mutableSetOf<String>()
        val distinctSongs = mutableListOf<GeneratedTrack>()
        for (item in filtered) {
            val cTitle = cleanTitleForComparison(item.name)
            if (cTitle.isNotBlank() && !seenTitles.add(cTitle)) {
                continue
            }
            distinctSongs.add(item)
        }

        // 4. Artist diversity cap: at most 1 track for the seed artist, at most 2 for other artists
        //    so the playlist is full of truly different similar songs by related artists
        fun applyArtistCap(maxSeedArtist: Int, maxOtherArtist: Int): List<GeneratedTrack> {
            val counts = mutableMapOf<String, Int>()
            return distinctSongs.filter { item ->
                val aKey = item.artist.trim().lowercase()
                val isSeedArtist = aKey.equals(artist.trim().lowercase(), ignoreCase = true)
                val maxAllowed = if (isSeedArtist) maxSeedArtist else maxOtherArtist
                val current = counts[aKey] ?: 0
                if (current < maxAllowed) {
                    counts[aKey] = current + 1
                    true
                } else {
                    false
                }
            }
        }

        var curated = applyArtistCap(maxSeedArtist = 1, maxOtherArtist = 2)
        if (curated.size < targetSize) {
            curated = applyArtistCap(maxSeedArtist = 2, maxOtherArtist = 3)
        }
        if (curated.size < targetSize) {
            curated = distinctSongs
        }

        return filterPlayable(filterRecommendationExclusions(curated)).take(targetSize)
    }

    suspend fun fetchSimilarArtistTracks(artist: String, limit: Int): List<GeneratedTrack> {
        val seed = innerTube.searchSongs("$artist songs", limit = 3, prefetchStreams = false).firstOrNull()
            ?: return emptyList()
        val related = recommendationRepository.relatedFor(
            seedVideoId = seed.videoId,
            title = seed.title,
            artist = seed.artist,
            limit = minOf(limit * 2, 75),
            durationSeconds = seed.durationSeconds,
        )
        return playable(related.shuffled(), limit)
    }

    suspend fun fetchTagTracks(tag: String, limit: Int): List<GeneratedTrack> {
        val found = innerTube.searchSongs("$tag music", minOf(limit * 2, 60), prefetchStreams = false)
        return playable(found.shuffled(), limit)
    }

    private suspend fun playable(tracks: List<YouTubeMusicTrack>, limit: Int): List<GeneratedTrack> =
        filterPlayable(filterRecommendationExclusions(deduplicate(tracks.map { it.toGeneratedTrack() }))).take(limit)
}
