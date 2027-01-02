package com.lastwave.app.data.repository

import com.lastwave.app.data.local.db.ListeningAlbumSummary
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.ListeningTrackSummary
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.SongPlayStatsSummary
import com.lastwave.app.data.local.db.listeningTrackKey
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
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
        val undatedPlayCount: Long = 0L,
    ) {
        val listeningSummary: LocalListeningSummary
            get() = LocalListeningSummary(stats.scrobbles, stats.trackCount, undatedPlayCount, stats.countsAreLowerBounds)
    }

    private data class SnapshotKey(
        val revision: Long,
        val legacySize: Int,
        val legacyPlays: Long,
        val legacyDuration: Long,
        val historyCount: Int,
        val newestHistoryMs: Long,
    )

    private data class FastSnapshotKey(
        val revision: Long,
        val historyLimit: Int,
        val legacySize: Int,
        val legacyPlays: Long,
        val legacyDuration: Long,
        val listensSize: Int,
        val listensPlays: Long,
        val listensDuration: Long,
        val listeningTimeMs: Long,
        val albumsSize: Int,
        val historySize: Int,
        val newestHistoryMs: Long,
    )

    private data class SummarySnapshotKey(
        val revision: Long,
        val legacySize: Int,
        val legacyPlays: Long,
        val listensSize: Int,
        val listensPlays: Long,
    )

    private val cacheRevision = AtomicLong()

    @Volatile
    private var cachedSnapshot: Pair<SnapshotKey, LocalStats>? = null

    @Volatile
    private var cachedFastSnapshot: Pair<FastSnapshotKey, LocalStats>? = null

    @Volatile
    private var cachedSummarySnapshot: Pair<SummarySnapshotKey, LocalListeningSummary>? = null

    suspend fun load(): LocalStats = withContext(Dispatchers.Default) {
        val revision = cacheRevision.get()
        val legacy = songPlayStatsDao.getAll()
        val history = historyDao.getAll()
        var legacyPlays = 0L
        var legacyDuration = 0L
        for (row in legacy) {
            legacyPlays += row.playCount
            legacyDuration += row.totalPlayTimeMs
        }
        val key = SnapshotKey(
            revision = revision,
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
        val revision = cacheRevision.get()
        val clampedLimit = historyLimit.coerceAtLeast(1)
        val (snapshot, listeningTimeMs) = coroutineScope {
            val legacyDef = async { songPlayStatsDao.getSummaries() }
            val listensDef = async { historyDao.getTrackSummaries() }
            val albumsDef = async { historyDao.getAlbumSummaries() }
            val recentDef = async { historyDao.getRecent(clampedLimit) }
            val timeDef = async { historyDao.getListeningTimeMs() }
            Quad4(legacyDef.await(), listensDef.await(), albumsDef.await(), recentDef.await()) to timeDef.await()
        }
        val (legacy, listens, albumSummaries, rawRecent) = snapshot
        val key = FastSnapshotKey(
            revision = revision,
            historyLimit = clampedLimit,
            legacySize = legacy.size,
            legacyPlays = legacy.sumOf { it.playCount },
            legacyDuration = legacy.sumOf { it.totalPlayTimeMs },
            listensSize = listens.size,
            listensPlays = listens.sumOf { it.playCount },
            listensDuration = listens.sumOf { it.totalPlayTimeMs },
            listeningTimeMs = listeningTimeMs,
            albumsSize = albumSummaries.size,
            historySize = rawRecent.size,
            newestHistoryMs = rawRecent.firstOrNull()?.listenedAtMillis ?: 0L,
        )
        cachedFastSnapshot?.let { (prevKey, stats) ->
            if (prevKey == key) return@withContext stats
        }
        val history = distinctListeningHistory(rawRecent)
        buildStatsFromSummaries(legacy, listens, albumSummaries, history, listeningTimeMs = listeningTimeMs)
            .also { cachedFastSnapshot = key to it }
    }

    /** Lifetime summary without album totals, recent-row fetches, or listening-time scans. */
    suspend fun loadListeningSummary(): LocalListeningSummary = withContext(Dispatchers.Default) {
        val revision = cacheRevision.get()
        val (legacy, listens) = coroutineScope {
            val legacyDef = async { songPlayStatsDao.getSummaries() }
            val listensDef = async { historyDao.getTrackSummaries() }
            legacyDef.await() to listensDef.await()
        }
        val key = SummarySnapshotKey(
            revision = revision,
            legacySize = legacy.size,
            legacyPlays = legacy.sumOf { it.playCount },
            listensSize = listens.size,
            listensPlays = listens.sumOf { it.playCount },
        )
        cachedSummarySnapshot?.let { (prevKey, summary) ->
            if (prevKey == key) return@withContext summary
        }
        val (legacyByKey, listensByKey) = mergeSummaryMaps(legacy, listens)
        val keys = legacyByKey.keys + listensByKey.keys
        val tracks = buildTracksFromMaps(keys, legacyByKey, listensByKey)
        val lowerBound = keys.any { k ->
            (legacyByKey[k]?.playCount ?: 0L) > 0L && (listensByKey[k]?.playCount ?: 0L) > 0L
        }
        LocalListeningSummary(
            playCount = tracks.sumOf { it.playCount.toLong() },
            trackCount = tracks.size.toLong(),
            undatedPlayCount = keys.sumOf { k ->
                ((legacyByKey[k]?.playCount ?: 0L) - (listensByKey[k]?.playCount ?: 0L)).coerceAtLeast(0L)
            },
            countsAreLowerBounds = lowerBound,
        ).also { cachedSummarySnapshot = key to it }
    }

    data class StatsScreenData(
        val history: List<ListeningHistoryEntity>,
        val artworkByTrackKey: Map<String, String>,
    )

    /** Dated ranges need neither lifetime GROUP BY scans nor years of imported listens. */
    suspend fun loadStatsScreenData(sinceMillis: Long, source: String? = null, account: String? = null): StatsScreenData = withContext(Dispatchers.Default) {
        val history = historyDao.getTimelineEvents(sinceMillis, source, account)
        val artwork = if (history.isEmpty()) emptyMap() else {
            val keys = history.map { it.trackKey }.distinct()
            // Stay below SQLite's bind-parameter limit on older Android releases.
            keys.chunked(900).flatMap { songPlayStatsDao.findByTrackKeys(it) }
                .mapNotNull { row -> row.artworkUrl?.let { listeningTrackKey(row.title, row.artist) to it } }
                .toMap()
        }
        StatsScreenData(history, artwork)
    }

    /** Indexed per-track lookup for Details & Audio Specs without scanning full tables. */
    suspend fun loadTrackStats(title: String, artist: String): Pair<Int, Long?> = withContext(Dispatchers.Default) {
        val (cleanTitle, cleanArtist) = com.lastwave.app.util.cleanScrobbleMetadata(title, artist)
        val rawKey = "${title.trim()}|${artist.trim()}".lowercase(Locale.ROOT)
        val cleanKey = listeningTrackKey(cleanTitle, cleanArtist)
        val keys = listOf(cleanKey, rawKey).filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty()) return@withContext 0 to null
        val (legacyRows, events) = coroutineScope {
            val legacyDef = async { songPlayStatsDao.findByTrackKeys(keys) }
            val historyDef = async { historyDao.findByTrackKeys(keys) }
            legacyDef.await() to historyDef.await()
        }
        val deduped = distinctListeningHistory(events)
        val legacyPlays = legacyRows.sumOf { it.playCount }
        val legacyLast = legacyRows.maxOfOrNull { it.lastPlayedAtMillis } ?: 0L
        val eventLast = deduped.maxOfOrNull { it.listenedAtMillis } ?: 0L
        val plays = maxOf(legacyPlays, deduped.size)
        val lastPlayed = maxOf(legacyLast, eventLast).takeIf { it > 0L }
        plays to lastPlayed
    }

    /** Period-window track rankings for Local mode without scanning full history. */
    suspend fun loadPeriodTracks(sinceMillis: Long, limit: Int = 20): List<HomeTrack> = withContext(Dispatchers.Default) {
        val (legacy, listens) = coroutineScope {
            val legacyDef = async { songPlayStatsDao.getSummariesSince(sinceMillis) }
            val listensDef = async { historyDao.getTrackSummariesSince(sinceMillis) }
            legacyDef.await() to listensDef.await()
        }
        mergeSummaryTracks(legacy, listens).take(limit)
    }

    /** SQL summary for a single scrobble source (e.g. 'listenbrainz') enriched with local metadata. */
    suspend fun loadSourceSummary(source: String, historyLimit: Int = 2000, account: String? = null): LocalStats = withContext(Dispatchers.Default) {
        val (legacyArt, listens, albumSummaries, recentRaw) = coroutineScope {
            val artDef = async { songPlayStatsDao.getSummaries() }
            val listensDef = async { historyDao.getTrackSummariesForSource(source, account) }
            val albumsDef = async { historyDao.getAlbumSummariesForSource(source, account) }
            val recentDef = async { historyDao.getRecentForSource(source, historyLimit.coerceAtLeast(1), account) }
            Quad4(artDef.await(), listensDef.await(), albumsDef.await(), recentDef.await())
        }
        val legacyArtOnly = legacyArt.map { it.copy(playCount = 0L, totalPlayTimeMs = 0L, lastPlayedAtMillis = 0L) }
        buildStatsFromSummaries(
            legacyArtOnly,
            listens,
            albumSummaries,
            distinctListeningHistory(recentRaw, singleAccount = account != null),
            maxRankings = 50,
        )
    }

    private fun buildStatsFromSummaries(
        legacy: List<SongPlayStatsSummary>,
        listens: List<ListeningTrackSummary>,
        albumSummaries: List<ListeningAlbumSummary>,
        history: List<ListeningHistoryEntity>,
        maxRankings: Int = 20,
        listeningTimeMs: Long? = null,
    ): LocalStats {
        val (legacyByKey, listensByKey) = mergeSummaryMaps(legacy, listens)
        val keys = legacyByKey.keys + listensByKey.keys
        val tracks = buildTracksFromMaps(keys, legacyByKey, listensByKey)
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
        albumSummaries.forEach { row ->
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
        return LocalStats(
            stats = HomeStats(
                scrobbles = totalPlays,
                trackCount = tracks.size.toLong(),
                artistCount = artists.size.toLong(),
                albumCount = albums.size.toLong(),
                // Legacy per-track counters also include partial plays and old imports.
                // The timer must use the same dated events as Listening Stats.
                knownListeningSeconds = (listeningTimeMs ?: knownMs) / 1_000L,
                countsAreLowerBounds = lowerBound,
            ),
            topTracks = tracks.take(maxRankings),
            topArtists = artists.take(50),
            topAlbums = albums.take(maxRankings),
            history = history,
            knownListeningMs = knownMs,
            hasLegacyTotals = legacy.any { it.playCount > 0L || it.totalPlayTimeMs > 0L },
            undatedPlayCount = keys.sumOf { key ->
                ((legacyByKey[key]?.playCount ?: 0L) - (listensByKey[key]?.playCount ?: 0L)).coerceAtLeast(0L)
            },
        )
    }

    private fun mergeSummaryMaps(
        legacy: List<SongPlayStatsSummary>,
        listens: List<ListeningTrackSummary>,
    ): Pair<Map<String, SongPlayStatsSummary>, Map<String, ListeningTrackSummary>> {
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
                videoId = previous.videoId ?: row.videoId,
            )
        }
        return legacyByKey to listensByKey
    }

    private fun mergeSummaryTracks(
        legacy: List<SongPlayStatsSummary>,
        listens: List<ListeningTrackSummary>,
    ): List<HomeTrack> {
        val (legacyByKey, listensByKey) = mergeSummaryMaps(legacy, listens)
        return buildTracksFromMaps(legacyByKey.keys + listensByKey.keys, legacyByKey, listensByKey)
    }

    private fun buildTracksFromMaps(
        keys: Set<String>,
        legacyByKey: Map<String, SongPlayStatsSummary>,
        listensByKey: Map<String, ListeningTrackSummary>,
    ): List<HomeTrack> = keys.mapNotNull { key ->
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
            videoId = old?.videoId ?: recent?.videoId,
            album = recent?.album.orEmpty(),
            durationMs = maxOf(old?.totalPlayTimeMs ?: 0L, recent?.totalPlayTimeMs ?: 0L),
        )
    }.sortedByDescending { it.playCount }

    private data class Quad4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun invalidate() {
        // Loads already in flight keep their old revision and cannot be reused after an import.
        cacheRevision.incrementAndGet()
        cachedSnapshot = null
        cachedFastSnapshot = null
        cachedSummarySnapshot = null
    }

    fun observeChanges(): Flow<Unit> = combine(
        historyDao.observeCount(),
        songPlayStatsDao.observeChangeToken(),
    ) { _, _ ->
        // Room also emits equal counts when a matched import enriches videoId or duration.
        invalidate()
    }.drop(1)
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
internal fun distinctListeningHistory(
    events: List<ListeningHistoryEntity>,
    singleAccount: Boolean = false,
): List<ListeningHistoryEntity> {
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
            deduped.addAll(sameListen.distinctBy { if (singleAccount) it.source else it.source to it.sourceAccount })
        } else {
            deduped.add(
                local.copy(
                    durationMs = sameListen.maxOf { it.durationMs },
                    album = local.album.ifBlank { sameListen.firstOrNull { it.album.isNotBlank() }?.album.orEmpty() },
                    videoId = local.videoId ?: sameListen.firstNotNullOfOrNull { it.videoId },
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
        legacyByKey[key] = latest.copy(
            title = title, artist = artist, playCount = playCount, totalPlayTimeMs = durationMs, artworkUrl = art,
            videoId = latest.videoId ?: rows.firstNotNullOfOrNull { it.videoId },
        )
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
                videoId = old?.videoId ?: listens.firstNotNullOfOrNull { it.videoId },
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
        undatedPlayCount = keys.sumOf { key ->
            ((legacyByKey[key]?.playCount ?: 0).toLong() - eventsByKey[key].orEmpty().size).coerceAtLeast(0L)
        },
    )
}
