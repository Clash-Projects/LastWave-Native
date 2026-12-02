package com.lastwave.app.data.repository

import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Saved playlists and downloads describe a library, not listening activity. */
@Singleton
class LocalStatsRepository @Inject constructor(
    private val songPlayStatsDao: SongPlayStatsDao,
    private val historyDao: ListeningHistoryDao,
) {
    data class LocalStats(
        val stats: HomeStats,
        val topTracks: List<HomeTrack>,
        val topArtists: List<HomeArtistItem>,
        val topAlbums: List<HomeAlbum>,
        val history: List<ListeningHistoryEntity> = emptyList(),
        val knownListeningMs: Long = 0L,
        val hasLegacyTotals: Boolean = false,
    )

    suspend fun load(): LocalStats = withContext(Dispatchers.Default) {
        aggregateLocalStats(songPlayStatsDao.getAll(), historyDao.getAll())
    }

    fun observeChanges(): Flow<Unit> = combine(
        historyDao.observeCount(),
        songPlayStatsDao.observeChangeToken(),
    ) { count, token -> count to token }
        .distinctUntilChanged()
        .drop(1)
        .map { Unit }
}

/** ListenBrainz may contain the exact same listen that LastWave recorded locally. */
internal fun distinctListeningHistory(events: List<ListeningHistoryEntity>): List<ListeningHistoryEntity> {
    return events.distinctBy { it.eventId }
        .map {
            val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(it.title, it.artist)
            it.copy(trackKey = listeningTrackKey(title, artist), title = title, artist = artist)
        }
        .groupBy { it.trackKey to it.listenedAtMillis / 1000L }.values.flatMap { sameListen ->
            val local = sameListen.firstOrNull { it.source == "local" }
            if (local == null) sameListen.distinctBy { it.source to it.sourceAccount }
            else listOf(local.copy(
                durationMs = sameListen.maxOf { it.durationMs },
                album = local.album.ifBlank { sameListen.firstOrNull { it.album.isNotBlank() }?.album.orEmpty() },
            ))
        }.sortedByDescending { it.listenedAtMillis }
}

internal fun aggregateLocalStats(
    legacy: List<SongPlayStatsEntity>,
    events: List<ListeningHistoryEntity>,
): LocalStatsRepository.LocalStats {
    val history = distinctListeningHistory(events)
    val legacyByKey = legacy.groupBy { listeningTrackKey(it.title, it.artist) }.mapValues { (_, rows) ->
        val latest = rows.maxBy { it.lastPlayedAtMillis }
        val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(latest.title, latest.artist)
        latest.copy(title = title, artist = artist,
            playCount = rows.sumOf { it.playCount },
            totalPlayTimeMs = rows.sumOf { it.totalPlayTimeMs },
            artworkUrl = latest.artworkUrl ?: rows.firstNotNullOfOrNull { it.artworkUrl })
    }
    val eventsByKey = history.groupBy { it.trackKey }
    val keys = legacyByKey.keys + eventsByKey.keys
    val tracks = keys.mapNotNull { key ->
        val old = legacyByKey[key]
        val listens = eventsByKey[key].orEmpty()
        val first = listens.firstOrNull()
        val rawTitle = old?.title?.takeIf(String::isNotBlank) ?: first?.title ?: return@mapNotNull null
        val rawArtist = old?.artist?.takeIf(String::isNotBlank) ?: first?.artist.orEmpty()
        val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(rawTitle, rawArtist)
        // Old aggregates have no event identity: never add the same plays again after import.
        val plays = maxOf(old?.playCount ?: 0, listens.size)
        if (plays <= 0 && (old?.totalPlayTimeMs ?: 0L) <= 0L) return@mapNotNull null
        HomeTrack(title, artist, old?.artworkUrl,
            maxOf(old?.lastPlayedAtMillis ?: 0L, first?.listenedAtMillis ?: 0L).takeIf { it > 0L },
            plays, videoId = old?.videoId)
    }.sortedByDescending { it.playCount }
    val artists = tracks.groupBy { it.artist.trim().lowercase(Locale.ROOT) }.values.map { rows ->
        HomeArtistItem(rows.first().artist, rows.sumOf { it.playCount.toLong() }, rows.firstNotNullOfOrNull { it.artworkUrl })
    }.sortedByDescending { it.playCount }
    val albums = history.filter { it.album.isNotBlank() }.groupBy {
        "${it.artist.trim()}|${it.album.trim()}".lowercase(Locale.ROOT)
    }.values.map { rows -> HomeAlbum(rows.first().album, rows.first().artist, playCount = rows.size.toLong()) }
        .sortedByDescending { it.playCount }
    val knownMs = keys.sumOf { key -> maxOf(
        legacyByKey[key]?.totalPlayTimeMs ?: 0L,
        eventsByKey[key].orEmpty().sumOf { it.durationMs.coerceAtLeast(0L) },
    ) }
    return LocalStatsRepository.LocalStats(
        stats = HomeStats(tracks.sumOf { it.playCount.toLong() }, tracks.size.toLong(), artists.size.toLong(), albums.size.toLong(), knownListeningSeconds = knownMs / 1000L,
            countsAreLowerBounds = legacyByKey.any { (key, old) -> old.playCount > 0 && eventsByKey[key].orEmpty().isNotEmpty() }),
        topTracks = tracks, topArtists = artists, topAlbums = albums, history = history,
        knownListeningMs = knownMs,
        hasLegacyTotals = legacyByKey.values.any { it.playCount > 0 || it.totalPlayTimeMs > 0L },
    )
}
