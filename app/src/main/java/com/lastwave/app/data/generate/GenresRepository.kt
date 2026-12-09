package com.lastwave.app.data.generate

import android.util.Log
import androidx.compose.runtime.Immutable
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.util.ArtistHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GenresRepository"

@Immutable
data class GenreStat(val name: String, val count: Long, val percentOfTop: Float)

internal fun List<GeneratedTrack>.mergeGenreTrackPopularity(): List<GeneratedTrack> {
    val merged = linkedMapOf<String, GeneratedTrack>()
    for (track in this) {
        val previous = merged[track.key]
        merged[track.key] = if (previous == null) track else previous.copy(
            playcount = listOfNotNull(previous.playcount, track.playcount).maxOrNull(),
            listeners = listOfNotNull(previous.listeners, track.listeners).maxOrNull(),
            sourceRank = listOfNotNull(previous.sourceRank, track.sourceRank).minOrNull(),
        )
    }
    return merged.values.toList()
}

/**
 * Faithful port of genres.js's data derivation (§5.2): tries user.getTopTags
 * first; if too sparse, derives from the user's top artists' own top tags,
 * weighted by artist playcount. Also owns Genre Detail's track list (§5.3),
 * "Discover More" (§5.5), and "Explore This Genre" (§5.4) — all of which
 * reuse GenerateRepository's authenticated call path and taste profile.
 */
