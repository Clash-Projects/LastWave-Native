package com.lastwave.app.data.repository

import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.ListeningTrackSummary
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.SongPlayStatsSummary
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

    private data class SnapshotKey(
        val legacySize: Int,
        val legacyPlays: Long,
        val legacyDuration: Long,
        val historyCount: Int,
        val newestHistoryMs: Long,
    )

    @Volatile
    private var cachedSnapshot: Pair<SnapshotKey, LocalStats>? = null

    suspend fun load(): LocalStats = withContext(Dispatchers.Default) {
        val legacy = songPlayStatsDao.getAll()
        val history = historyDao.getAll()
        var legacyPlays = 0L
        var legacyDuration = 0L
        for (row in legacy) {
            legacyPlays += row.playCount
            legacyDuration += row.totalPlayTimeMs
        }
        val key = SnapshotKey(
            legacySize = legacy.size,
            legacyPlays = legacyPlays,
            legacyDuration = legacyDuration,
            historyCount = history.size,
            newestHistoryMs = history.firstOrNull()?.listenedAtMillis ?: 0L,
        )
        cachedSnapshot?.let { (prevKey, stats) ->
            if (prevKey == key) return@withContext stats
        }
        aggregateLocalStats(legacy, history).also { cachedSnapshot = key to it }
    }

    suspend fun loadFast(historyLimit: Int = 240): LocalStats = withContext(Dispatchers.Default) {
        val legacy = songPlayStatsDao.getSummaries()
        val listens = historyDao.getTrackSummaries()
        val history = distinctListeningHistory(historyDao.getRecent(historyLimit.coerceAtLeast(1)))
        val legacyByKey = HashMap<String, SongPlayStatsSummary>(legacy.size)
        legacy.forEach { row ->
            val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(row.title, row.artist)
            val key = listeningTrackKey(title, artist)
            val previous = legacyByKey[key]
            legacyByKey[key] = if (previous == null) row.copy(trackKey = key, title = title, artist = artist) else previous.copy(
                totalPlayTimeMs = previous.totalPlayTimeMs + row.totalPlayTimeMs,
                playCount = previous.playCount + row.playCount,
                lastPlayedAtMillis = maxOf(previous.lastPlayedAtMillis, row.lastPlayedAtMillis),
                artworkUrl = previous.artworkUrl ?: row.artworkUrl,
                videoId = previous.videoId ?: row.videoId,
            )
        }
        val listensByKey = HashMap<String, ListeningTrackSummary>(listens.size)
        listens.forEach { row ->
            val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(row.title, row.artist)
            val key = listeningTrackKey(title, artist)
            val previous = listensByKey[key]
            listensByKey[key] = if (previous == null) row.copy(trackKey = key, title = title, artist = artist) else previous.copy(
                playCount = previous.playCount + row.playCount,
                totalPlayTimeMs = previous.totalPlayTimeMs + row.totalPlayTimeMs,
                lastPlayedAtMillis = maxOf(previous.lastPlayedAtMillis, row.lastPlayedAtMillis),
                album = previous.album.ifBlank { row.album },
            )
        }
        val keys = legacyByKey.keys + listensByKey.keys
        val tracks = keys.mapNotNull { key ->
            val old = legacyByKey[key]
            val recent = listensByKey[key]
            val title = old?.title?.takeIf(String::isNotBlank) ?: recent?.title ?: return@mapNotNull null
            val artist = old?.artist?.takeIf(String::isNotBlank) ?: recent?.artist.orEmpty()
            val plays = maxOf(old?.playCount ?: 0L, recent?.playCount ?: 0L)
            if (plays <= 0L) return@mapNotNull null
            HomeTrack(
                name = title,
                artist = artist,
                artworkUrl = old?.artworkUrl,
                timestampMillis = maxOf(old?.lastPlayedAtMillis ?: 0L, recent?.lastPlayedAtMillis ?: 0L).takeIf { it > 0L },
                playCount = plays.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                videoId = old?.videoId,
                album = recent?.album.orEmpty(),
                durationMs = maxOf(old?.totalPlayTimeMs ?: 0L, recent?.totalPlayTimeMs ?: 0L),
            )
        }.sortedByDescending { it.playCount }
        val artistsByKey = HashMap<String, HomeArtistItem>()
        tracks.forEach { track ->
            val key = track.artist.trim().lowercase(Locale.ROOT)
            val previous = artistsByKey[key]
            artistsByKey[key] = if (previous == null) HomeArtistItem(track.artist, track.playCount.toLong(), track.artworkUrl)
            else previous.copy(playCount = previous.playCount + track.playCount, artworkUrl = previous.artworkUrl ?: track.artworkUrl)
        }
        val artists = artistsByKey.values.sortedByDescending { it.playCount }
        val artworkByAlbum = HashMap<String, String>()
        tracks.forEach { track ->
            val album = track.album.trim()
            if (album.isNotBlank() && !track.artworkUrl.isNullOrBlank()) {
                artworkByAlbum.putIfAbsent("${track.artist.trim()}|$album".lowercase(Locale.ROOT), track.artworkUrl)
            }
        }
        val albumsByKey = HashMap<String, HomeAlbum>()
        historyDao.getAlbumSummaries().forEach { row ->
            val (_, artist) = com.lastwave.app.util.cleanScrobbleMetadata("", row.artist)
            val key = "${artist.trim()}|${row.album.trim()}".lowercase(Locale.ROOT)
            val previous = albumsByKey[key]
            albumsByKey[key] = if (previous == null) {
                HomeAlbum(row.album, artist, artworkByAlbum[key], row.playCount)
            } else previous.copy(playCount = previous.playCount + row.playCount)
        }
        val albums = albumsByKey.values.sortedByDescending { it.playCount }
        val knownMs = keys.sumOf { key ->
            maxOf(legacyByKey[key]?.totalPlayTimeMs ?: 0L, listensByKey[key]?.totalPlayTimeMs ?: 0L)
        }
        val lowerBound = keys.any { key ->
            (legacyByKey[key]?.playCount ?: 0L) > 0L && (listensByKey[key]?.playCount ?: 0L) > 0L
        }
        val totalPlays = tracks.sumOf { it.playCount.toLong() }
        LocalStats(
            stats = HomeStats(
                scrobbles = totalPlays,
                trackCount = tracks.size.toLong(),
                artistCount = artists.size.toLong(),
                albumCount = albums.size.toLong(),
                knownListeningSeconds = knownMs / 1_000L,
                countsAreLowerBounds = lowerBound,
            ),
            topTracks = tracks.take(20),
            topArtists = artists.take(20),
            topAlbums = albums.take(20),
            history = history,
            knownListeningMs = knownMs,
            hasLegacyTotals = legacy.any { it.playCount > 0L || it.totalPlayTimeMs > 0L },
        )
    }

    fun observeChanges(): Flow<Unit> = combine(
        historyDao.observeCount(),
        songPlayStatsDao.observeChangeToken(),
    ) { count, token -> count to token }
        .distinctUntilChanged()
        .drop(1)
        .map {
            cachedSnapshot = null
            Unit
        }
}

