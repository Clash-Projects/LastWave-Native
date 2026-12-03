package com.lastwave.app.data.recap

import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.MonthlyRecapSnapshotDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.repository.distinctListeningHistory
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import java.time.YearMonth
import java.time.ZoneId

private const val MIN_QUALIFIED_PLAYS = 5

@Singleton
class RecapRepository @Inject constructor(
    private val historyDao: ListeningHistoryDao,
    private val songPlayStatsDao: SongPlayStatsDao,
    private val snapshotDao: MonthlyRecapSnapshotDao,
    private val json: Json,
) {

    /** Latest completed month ("YYYY-MM") in device-local time. */
    fun currentYearMonth(): String = YearMonth.now(ZoneId.systemDefault()).toString()

    /** Months that have at least one dated listen or a cached snapshot. */
    suspend fun getAvailableRecapMonths(): List<String> =
        withContext(Dispatchers.Default) {
            val snapshotMonths = snapshotDao.getAll().map { it.yearMonth }.toSet()
            (snapshotMonths + historyDao.getAvailableMonths()).sortedDescending()
        }

    /**
     * Computes (and, for closed months, caches) the recap for [yearMonth].
     * Returns null when the month has no qualified listens.
     */
    suspend fun getRecapForMonth(yearMonth: String): MonthlyRecap? =
        withContext(Dispatchers.Default) {
            val (startMillis, endMillis) = monthBounds(yearMonth)
            val events = distinctListeningHistory(historyDao.getInRange(startMillis, endMillis))
            if (events.isEmpty()) return@withContext null

            val snapshot = snapshotDao.get(yearMonth)
            val newestEvent = events.maxOfOrNullBy { it.listenedAtMillis }?.listenedAtMillis ?: 0L
            val isClosed = yearMonth.compareTo(currentYearMonth()) < 0

            val recap = if (isClosed && snapshot != null && snapshot.newestEventAtMillis >= newestEvent) {
                json.decodeFromString<MonthlyRecap>(snapshot.payloadJson)
            } else {
                buildRecap(yearMonth, events)
            }.also { rec ->
                if (isClosed) {
                    snapshotDao.upsert(MonthlyRecapSnapshotEntity(
                        yearMonth = yearMonth,
                        payloadJson = json.encodeToString(rec),
                        generatedAtMillis = System.currentTimeMillis(),
                        eventCount = events.size,
                        newestEventAtMillis = newestEvent,
                    ))
                }
            }
            return@withContext recap
        }

    private fun monthBounds(yearMonth: String): LongArray {
        val ym = YearMonth.parse(yearMonth)
        val zone = ZoneId.systemDefault()
        val start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return longArrayOf(start, end)
    }

    private suspend fun buildRecap(yearMonth: String, events: List<ListeningHistoryEntity>): MonthlyRecap {
        val totalPlays = events.size
        val totalListeningMs = events.sumOf { it.durationMs.coerceAtLeast(0L) }
        val hasZeroDurationRows = events.any { it.durationMs == 0L }

        // ---- Top tracks ----
        val trackGroups = events.groupBy { it.trackKey }
        val topTracks = trackGroups.map { (key, listens) ->
            val rep = listens.first() // events are newest-first
            val stats = songPlayStatsDao.find(key) // artwork fallback only
            RecapTrackRow(
                title = rep.title,
                artist = rep.artist,
                album = rep.album,
                playCount = listens.size,
                listeningMs = listens.sumOf { it.durationMs.coerceAtLeast(0L) },
                artworkUrl = stats?.artworkUrl,
            )
        }.sortedWith(compareByDescending<RecapTrackRow>({ it.playCount }, { it.listeningMs }))
          .take(5)

        // ---- Top artists ----
        val artistGroups = events.groupBy { it.artist.lowercase() }
        val topArtists = artistGroups.map { (_, listens) ->
            val artistPlays = listens.size
            val artwork = listens.asSequence()
                .mapNotNull { songPlayStatsDao.find(it.trackKey)?.artworkUrl }
                .firstOrNull()
            RecapArtistRow(
                name = listens.first().artist,
                playCount = artistPlays,
                listeningMs = listens.sumOf { it.durationMs.coerceAtLeast(0L) },
                playSharePercent = artistPlays * 100.0 / totalPlays,
                artworkUrl = artwork,
            )
        }.sortedWith(compareByDescending<RecapArtistRow>({ it.playCount }, { it.listeningMs }))
          .take(5)

        // ---- Top albums (blank album names grouped under a placeholder) ----
        val albumGroups = events.groupBy {
            val album = it.album.trim()
            "${it.artist.trim().lowercase()}|${if (album.isBlank()) "(Unknown Album)" else album.lowercase()}"
        }
        val topAlbums = albumGroups.map { (_, listens) ->
            RecapAlbumRow(
                name = listens.first().album.trim().ifBlank { "(Unknown Album)" },
                artist = listens.first().artist,
                playCount = listens.size,
                listeningMs = listens.sumOf { it.durationMs.coerceAtLeast(0L) },
            )
        }.sortedWith(compareByDescending<RecapAlbumRow>({ it.playCount }, { it.listeningMs }))
          .take(5)

        return MonthlyRecap(
            yearMonth = yearMonth,
            totalPlays = totalPlays,
            uniqueTracks = trackGroups.size,
            uniqueArtists = artistGroups.size,
            totalListeningMs = totalListeningMs,
            topArtists = topArtists,
            topTracks = topTracks,
            topAlbums = topAlbums,
            hasZeroDurationRows = hasZeroDurationRows,
        )
    }
}