@Singleton
class GenresRepository @Inject constructor(
    private val api: LastFmApiService,
    private val sessionPreferences: SessionPreferences,
    private val generateRepository: GenerateRepository,
    private val tasteProfileProvider: TasteProfileProvider,
    private val viewingProfileState: com.lastwave.app.data.repository.ViewingProfileState,
    private val extraScrobblerPreferences: ExtraScrobblerPreferences,
    private val listenBrainzClient: ListenBrainzClient,
    private val extraStatsRepository: com.lastwave.app.data.scrobbler.ExtraStatsRepository,
    private val localStatsRepository: LocalStatsRepository,
    private val innerTube: InnerTubeMusicApi,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val statsCache = ConcurrentHashMap<String, Pair<List<GenreStat>, Long>>()
    private val inFlightStats = ConcurrentHashMap<String, CompletableDeferred<List<GenreStat>>>()
    private val inFlightMutex = Mutex()
    private val artistTagsCache = ConcurrentHashMap<String, List<String>>()
    private val detailTracksCache = ConcurrentHashMap<String, Pair<List<GeneratedTrack>, Long>>()
    
    /**
     * Returns the signed-in listener's own cached genre rankings for [period] if fresh within the
     * 5-minute TTL. Keyed to their account, never whichever friend's profile was viewed last.
     */
    suspend fun peekCachedGenreStats(period: String): List<GenreStat>? {
        val key = statsKey(period, sessionPreferences.awaitLoadedSession().username)
        return statsCache[key]?.takeIf { System.currentTimeMillis() - it.second < 300_000L && it.first.isNotEmpty() }?.first
    }

    private suspend fun statsKey(period: String, user: String): String {
        val session = sessionPreferences.awaitLoadedSession()
        val account = extraScrobblerPreferences.current(ExtraService.LISTENBRAINZ)
        return "$period|$user|${session.apiKey.hashCode()}|${account.user}|${account.server}|${account.credential.hashCode()}|${com.lastwave.app.data.scrobbler.ExtraScrobbleStamp.version.get()}"
    }

    /** Returns an immutable snapshot of artist -> tags already cached by Statistics genre lookups. */
    fun snapshotArtistTagsCache(): Map<String, List<String>> = artistTagsCache.toMap()

    private fun cacheArtistTags(artist: String, tags: List<String>): List<String> {
        val normalized = tags.map { it.trim().lowercase() }.filter(String::isNotBlank).distinct()
        if (normalized.isNotEmpty()) artistTagsCache[artist.trim().lowercase()] = normalized
        return normalized
    }

    /** Whichever profile is currently being viewed on Home (a friend's, via
     *  the friend-switcher, or your own by default) — same ViewingProfileState
     *  GenerateRepository already reads, so tapping the stats card's arrow
     *  into Genres while viewing a friend shows THEIR genre breakdown, not
     *  always your own regardless of whose profile you're actually on. */
    private suspend fun username(): String =
        viewingProfileState.viewingUsername.value ?: sessionPreferences.awaitLoadedSession().username

    private suspend fun call(params: Map<String, String>): JsonObject = generateRepository.call(params)

    private fun periodRange(period: String): String = when (period) {
        "7day" -> "week"
        "1month" -> "month"
        "12month" -> "year"
        else -> "all_time"
    }

    private fun periodCutoffMillis(period: String): Long? = when (period) {
        "7day" -> System.currentTimeMillis() - 7L * 86_400_000L
        "1month" -> System.currentTimeMillis() - 30L * 86_400_000L
        "12month" -> System.currentTimeMillis() - 365L * 86_400_000L
        else -> null
    }

    private suspend fun localPeriodArtists(
        period: String,
        preloadedLocal: LocalStatsRepository.LocalStats? = null,
    ): List<HomeArtistItem> {
        val cutoff = periodCutoffMillis(period)
        if (cutoff == null) {
            val local = preloadedLocal ?: runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
                ?: return emptyList()
            return local.topArtists.filter { it.name.isNotBlank() && it.playCount > 0L }.take(30)
        }
        val periodTracks = runCatching { localStatsRepository.loadPeriodTracks(cutoff) }.getOrNull().orEmpty()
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
                    .take(30)
            }
        }
        val local = preloadedLocal ?: runCatching { localStatsRepository.loadFast() }.getOrNull() ?: return emptyList()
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
            .take(30)
    }

    /** Periods use dated listening (Last.fm, ListenBrainz, or on-device history);
     *  missing period history stays empty. Overall retains personal tags and fallbacks. */
    suspend fun fetchGenreStats(period: String): List<GenreStat> = withContext(Dispatchers.Default) {
        val key = statsKey(period, username())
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
        val user = username()
        val guest = user.isBlank() || user.equals("Guest User", ignoreCase = true)
        val brainzAccount = extraScrobblerPreferences.current(ExtraService.LISTENBRAINZ)
        val localArtistFallback = if (!brainzAccount.connected && guest && !overall) {
            localPeriodArtists(period)
        } else emptyList()
        if (!overall && guest && !brainzAccount.connected && localArtistFallback.isEmpty()) return emptyList()

        var lastFmKeyMissing = false
        // user.gettoptags has no period parameter and cannot represent a week/month.
        if (overall && !guest) try {
            val d = call(mapOf("method" to "user.gettoptags", "user" to user, "limit" to "18"))
            val tags = GenerateJson.asObjectList(d["toptags"]?.jsonObject?.get("tag"))
                .mapNotNull { obj ->
                    val name = (obj["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
                    val count = (obj["count"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 0L
                    name to count
                }
                .filter { it.second > 0 }
            if (tags.size >= 3) return normalizeStats(tags)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e.message?.contains("API key", ignoreCase = true) == true) lastFmKeyMissing = true
            Log.d(TAG, "user.gettoptags miss", e)
        }

        return try {
            val (artistsD, lbDataSnapshot) = coroutineScope {
                val lfmDeferred = async(Dispatchers.IO) {
                    if (guest || lastFmKeyMissing) null else try {
                        call(mapOf("method" to "user.gettopartists", "user" to user, "period" to period, "limit" to "30"))
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        if (e.message?.contains("API key", ignoreCase = true) == true) lastFmKeyMissing = true
                        if (!overall && !brainzAccount.connected) {
                            val local = localPeriodArtists(period)
                            if (local.isEmpty()) throw e else null
                        } else {
                            Log.d(TAG, "user.gettopartists miss", e)
                            null
                        }
                    }
                }
                val lbDeferred = async(Dispatchers.IO) {
                    if (brainzAccount.connected) {
                        extraStatsRepository.cachedBrainzStats(brainzAccount)
                    } else null
                }
                lfmDeferred.await() to lbDeferred.await()
            }
            val artists = GenerateJson.asObjectList(artistsD?.get("topartists")?.jsonObject?.get("artist"))
                .mapNotNull { obj ->
                    val name = (obj["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
                    val playcount = (obj["playcount"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 1L
                    HomeArtistItem(name, playcount)
                }

            val brainzArtists = if (brainzAccount.connected && (artists.isEmpty() || guest)) {
                val range = periodRange(period)
                val ranged = runCatching {
                    extraStatsRepository.fetchBrainzTopArtists(brainzAccount, range)
                }.getOrDefault(emptyList())
                if (ranged.isNotEmpty()) {
                    ranged
                } else {
                    val lbData = lbDataSnapshot
                    val cutoff = periodCutoffMillis(period)
                    if (cutoff == null) {
                        lbData?.topArtists.orEmpty()
                    } else {
                        val counts = HashMap<String, Triple<String, Long, String?>>()
                        lbData?.recent.orEmpty().filter { (it.timestampMillis ?: 0L) >= cutoff }.forEach { track ->
                            val artist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                            if (artist.isNotBlank()) {
                                val key = artist.lowercase()
                                val prev = counts[key]
                                counts[key] = Triple(prev?.first ?: artist, (prev?.second ?: 0L) + 1L, prev?.third ?: track.artistMbid)
                            }
                        }
                        counts.values.map { HomeArtistItem(it.first, it.second, mbid = it.third) }
                            .sortedByDescending { it.playCount }
                    }
                }
            } else emptyList()

            var localSnapshot: LocalStatsRepository.LocalStats? = null
            val localRanked = if (artists.isEmpty() && brainzArtists.isEmpty()) {
                if (localArtistFallback.isNotEmpty()) localArtistFallback else {
                    localSnapshot = runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
                    currentCoroutineContext().ensureActive()
                    localPeriodArtists(period, localSnapshot)
                }
            } else emptyList()

            val mbidsByArtist = hashMapOf<String, String>()
            val trackHints = hashMapOf<String, String>()
            (brainzArtists + lbDataSnapshot?.topArtists.orEmpty() + localRanked).forEach { artist ->
                val mbid = artist.mbid
                if (!mbid.isNullOrBlank()) mbidsByArtist.putIfAbsent(artist.name.trim().lowercase(), mbid)
            }
            (lbDataSnapshot?.recent.orEmpty() + lbDataSnapshot?.topTracks.orEmpty()).forEach { t ->
                val ak = ArtistHelper.primaryArtist(t.artist).ifBlank { t.artist }.trim().lowercase()
                if (ak.isNotBlank() && t.name.isNotBlank()) trackHints.putIfAbsent(ak, t.name)
                val mbid = t.artistMbid
                if (!mbid.isNullOrBlank() && ak.isNotBlank()) mbidsByArtist.putIfAbsent(ak, mbid)
            }
            localSnapshot?.history.orEmpty().forEach { h ->
                val ak = ArtistHelper.primaryArtist(h.artist).ifBlank { h.artist }.trim().lowercase()
                if (ak.isNotBlank() && h.title.isNotBlank()) trackHints.putIfAbsent(ak, h.title)
            }

            val rankedArtists = (artists + brainzArtists + localRanked)
                .distinctBy { it.name.trim().lowercase() }
                .map { it.name to it.playCount }

            val profileArtists = if (overall && rankedArtists.isEmpty()) {
                val profile = runCatching { tasteProfileProvider.get() }.getOrNull()
                currentCoroutineContext().ensureActive()
                (profile?.topArtistsRaw.orEmpty() + profile?.ytMusicFeedRaw.orEmpty().map { it.artist })
                    .filter(String::isNotBlank)
                    .distinctBy { it.trim().lowercase() }
                    .mapIndexed { index, artist -> artist to (24L - index).coerceAtLeast(1L) }
            } else emptyList()

            val combinedArtists = (rankedArtists + profileArtists)
                .distinctBy { it.first.trim().lowercase() }
                .take(16)
            val weighted = mutableMapOf<String, Long>()
            coroutineScope {
                val lastFmTagResults = if (lastFmKeyMissing || combinedArtists.isEmpty()) {
                    combinedArtists.map { (artistName, playcount) ->
                        val cached = artistTagsCache[artistName.trim().lowercase()].orEmpty()
                        Triple(artistName, playcount, cached)
                    }
                } else {
                    suspend fun fetchLastFmTags(artistName: String): List<String> = try {
                        artistTagsCache[artistName.trim().lowercase()] ?: run {
                            val td = call(mapOf("method" to "artist.gettoptags", "artist" to artistName))
                            cacheArtistTags(artistName, GenerateJson.namesOf(td["toptags"]?.jsonObject?.get("tag")))
                        }
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        if (e.message?.contains("API key", ignoreCase = true) == true) lastFmKeyMissing = true
                        Log.d(TAG, "artist.gettoptags miss for $artistName", e)
                        emptyList()
                    }
                    if (!guest) {
                        combinedArtists.map { (artistName, playcount) ->
                            async(Dispatchers.IO) { Triple(artistName, playcount, fetchLastFmTags(artistName)) }
                        }.awaitAll()
                    } else {
                        // Guests may have no API key; probe once before the remaining fan-out.
                        val (firstName, firstCount) = combinedArtists.first()
                        val firstResult = Triple(firstName, firstCount, fetchLastFmTags(firstName))
                        val restResults = if (lastFmKeyMissing) {
                            combinedArtists.drop(1).map { (artistName, playcount) ->
                                val cached = artistTagsCache[artistName.trim().lowercase()].orEmpty()
                                Triple(artistName, playcount, cached)
                            }
                        } else {
                            combinedArtists.drop(1).map { (artistName, playcount) ->
                                async(Dispatchers.IO) { Triple(artistName, playcount, fetchLastFmTags(artistName)) }
                            }.awaitAll()
                        }
                        listOf(firstResult) + restResults
                    }
                }

                val missingTagArtists = lastFmTagResults
                    .filter { it.third.isEmpty() && artistTagsCache[it.first.trim().lowercase()] == null }
                    .take(10)
                    .map { it.first to mbidsByArtist[it.first.trim().lowercase()] }
                if (missingTagArtists.isNotEmpty()) {
                    // Local history only helps the fallback lookup; don't delay a complete Last.fm result.
                    if (localSnapshot == null) {
                        localSnapshot = runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
                        currentCoroutineContext().ensureActive()
                        localSnapshot?.history.orEmpty().forEach { history ->
                            val artistKey = ArtistHelper.primaryArtist(history.artist).ifBlank { history.artist }.trim().lowercase()
                            if (artistKey.isNotBlank() && history.title.isNotBlank()) trackHints.putIfAbsent(artistKey, history.title)
                        }
                    }
                    withTimeoutOrNull(3_500L) {
                        listenBrainzClient.artistTagsBatch(missingTagArtists, brainzAccount, trackHints)
                    }.orEmpty().also { resolved ->
                        resolved.forEach { (artistKey, tags) ->
                            cacheArtistTags(artistKey, tags)
                        }
                    }
                }

                for ((artistName, playcount, lastFmTags) in lastFmTagResults) {
                    val normKey = artistName.trim().lowercase()
                    val tags = lastFmTags.ifEmpty {
                        artistTagsCache[normKey].orEmpty()
                    }.take(5)
                    for (tag in tags.distinctBy { it.lowercase() }) {
                        val key = tag.lowercase()
                        weighted[key] = (weighted[key] ?: 0L) + playcount
                    }
                }
            }
            val sorted = weighted.entries.sortedByDescending { it.value }.take(15).map { it.key to it.value }
            if (sorted.isNotEmpty() || !overall) {
                normalizeStats(sorted)
            } else {
                fetchChartTags().ifEmpty {
                    runCatching { tasteProfileProvider.get().topTags }
                        .getOrDefault(emptySet())
                        .mapIndexed { idx, tag -> tag to (18L - idx).coerceAtLeast(1L) }
                        .let(::normalizeStats)
                }
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.d(TAG, "genre derivation failed for $period", e)
            if (overall) fetchChartTags() else throw e
        }
    }

    private suspend fun fetchChartTags(): List<GenreStat> {
        return try {
            val d = call(mapOf("method" to "chart.gettoptags", "limit" to "18"))
            val tags = GenerateJson.asObjectList(d["tags"]?.jsonObject?.get("tag"))
                .mapNotNull { obj ->
                    val name = (obj["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
                    val count = (obj["count"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 100L
                    name to count
                }
            normalizeStats(tags)
        } catch (_: Exception) {
            emptyList()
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

    private suspend fun searchArtistTopTracksYouTube(artist: String, limit: Int): List<GeneratedTrack> =
        runCatching {
            innerTube.searchSongs("$artist songs", limit, prefetchStreams = false).map {
                GeneratedTrack(
                    name = it.title,
                    artist = it.artist,
                    artworkUrl = it.artworkUrl,
                    url = "https://music.youtube.com/watch?v=${it.videoId}",
                    album = it.album,
                )
            }
        }.getOrDefault(emptyList())

    /**
     * Personalized Genre Detail track list ("Your Tracks"): blends the user's
     * own scrobbles and top tracks matching this genre with top tracks from
     * their favorite artists in this genre, complemented by genre top tracks.
     */
    suspend fun fetchGenreTracks(genre: String, page: Int): List<GeneratedTrack> = withContext(Dispatchers.Default) {
        val cacheKey = "${genre.trim().lowercase()}|$page"
        val now = System.currentTimeMillis()
        detailTracksCache[cacheKey]?.takeIf { now - it.second < 180_000L }?.let { return@withContext it.first }
        val publicTracks = async(Dispatchers.IO) { fetchPublicGenreTracks(genre, page) }
        val profile = try { tasteProfileProvider.get() } catch (_: Exception) { null }
        val brainzAccount = runCatching { extraScrobblerPreferences.current(ExtraService.LISTENBRAINZ) }.getOrNull()
            ?: com.lastwave.app.data.scrobbler.ScrobblerAccount()
        val targetTag = genre.lowercase().trim()
        val pool = mutableListOf<GeneratedTrack>()

        val userTopArtists = profile?.topArtistNames?.toList() ?: emptyList()

        if (page == 1 && profile != null) {
            // 1. User's own scrobbled tracks from their top / recent history
            val userTracks = (profile.topTracksRaw + profile.recentTracksRaw).distinctBy { it.key }

            // Find top artists in user's profile that match this genre
            val candidateArtists = (profile.topArtistsRaw +
                profile.ytMusicFeedRaw.map { it.artist } + userTopArtists)
                .filter(String::isNotBlank)
                .distinctBy { it.trim().lowercase() }
                .take(14)
            val trackHints = hashMapOf<String, String>()
            userTracks.forEach { t ->
                val ak = ArtistHelper.primaryArtist(t.artist).ifBlank { t.artist }.trim().lowercase()
                if (ak.isNotBlank() && t.name.isNotBlank()) trackHints.putIfAbsent(ak, t.name)
            }
            val lfmMatched = coroutineScope {
                candidateArtists.map { artistName ->
                    async(Dispatchers.IO) {
                        try {
                            val artistKey = artistName.trim().lowercase()
                            val tags = artistTagsCache[artistKey] ?: run {
                                val td = call(mapOf("method" to "artist.gettoptags", "artist" to artistName))
                                cacheArtistTags(artistName, GenerateJson.namesOf(td["toptags"]?.jsonObject?.get("tag")))
                            }
                            Triple(artistName, true, tags.any {
                                val tag = it.lowercase()
                                tag.contains(targetTag) || targetTag.contains(tag)
                            })
                        } catch (_: Exception) {
                            currentCoroutineContext().ensureActive()
                            Triple(artistName, false, false)
                        }
                    }
                }.awaitAll()
            }
            val needsLbLookup = lfmMatched.filterNot { it.second }.map { it.first to null }
            val lbTagMap = if (needsLbLookup.isNotEmpty()) {
                runCatching { listenBrainzClient.artistTagsBatch(needsLbLookup, brainzAccount, trackHints) }
                    .getOrDefault(emptyMap()).also { resolved ->
                        resolved.forEach { (artist, tags) -> cacheArtistTags(artist, tags) }
                    }
            } else emptyMap()
            val genreMatchedArtists = lfmMatched.mapNotNull { (artistName, hadLfm, matched) ->
                val isMatch = if (hadLfm) {
                    matched
                } else {
                    lbTagMap[artistName.trim().lowercase()].orEmpty().any {
                        val t = it.lowercase()
                        t.contains(targetTag) || targetTag.contains(t)
                    }
                }
                if (isMatch) artistName.trim().lowercase() else null
            }.toSet()

            // Include user's tracks for those artists
            for (track in userTracks) {
                if (track.artist.trim().lowercase() in genreMatchedArtists) {
                    pool += track
                }
            }

            // Fetch top tracks for user's favorite artists in this genre
            pool += coroutineScope {
                genreMatchedArtists.take(4).map { artist ->
                    async(Dispatchers.IO) {
                        val lfm = try {
                            val d = call(mapOf("method" to "artist.gettoptracks", "artist" to artist, "limit" to "10"))
                            GenerateJson.normalise(d["toptracks"]?.jsonObject?.get("track")).toList()
                        } catch (_: Exception) {
                            emptyList()
                        }
                        lfm.ifEmpty { searchArtistTopTracksYouTube(artist, 6) }
                    }
                }.awaitAll().flatten()
            }
        }

        pool += publicTracks.await()

        if (pool.isEmpty()) return@withContext emptyList()

        val deduped = pool.mergeGenreTrackPopularity()
        val userTopArtistSet = profile?.topArtistNames ?: emptySet()
        val userRecentArtistSet = profile?.recentArtists ?: emptySet()
        val userHeardKeys = (profile?.topTrackKeys ?: emptySet()) + (profile?.recentTrackKeys ?: emptySet())
        val ytFeedKeys = profile?.ytMusicFeedRaw?.map { it.key }?.toSet().orEmpty()
        val ytLikedKeys = profile?.ytMusicLikedRaw?.map { it.key }?.toSet().orEmpty()
        val artistAffinity = profile?.artistAffinity.orEmpty()
        val normalizedBoostArtists = userTopArtistSet.map { it.trim().lowercase() }.toSet()

        // Blend explicit Last.fm history, YT Music feed/likes, and learned
        // artist affinity. This keeps genre results personal without making
        // every page a copy of the user's listening history.
        val scored = deduped.map { track ->
            val aKey = track.artist.trim().lowercase()
            var score = ((artistAffinity[aKey] ?: 0.0) * 20.0).toInt()
            if (track.key in userHeardKeys) score += 8
            if (track.key in ytFeedKeys) score += 10
            if (track.key in ytLikedKeys) score += 8
            if (aKey in userTopArtistSet) score += 7
            if (aKey in userRecentArtistSet) score += 5
            if (aKey in normalizedBoostArtists) score += 5
            track to score
        }

        val sorted = scored
            .groupBy { it.second }
            .entries
            .sortedByDescending { it.key }
            .flatMap { it.value }
            .map { it.first }
        val allowed = generateRepository.filterRecommendationExclusions(sorted)
        playableGenreTracks(allowed, 30).also { finalTracks ->
            if (finalTracks.isNotEmpty()) {
                detailTracksCache["${genre.trim().lowercase()}|$page"] = finalTracks to System.currentTimeMillis()
            }
        }
    }

    private suspend fun playableGenreTracks(tracks: List<GeneratedTrack>, limit: Int): List<GeneratedTrack> {
        val playable = mutableListOf<GeneratedTrack>()
        var offset = 0
        // Resolve only enough candidates to fill the page, refilling when strict matching drops a song.
        while (playable.size < limit && offset < tracks.size) {
            currentCoroutineContext().ensureActive()
            val end = minOf(tracks.size, offset + limit - playable.size)
            playable += generateRepository.filterPlayable(tracks.subList(offset, end))
            offset = end
        }
        return playable
    }

    private suspend fun fetchPublicGenreTracks(genre: String, page: Int): List<GeneratedTrack> {
        // 2. Fetch tag's top tracks for the requested page (Last.fm -> MusicBrainz + YouTube Music fallback)
        val tagTopTracks = try {
            val d = call(mapOf("method" to "tag.gettoptracks", "tag" to genre, "limit" to "40", "page" to page.toString()))
            GenerateJson.normalise(d["tracks"]?.jsonObject?.get("track"))
        } catch (_: Exception) {
            emptyList()
        }
        if (tagTopTracks.isNotEmpty()) {
            return tagTopTracks
        } else {
            return coroutineScope {
                val ytGenreDeferred = async(Dispatchers.IO) {
                    val query = if (page == 1) genre else "$genre top hits $page"
                    searchYouTubeGenreTracks(query, 24)
                }
                val mbArtists = runCatching { listenBrainzClient.genreArtists(genre, 12) }.getOrDefault(emptyList())
                currentCoroutineContext().ensureActive()
                val sliceOffset = ((page - 1).coerceAtLeast(0) * 3) % mbArtists.size.coerceAtLeast(1)
                val pageArtists = if (mbArtists.isEmpty()) emptyList() else {
                    (mbArtists.drop(sliceOffset) + mbArtists.take(sliceOffset)).take(4)
                }
                val artistDeferreds = pageArtists.map { artist ->
                    async(Dispatchers.IO) { searchArtistTopTracksYouTube(artist, 6) }
                }
                ytGenreDeferred.await() + artistDeferreds.awaitAll().flatten()
            }
        }

    }

    /** Port of §5.5 Discover More: tag.gettoptracks (fresh random page) +
     *  similar-artists-of-known-genre-artists' top tracks (or a cold-start
     *  tag.gettopartists seed if the user has no known artists in this
     *  genre) + track.getsimilar for a few pool tracks — filtered against
     *  the user's own top-200 all-time history, with an unfiltered fallback
     *  if filtering leaves too few. */
    suspend fun discoverMore(genre: String): List<GeneratedTrack> = coroutineScope {
        val pool = mutableListOf<GeneratedTrack>()
        val profile = try { tasteProfileProvider.get() } catch (e: Exception) { null }

        // 1. Tag top tracks across primary and secondary pages (100% verified genre tracks)
        val page1Deferred = async(Dispatchers.IO) {
            try {
                val d = call(mapOf("method" to "tag.gettoptracks", "tag" to genre.trim(), "limit" to "50", "page" to "1"))
                GenerateJson.normalise(d["tracks"]?.jsonObject?.get("track"))
            } catch (e: Exception) {
                Log.d(TAG, "discoverMore page 1 tag.gettoptracks miss", e)
                emptyList()
            }
        }

        val page2Deferred = async(Dispatchers.IO) {
            try {
                val randomPage = (2..5).random().toString()
                val d = call(mapOf("method" to "tag.gettoptracks", "tag" to genre.trim(), "limit" to "50", "page" to randomPage))
                GenerateJson.normalise(d["tracks"]?.jsonObject?.get("track"))
            } catch (e: Exception) {
                Log.d(TAG, "discoverMore page 2 tag.gettoptracks miss", e)
                emptyList()
            }
        }

        // 2. Tag top artists definitively associated with this genre
        val tagArtistsDeferred = async(Dispatchers.IO) {
            try {
                val d = call(mapOf("method" to "tag.gettopartists", "tag" to genre.trim(), "limit" to "25"))
                GenerateJson.namesOf(d["topartists"]?.jsonObject?.get("artist"))
            } catch (e: Exception) {
                Log.d(TAG, "discoverMore tag.gettopartists miss", e)
                emptyList()
            }
        }

        val page1Tracks = page1Deferred.await()
        val page2Tracks = page2Deferred.await()
        val lfmTagArtists = tagArtistsDeferred.await()
        val tagArtists = lfmTagArtists.ifEmpty {
            runCatching { listenBrainzClient.genreArtists(genre.trim(), 20) }.getOrDefault(emptyList())
        }

        pool += page1Tracks
        pool += page2Tracks
        if (page1Tracks.isEmpty() && page2Tracks.isEmpty()) {
            pool += searchYouTubeGenreTracks("$genre discovery", 28)
        }

        // 3. Prioritize artists in this genre that also appear in the user's taste profile,
        // strictly ensuring NO artists from outside this genre are ever injected!
        val profileArtists = (profile?.topArtistsRaw.orEmpty() +
            profile?.ytMusicFeedRaw.orEmpty().map { it.artist })
            .filter(String::isNotBlank)
            .distinctBy { it.trim().lowercase() }
        val tagArtistsLower = tagArtists.map { it.trim().lowercase() }.toSet()
        val matchingProfileArtists = profileArtists.filter { it.trim().lowercase() in tagArtistsLower }

        val artistSeeds = (matchingProfileArtists.shuffled().take(3) + tagArtists.shuffled().take(6))
            .distinct()
            .take(6)

        val artistTopTracks = artistSeeds.map { artistName ->
            async(Dispatchers.IO) {
                val lfm = try {
                    val page = (1..3).random()
                    val d = call(mapOf("method" to "artist.gettoptracks", "artist" to artistName, "limit" to "6", "page" to page.toString()))
                    GenerateJson.normalise(d["toptracks"]?.jsonObject?.get("track"))
                } catch (e: Exception) {
                    emptyList()
                }
                lfm.ifEmpty { searchArtistTopTracksYouTube(artistName, 5) }
            }
        }.awaitAll().flatten()
        pool += artistTopTracks

        val heardKeys = (profile?.topTracksRaw ?: emptyList()).map { it.key }.toSet()
        val deduped = pool.mergeGenreTrackPopularity()
        val filtered = deduped.filterNot { it.key in heardKeys }
        // Keep this surface genuinely exploratory whenever possible. Only
        // fall back to heard tracks if the provider returned no alternatives.
        val finalPool = filtered.ifEmpty { deduped }

        val affinity = profile?.artistAffinity.orEmpty()
        val ytFeedKeys = profile?.ytMusicFeedRaw?.map { it.key }?.toSet().orEmpty()
        val personalized = finalPool
            .groupBy { track ->
                val artist = track.artist.trim().lowercase()
                ((affinity[artist] ?: 0.0) * 20.0).toInt() +
                    if (track.key in ytFeedKeys) 10 else 0
            }
            .entries
            .sortedByDescending { it.key }
            .flatMap { it.value.shuffled() }

        val allowed = generateRepository.filterRecommendationExclusions(personalized)
        playableGenreTracks(allowed, 35)
    }

    /**
     * Faithful port of §5.4's "Explore This Genre" (_doExploreGenrePlaylist):
     * personalized single-genre playlist scored by taste-profile signals.
     * [sourceBoostArtists] mirrors the original's context-aware source boost
     * (e.g. recently-played artists get +4 when opened from a "recent"
     * context) — optional, empty by default for contexts with no special
     * source framing.
     */
    suspend fun explorePersonalizedGenre(genre: String, sourceBoostArtists: Set<String> = emptySet()): List<GeneratedTrack> = coroutineScope {
        val profile = try { tasteProfileProvider.get() } catch (e: Exception) { null }
        val pool = mutableListOf<GeneratedTrack>()

        val lfmPool = try {
            val page = (1..6).random()
            val d = call(mapOf("method" to "tag.gettoptracks", "tag" to genre, "limit" to "50", "page" to page.toString()))
            GenerateJson.normalise(d["tracks"]?.jsonObject?.get("track"))
        } catch (e: Exception) {
            Log.d(TAG, "explorePersonalizedGenre tag.gettoptracks miss", e)
            emptyList()
        }
        pool += lfmPool

        val knownArtists = (profile?.topArtistsRaw.orEmpty() +
            profile?.ytMusicFeedRaw.orEmpty().map { it.artist })
            .filter(String::isNotBlank)
            .distinctBy { it.trim().lowercase() }
            .shuffled()
            .take(5)
        if (lfmPool.isEmpty()) {
            pool += generateRepository.fetchTagTracks(genre, 30)
            val mbArtists = runCatching { listenBrainzClient.genreArtists(genre, 10) }.getOrDefault(emptyList())
            pool += (mbArtists.shuffled().take(4)).map { artistName ->
                async(Dispatchers.IO) { searchArtistTopTracksYouTube(artistName, 5) }
            }.awaitAll().flatten()
        }
        val similarArtists = knownArtists.map { artistName ->
            async(Dispatchers.IO) {
                try {
                    val sim = call(mapOf("method" to "artist.getsimilar", "artist" to artistName, "limit" to "10"))
                    GenerateJson.namesOf(sim["similarartists"]?.jsonObject?.get("artist"))
                        .shuffled().take(2)
                } catch (e: Exception) {
                    Log.d(TAG, "explorePersonalizedGenre artist.getsimilar miss", e)
                    emptyList()
                }
            }
        }.awaitAll().flatten().distinctBy { it.trim().lowercase() }.take(10)
        pool += similarArtists.map { artistName ->
            async(Dispatchers.IO) {
                try {
                    val d = call(mapOf("method" to "artist.gettoptracks", "artist" to artistName, "limit" to "6"))
                    GenerateJson.normalise(d["toptracks"]?.jsonObject?.get("track"))
                } catch (e: Exception) {
                    Log.d(TAG, "explorePersonalizedGenre similar-artist toptracks miss", e)
                    emptyList()
                }
            }
        }.awaitAll().flatten()

        val deduped = pool.mergeGenreTrackPopularity()
        val normalizedSourceBoostArtists = sourceBoostArtists.map { it.trim().lowercase() }.toSet()

        val scored = deduped.map { track ->
            val artistKey = track.artist.trim().lowercase()
            var score = 0
            score += ((profile?.artistAffinity?.get(artistKey) ?: 0.0) * 18.0).toInt()
            if (profile?.topArtistNames?.contains(artistKey) == true) score += 4
            if (profile?.recentArtists?.contains(artistKey) == true) score += 3
            if (profile?.ytMusicFeedRaw?.any { it.key == track.key } == true) score += 8
            if (artistKey in normalizedSourceBoostArtists) score += 4
            track to score
        }

        val sorted = scored.sortedByDescending { it.second }
            .let { list ->
                // Shuffle within equal-score ties.
                list.groupBy { it.second }.entries.sortedByDescending { it.key }.flatMap { it.value.shuffled() }
            }
            .map { it.first }

        val allowed = generateRepository.filterRecommendationExclusions(sorted)
        playableGenreTracks(allowed, 30)
    }
}