private fun cleanMemoized(
    memo: HashMap<String, Triple<String, String, String>>,
    rawTitle: String,
    rawArtist: String,
): Triple<String, String, String> {
    val cacheKey = "$rawTitle\u0000$rawArtist"
    return memo.getOrPut(cacheKey) {
        val (title, artist) = com.lastwave.app.util.cleanScrobbleMetadata(rawTitle, rawArtist)
        Triple(title, artist, listeningTrackKey(title, artist))
    }
}

/** ListenBrainz may contain the exact same listen that LastWave recorded locally. */
internal fun distinctListeningHistory(events: List<ListeningHistoryEntity>): List<ListeningHistoryEntity> {
    if (events.isEmpty()) return emptyList()
    val cleanMemo = HashMap<String, Triple<String, String, String>>(minOf(events.size, 2048))
    val seenIds = HashSet<String>(events.size)
    val byListen = LinkedHashMap<Pair<String, Long>, MutableList<ListeningHistoryEntity>>(events.size)
    for (event in events) {
        if (!seenIds.add(event.eventId)) continue
        val (title, artist, key) = cleanMemoized(cleanMemo, event.title, event.artist)
        val normalized = if (title == event.title && artist == event.artist && key == event.trackKey) {
            event
        } else {
            event.copy(trackKey = key, title = title, artist = artist)
        }
        byListen.getOrPut(key to (event.listenedAtMillis / 1000L)) { ArrayList(2) }.add(normalized)
    }
    val deduped = ArrayList<ListeningHistoryEntity>(byListen.size)
    for (sameListen in byListen.values) {
        if (sameListen.size == 1) {
            deduped.add(sameListen[0])
            continue
        }
        val local = sameListen.firstOrNull { it.source == "local" }
        if (local == null) {
            deduped.addAll(sameListen.distinctBy { it.source to it.sourceAccount })
        } else {
            deduped.add(
                local.copy(
                    durationMs = sameListen.maxOf { it.durationMs },
                    album = local.album.ifBlank { sameListen.firstOrNull { it.album.isNotBlank() }?.album.orEmpty() },
                ),
            )
        }
    }
    deduped.sortByDescending { it.listenedAtMillis }
    return deduped
}

