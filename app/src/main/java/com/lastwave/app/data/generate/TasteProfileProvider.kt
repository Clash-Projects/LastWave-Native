package com.lastwave.app.data.generate

import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.util.ArtistHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TASTE_PROFILE_TTL_MILLIS = 60L * 60 * 1000

/** Builds [TasteProfile] at most once per hour per YouTube Music account. */
@Singleton
class TasteProfileProvider @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val ytMusicAuth: YtMusicAuthManager,
    private val listeningHistoryDao: ListeningHistoryDao,
    private val songPlayStatsDao: SongPlayStatsDao,
) {
    private val mutex = Mutex()
    @Volatile private var cached: TasteProfile? = null
    // Bumped by invalidate() so a load that began before a reset cannot repopulate the cache.
    @Volatile private var generation = 0
    private var cachedForYtAccount: String? = null

    private fun YouTubeMusicTrack.toGeneratedTrack() = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = artworkUrl,
        url = "https://music.youtube.com/watch?v=$videoId",
        album = album,
        isExplicit = isExplicit,
    )

    /** Drops the cached profile, e.g. after Clear all data removed the history it was built from. */
    fun invalidate() {
        generation++
        cached = null
    }

    suspend fun get(forceRefresh: Boolean = false): TasteProfile = mutex.withLock {
        val startedGeneration = generation
        val ytAccountKey = ytMusicAuth.connection.value
            .takeIf { it.isConnected }
            ?.let { "${it.accountName}|${it.connectedAtMillis}|${it.onBehalfOfUser}|${it.authUserIndex}|${it.pageId}" }
            .orEmpty()

        cached?.let {
            if (!forceRefresh && cachedForYtAccount == ytAccountKey &&
                System.currentTimeMillis() - it.builtAtMillis < TASTE_PROFILE_TTL_MILLIS
            ) {
                return@withLock it
            }
        }

        var topTracksRaw: List<GeneratedTrack> = emptyList()
        var recentRaw: List<GeneratedTrack> = emptyList()
        var topArtistsRaw: List<String> = emptyList()
        var ytMusicRecentRaw: List<GeneratedTrack> = emptyList()
        var ytMusicLikedRaw: List<GeneratedTrack> = emptyList()
        var ytMusicFeedRaw: List<GeneratedTrack> = emptyList()
        var localPlayTopTracks: List<GeneratedTrack> = emptyList()
        var localHistoryRecent: List<GeneratedTrack> = emptyList()
        var localHistoryTopTracks: List<GeneratedTrack> = emptyList()
        var localArtists: List<String> = emptyList()

        coroutineScope {
            val ytTasteDeferred = async(Dispatchers.IO) {
                runCatching { innerTube.fetchTasteSignals() }.getOrNull()
            }
            val playStatsDeferred = async(Dispatchers.IO) {
                runCatching { songPlayStatsDao.getAll() }.getOrDefault(emptyList())
            }
            val historyDeferred = async(Dispatchers.IO) {
                runCatching { listeningHistoryDao.getRecent(80) }.getOrDefault(emptyList())
            }
            val historySummariesDeferred = async(Dispatchers.IO) {
                runCatching { listeningHistoryDao.getTrackSummaries() }.getOrDefault(emptyList())
            }
            val ytTaste = ytTasteDeferred.await()
            ytMusicRecentRaw = ytTaste?.recentTracks.orEmpty().map { it.toGeneratedTrack() }
            ytMusicLikedRaw = ytTaste?.likedTracks.orEmpty().map { it.toGeneratedTrack() }
            ytMusicFeedRaw = ytTaste?.feedTracks.orEmpty().map { it.toGeneratedTrack() }

            val playStats = playStatsDeferred.await()
            val statsByKey = HashMap<String, SongPlayStatsEntity>(playStats.size * 2)
            fun indexStat(key: String, stat: SongPlayStatsEntity) {
                val existing = statsByKey[key]
                if (existing == null || (existing.videoId.isNullOrBlank() && !stat.videoId.isNullOrBlank())) {
                    statsByKey[key] = stat
                }
            }
            for (stat in playStats) {
                indexStat(stat.trackKey, stat)
                indexStat(listeningTrackKey(stat.title, stat.artist), stat)
            }
            fun watchUrl(videoId: String?): String =
                videoId?.takeIf(String::isNotBlank)?.let { "https://music.youtube.com/watch?v=$it" }.orEmpty()

            localPlayTopTracks = playStats
                .filter { it.playCount > 0 || it.totalPlayTimeMs > 0L || it.lastPlayedAtMillis > 0L }
                .sortedByDescending { it.playCount }
                .take(50)
                .map {
                    GeneratedTrack(
                        name = it.title,
                        artist = it.artist,
                        artworkUrl = it.artworkUrl,
                        url = watchUrl(it.videoId),
                        playcount = it.playCount.toLong(),
                    )
                }

            localHistoryRecent = historyDeferred.await().map {
                val stat = statsByKey[it.trackKey] ?: statsByKey[listeningTrackKey(it.title, it.artist)]
                GeneratedTrack(
                    name = it.title,
                    artist = it.artist,
                    artworkUrl = stat?.artworkUrl,
                    url = watchUrl(stat?.videoId?.takeIf(String::isNotBlank) ?: it.videoId),
                    album = it.album,
                )
            }
            val historySummaries = historySummariesDeferred.await()
            localHistoryTopTracks = historySummaries.sortedByDescending { it.playCount }.take(50).map {
                val stat = statsByKey[it.trackKey] ?: statsByKey[listeningTrackKey(it.title, it.artist)]
                GeneratedTrack(
                    name = it.title,
                    artist = it.artist,
                    artworkUrl = stat?.artworkUrl,
                    url = watchUrl(stat?.videoId?.takeIf(String::isNotBlank) ?: it.videoId),
                    album = it.album,
                    playcount = it.playCount,
                )
            }
            val artistCounts = HashMap<String, Pair<String, Long>>()
            for (row in historySummaries) {
                val primary = ArtistHelper.primaryArtist(row.artist).ifBlank { row.artist }.trim()
                if (primary.isNotBlank()) {
                    val key = primary.lowercase()
                    val previous = artistCounts[key]
                    artistCounts[key] = (previous?.first ?: primary) to ((previous?.second ?: 0L) + row.playCount)
                }
            }
            localArtists = artistCounts.values.sortedByDescending { it.second }.take(30).map { it.first }
        }

        val hasPersonalSignals = ytMusicRecentRaw.isNotEmpty() ||
            ytMusicLikedRaw.isNotEmpty() || ytMusicFeedRaw.isNotEmpty() ||
            localPlayTopTracks.isNotEmpty() || localHistoryRecent.isNotEmpty()

        // No listening yet (fresh install or guest): seed from YouTube Music's global chart.
        if (!hasPersonalSignals) {
            val chart = runCatching { innerTube.fetchCharts() }.getOrDefault(emptyList())
                .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
                .take(50)
                .map { GeneratedTrack(name = it.title, artist = it.artist, artworkUrl = it.artworkUrl, album = it.album) }
            topTracksRaw = chart
            recentRaw = chart
            topArtistsRaw = chart.map { it.artist.trim() }.distinctBy { it.lowercase() }.take(30)
        }

        val localOrChartTop = (topTracksRaw + localPlayTopTracks + localHistoryTopTracks).distinctBy { it.key }
        val localOrChartRecent = (recentRaw + localHistoryRecent).distinctBy { it.key }
        val localOrChartTopArtists = (topArtistsRaw + localArtists).distinctBy { it.lowercase() }
        val ytArtistNames = (ytMusicRecentRaw + ytMusicLikedRaw + ytMusicFeedRaw)
            .filter { it.artist.isNotBlank() }
            .groupingBy { it.artist.trim() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
        topArtistsRaw = (localOrChartTopArtists + ytArtistNames.take(8))
            .distinctBy { it.lowercase() }

        // YT Music supplements historical/local profile with bounded samples.
        topTracksRaw = (localOrChartTop + ytMusicLikedRaw.take(8)).distinctBy { it.key }
        recentRaw = (localOrChartRecent + ytMusicRecentRaw.take(10)).distinctBy { it.key }

        val affinity = mutableMapOf<String, Double>()
        fun addAffinity(artist: String, amount: Double) {
            val key = artist.trim().lowercase()
            if (key.isNotBlank()) affinity[key] = (affinity[key] ?: 0.0) + amount
        }
        localOrChartTopArtists.take(30).forEachIndexed { index, artist ->
            addAffinity(artist, 1.45 / (1.0 + index / 12.0))
        }
        localOrChartRecent.take(50).forEachIndexed { index, track ->
            addAffinity(track.artist, 1.30 / (1.0 + index / 14.0))
        }
        val maxTrackPlaycount = localOrChartTop
            .mapNotNull { it.playcount }
            .maxOrNull()
            ?.takeIf { it > 0L }
            ?: 0L
        localOrChartTop.take(50).forEachIndexed { index, track ->
            val playSignal = if (maxTrackPlaycount > 0L) {
                (track.playcount ?: 0L).toDouble() / maxTrackPlaycount.toDouble()
            } else 0.0
            addAffinity(
                track.artist,
                (0.75 + playSignal.coerceIn(0.0, 1.0) * 0.9) / (1.0 + index / 18.0),
            )
        }
        val ytAffinity = mutableMapOf<String, Double>()
        fun addYtAffinity(artist: String, amount: Double) {
            val key = artist.trim().lowercase()
            if (key.isNotBlank()) ytAffinity[key] = (ytAffinity[key] ?: 0.0) + amount
        }
        ytMusicRecentRaw.forEachIndexed { index, track ->
            addYtAffinity(track.artist, 0.48 / (1.0 + index / 12.0))
        }
        ytMusicLikedRaw.forEachIndexed { index, track ->
            addYtAffinity(track.artist, 0.32 / (1.0 + index / 16.0))
        }
        ytMusicFeedRaw.forEachIndexed { index, track ->
            addYtAffinity(track.artist, 0.38 / (1.0 + index / 18.0))
        }
        ytAffinity.forEach { (artist, value) ->
            addAffinity(artist, value.coerceAtMost(1.4))
        }
        val maxAffinity = affinity.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        val normalizedAffinity = affinity.mapValues { (_, value) -> (value / maxAffinity).coerceIn(0.0, 1.0) }

        val topTrackKeys = (topTracksRaw + ytMusicLikedRaw + localPlayTopTracks).map { it.key }.toSet()
        val recentTrackKeys = (recentRaw + ytMusicRecentRaw + localHistoryRecent).map { it.key }.toSet()
        val profile = TasteProfile(
            topTrackKeys = topTrackKeys,
            recentTrackKeys = recentTrackKeys,
            topTracksRaw = topTracksRaw,
            recentTracksRaw = recentRaw,
            topArtistsRaw = topArtistsRaw,
            builtAtMillis = System.currentTimeMillis(),
            artistAffinity = normalizedAffinity,
            ytMusicRecentRaw = ytMusicRecentRaw,
            ytMusicLikedRaw = ytMusicLikedRaw,
            ytMusicFeedRaw = ytMusicFeedRaw,
            hasPersonalSignals = hasPersonalSignals,
        )
        val currentYtAccountKey = ytMusicAuth.connection.value
            .takeIf { it.isConnected }
            ?.let { "${it.accountName}|${it.connectedAtMillis}|${it.onBehalfOfUser}|${it.authUserIndex}|${it.pageId}" }
            .orEmpty()
        if (startedGeneration == generation && currentYtAccountKey == ytAccountKey) {
            cached = profile
            cachedForYtAccount = ytAccountKey
        }
        profile
    }
}
