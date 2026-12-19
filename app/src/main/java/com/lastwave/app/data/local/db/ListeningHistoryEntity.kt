package com.lastwave.app.data.local.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import java.util.Locale

/** One qualified listen, keyed by its source, account and original start time. */
@Entity(tableName = "listening_history", indices = [Index("listenedAtMillis"), Index("trackKey")])
data class ListeningHistoryEntity(
    @PrimaryKey val eventId: String,
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val listenedAtMillis: Long,
    val durationMs: Long = 0L,
    val source: String = "local",
    val sourceAccount: String = "",
)

data class ListeningTrackSummary(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val playCount: Long,
    val totalPlayTimeMs: Long,
    val lastPlayedAtMillis: Long,
)

data class ListeningAlbumSummary(
    val album: String,
    val artist: String,
    val playCount: Long,
)

fun listeningTrackKey(title: String, artist: String): String {
    val (cleanTitle, cleanArtist) = com.lastwave.app.util.cleanScrobbleMetadata(title, artist)
    return "${cleanTitle.trim()}|${cleanArtist.trim()}".lowercase(Locale.ROOT)
}

fun listeningEventId(source: String, account: String, timestampMs: Long, key: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("$source\u0000$account\u0000$timestampMs\u0000$key".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

@Dao
interface ListeningHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(listens: List<ListeningHistoryEntity>): List<Long>

    @Query("SELECT * FROM listening_history ORDER BY listenedAtMillis DESC")
    suspend fun getAll(): List<ListeningHistoryEntity>

    @Query(
        "SELECT * FROM listening_history WHERE listenedAtMillis >= :startInclusiveMs AND listenedAtMillis < :endExclusiveMs ORDER BY listenedAtMillis DESC",
    )
    suspend fun getInRange(startInclusiveMs: Long, endExclusiveMs: Long): List<ListeningHistoryEntity>

    @Query("SELECT * FROM listening_history WHERE trackKey IN (:keys) ORDER BY listenedAtMillis DESC")
    suspend fun findByTrackKeys(keys: List<String>): List<ListeningHistoryEntity>

    @Query("SELECT DISTINCT trackKey FROM listening_history")
    suspend fun getAllTrackKeys(): List<String>

    @Query("SELECT trackKey || '|' || (listenedAtMillis / 1000) AS eventId, trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(listenedAtMillis) AS listenedAtMillis, MAX(durationMs) AS durationMs, MAX(source) AS source, MAX(sourceAccount) AS sourceAccount FROM listening_history WHERE listenedAtMillis >= :sinceMillis AND (:source IS NULL OR source = :source) GROUP BY trackKey, listenedAtMillis / 1000 ORDER BY listenedAtMillis DESC")
    suspend fun getTimelineEvents(sinceMillis: Long = 0L, source: String? = null): List<ListeningHistoryEntity>

    /** Same dated listens and missing-duration rules as Listening Stats, without loading the timeline. */
    @Query("""
        WITH timeline AS (
            SELECT trackKey, MAX(durationMs) AS durationMs
            FROM listening_history GROUP BY trackKey, listenedAtMillis / 1000
        ), latestKnown AS (
            SELECT trackKey, MAX(listenedAtMillis) AS atMillis
            FROM listening_history WHERE durationMs > 0 GROUP BY trackKey
        ), known AS (
            SELECT history.trackKey, MAX(history.durationMs) AS durationMs
            FROM listening_history AS history JOIN latestKnown
            ON history.trackKey = latestKnown.trackKey AND history.listenedAtMillis = latestKnown.atMillis
            GROUP BY history.trackKey
        )
        SELECT COALESCE(SUM(CASE WHEN timeline.durationMs > 0 THEN timeline.durationMs
            ELSE COALESCE(known.durationMs, 210000) END), 0)
        FROM timeline LEFT JOIN known ON timeline.trackKey = known.trackKey
    """)
    suspend fun getListeningTimeMs(): Long

    @Query("SELECT * FROM listening_history ORDER BY listenedAtMillis DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<ListeningHistoryEntity>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs, MAX(listenedAtMillis) AS lastPlayedAtMillis FROM (SELECT trackKey, listenedAtMillis / 1000 AS listenedSecond, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(durationMs) AS durationMs, MAX(listenedAtMillis) AS listenedAtMillis FROM listening_history GROUP BY trackKey, listenedSecond) GROUP BY trackKey")
    suspend fun getTrackSummaries(): List<ListeningTrackSummary>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs, MAX(listenedAtMillis) AS lastPlayedAtMillis FROM (SELECT trackKey, listenedAtMillis / 1000 AS listenedSecond, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(durationMs) AS durationMs, MAX(listenedAtMillis) AS listenedAtMillis FROM listening_history WHERE listenedAtMillis >= :sinceMillis GROUP BY trackKey, listenedSecond) GROUP BY trackKey")
    suspend fun getTrackSummariesSince(sinceMillis: Long): List<ListeningTrackSummary>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs, MAX(listenedAtMillis) AS lastPlayedAtMillis FROM (SELECT trackKey, listenedAtMillis / 1000 AS listenedSecond, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(durationMs) AS durationMs, MAX(listenedAtMillis) AS listenedAtMillis FROM listening_history WHERE source = :source GROUP BY trackKey, listenedSecond) GROUP BY trackKey")
    suspend fun getTrackSummariesForSource(source: String): List<ListeningTrackSummary>

    @Query("SELECT MAX(album) AS album, MAX(artist) AS artist, COUNT(*) AS playCount FROM (SELECT lower(trim(album)) AS albumKey, lower(trim(artist)) AS artistKey, listenedAtMillis / 1000 AS listenedSecond, MAX(album) AS album, MAX(artist) AS artist FROM listening_history WHERE trim(album) != '' GROUP BY albumKey, artistKey, listenedSecond) GROUP BY albumKey, artistKey")
    suspend fun getAlbumSummaries(): List<ListeningAlbumSummary>

    @Query("SELECT MAX(album) AS album, MAX(artist) AS artist, COUNT(*) AS playCount FROM (SELECT lower(trim(album)) AS albumKey, lower(trim(artist)) AS artistKey, listenedAtMillis / 1000 AS listenedSecond, MAX(album) AS album, MAX(artist) AS artist FROM listening_history WHERE source = :source AND trim(album) != '' GROUP BY albumKey, artistKey, listenedSecond) GROUP BY albumKey, artistKey")
    suspend fun getAlbumSummariesForSource(source: String): List<ListeningAlbumSummary>

    @Query("SELECT * FROM listening_history WHERE source = :source ORDER BY listenedAtMillis DESC LIMIT :limit")
    suspend fun getRecentForSource(source: String, limit: Int): List<ListeningHistoryEntity>

    @Query("SELECT COUNT(*) FROM listening_history")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM listening_history WHERE source = 'listenbrainz'")
    suspend fun importedCount(): Int

    @Query("DELETE FROM listening_history")
    suspend fun clearAll()
}

/** Window within which two listens of the same track, from any source, are the same play. */
const val SAME_PLAY_WINDOW_MS = 180_000L

/**
 * Saves scrobbler listens onto the device. A listen is the same play as one already saved from
 * another source (a scrobbled LastWave play, say) when the track matches within
 * [SAME_PLAY_WINDOW_MS]; each saved play absorbs at most one copy. Repeat plays from the same
 * source are kept, so a short song played twice in a row counts twice.
 */
suspend fun ListeningHistoryDao.insertNewListens(rows: List<ListeningHistoryEntity>): Int {
    val valid = rows.filter { it.title.isNotBlank() && it.listenedAtMillis > 0L }
    if (valid.isEmpty()) return 0
    class Slot(val atMs: Long, val source: String, var absorbed: Boolean = false)
    val seen = HashMap<String, MutableList<Slot>>()
    for (row in getInRange(valid.minOf { it.listenedAtMillis } - SAME_PLAY_WINDOW_MS, valid.maxOf { it.listenedAtMillis } + SAME_PLAY_WINDOW_MS + 1)) {
        seen.getOrPut(row.trackKey) { ArrayList() } += Slot(row.listenedAtMillis, row.source)
    }
    val fresh = valid.filter { row ->
        val slots = seen.getOrPut(row.trackKey) { ArrayList() }
        if (slots.any { it.source == row.source && it.atMs == row.listenedAtMillis }) return@filter false
        val twin = slots.firstOrNull {
            !it.absorbed && it.source != row.source && kotlin.math.abs(it.atMs - row.listenedAtMillis) <= SAME_PLAY_WINDOW_MS
        }
        if (twin != null) {
            twin.absorbed = true
            false
        } else {
            slots += Slot(row.listenedAtMillis, row.source)
            true
        }
    }
    return if (fresh.isEmpty()) 0 else insert(fresh).count { it != -1L }
}

/** A scrobbler listen as a device history row, tagged with its service. */
fun scrobbleListen(
    source: String,
    account: String,
    title: String,
    artist: String,
    album: String,
    listenedAtMillis: Long,
    durationMs: Long = 0L,
): ListeningHistoryEntity {
    val key = listeningTrackKey(title, artist)
    return ListeningHistoryEntity(
        eventId = listeningEventId(source, account, listenedAtMillis, key),
        trackKey = key,
        title = title,
        artist = artist,
        album = album,
        listenedAtMillis = listenedAtMillis,
        durationMs = durationMs.coerceAtLeast(0L),
        source = source,
        sourceAccount = account,
    )
}

/** Kept public so the real upgrade path can be exercised without deleting user data. */
val LISTENING_HISTORY_MIGRATION = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `listening_history` (
            `eventId` TEXT NOT NULL, `trackKey` TEXT NOT NULL, `title` TEXT NOT NULL,
            `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `listenedAtMillis` INTEGER NOT NULL,
            `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `sourceAccount` TEXT NOT NULL,
            PRIMARY KEY(`eventId`))""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_listenedAtMillis` ON `listening_history` (`listenedAtMillis`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_trackKey` ON `listening_history` (`trackKey`)")
    }
}