internal fun aggregateLocalStats(
    legacy: List<SongPlayStatsEntity>,
    events: List<ListeningHistoryEntity>,
): LocalStatsRepository.LocalStats {
    val history = distinctListeningHistory(events)
    val cleanMemo = HashMap<String, Triple<String, String, String>>(minOf(legacy.size + 64, 1024))
    val legacyByKey = HashMap<String, SongPlayStatsEntity>(legacy.size)
    val legacyGroups = HashMap<String, MutableList<SongPlayStatsEntity>>(legacy.size)
    for (row in legacy) {
        legacyGroups.getOrPut(listeningTrackKey(row.title, row.artist)) { ArrayList(1) }.add(row)
    }
    for ((key, rows) in legacyGroups) {
        val latest = if (rows.size == 1) rows[0] else rows.maxBy { it.lastPlayedAtMillis }
        val (title, artist, _) = cleanMemoized(cleanMemo, latest.title, latest.artist)
        val playCount = if (rows.size == 1) latest.playCount else rows.sumOf { it.playCount }
        val durationMs = if (rows.size == 1) latest.totalPlayTimeMs else rows.sumOf { it.totalPlayTimeMs }
        val art = latest.artworkUrl ?: rows.firstNotNullOfOrNull { it.artworkUrl }
        legacyByKey[key] = latest.copy(title = title, artist = artist, playCount = playCount, totalPlayTimeMs = durationMs, artworkUrl = art)
    }

    val eventsByKey = HashMap<String, MutableList<ListeningHistoryEntity>>(history.size / 2 + 16)
    for (event in history) {
        eventsByKey.getOrPut(event.trackKey) { ArrayList(2) }.add(event)
    }
    val keys = LinkedHashSet<String>(legacyByKey.size + eventsByKey.size)
    keys.addAll(legacyByKey.keys)
    keys.addAll(eventsByKey.keys)

    val tracks = ArrayList<HomeTrack>(keys.size)
    val albumArtByKey = HashMap<String, String>()
    for (key in keys) {
        val old = legacyByKey[key]
        val listens = eventsByKey[key].orEmpty()
        val first = listens.firstOrNull()
        val rawTitle = old?.title?.takeIf(String::isNotBlank) ?: first?.title ?: continue
        val rawArtist = old?.artist?.takeIf(String::isNotBlank) ?: first?.artist.orEmpty()
        val (title, artist, _) = cleanMemoized(cleanMemo, rawTitle, rawArtist)
        // Old aggregates have no event identity: never add the same plays again after import.
        val plays = maxOf(old?.playCount ?: 0, listens.size)
        if (plays <= 0) continue
        val albumName = listens.firstOrNull { it.album.isNotBlank() }?.album.orEmpty()
        val durationMs = listens.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L
        val art = old?.artworkUrl
        if (!art.isNullOrBlank() && albumName.isNotBlank()) {
            albumArtByKey.putIfAbsent("${artist.trim()}|${albumName.trim()}".lowercase(Locale.ROOT), art)
        }
        tracks.add(
            HomeTrack(
                name = title,
                artist = artist,
                artworkUrl = art,
                timestampMillis = maxOf(old?.lastPlayedAtMillis ?: 0L, first?.listenedAtMillis ?: 0L).takeIf { it > 0L },
                playCount = plays,
                videoId = old?.videoId,
                album = albumName,
                durationMs = durationMs,
            ),
        )
    }
    tracks.sortByDescending { it.playCount }

    val artistGroups = HashMap<String, Pair<HomeArtistItem, Long>>()
    for (t in tracks) {
        val aKey = t.artist.trim().lowercase(Locale.ROOT)
        val cur = artistGroups[aKey]
        if (cur == null) {
            artistGroups[aKey] = HomeArtistItem(t.artist, t.playCount.toLong(), t.artworkUrl) to t.playCount.toLong()
        } else {
            val merged = cur.first
            artistGroups[aKey] = merged.copy(
                playCount = cur.second + t.playCount.toLong(),
                artworkUrl = merged.artworkUrl ?: t.artworkUrl,
            ) to (cur.second + t.playCount.toLong())
        }
    }
    val artists = artistGroups.values.map { it.first }.sortedByDescending { it.playCount }

    val albumCounts = HashMap<String, Triple<String, String, Long>>()
    for (event in history) {
        if (event.album.isBlank()) continue
        val albKey = "${event.artist.trim()}|${event.album.trim()}".lowercase(Locale.ROOT)
        val cur = albumCounts[albKey]
        albumCounts[albKey] = if (cur == null) {
            Triple(event.album, event.artist, 1L)
        } else {
            Triple(cur.first, cur.second, cur.third + 1L)
        }
    }
    val albums = albumCounts.entries.map { (albKey, data) ->
        HomeAlbum(data.first, data.second, albumArtByKey[albKey], data.third)
    }.sortedByDescending { it.playCount }

    var knownMs = 0L
    var hasCountsLowerBound = false
    for (key in keys) {
        val old = legacyByKey[key]
        val listens = eventsByKey[key]
        val eventDuration = listens?.sumOf { it.durationMs.coerceAtLeast(0L) } ?: 0L
        knownMs += maxOf(old?.totalPlayTimeMs ?: 0L, eventDuration)
        if (old != null && old.playCount > 0 && !listens.isNullOrEmpty()) hasCountsLowerBound = true
    }
    return LocalStatsRepository.LocalStats(
        stats = HomeStats(
            tracks.sumOf { it.playCount.toLong() },
            tracks.size.toLong(),
            artists.size.toLong(),
            albums.size.toLong(),
            knownListeningSeconds = knownMs / 1000L,
            countsAreLowerBounds = hasCountsLowerBound,
        ),
        topTracks = tracks,
        topArtists = artists,
        topAlbums = albums,
        history = history,
        knownListeningMs = knownMs,
        hasLegacyTotals = legacyByKey.values.any { it.playCount > 0 || it.totalPlayTimeMs > 0L },
    )
}
