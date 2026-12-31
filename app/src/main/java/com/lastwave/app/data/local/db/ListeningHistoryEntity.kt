package com.lastwave.app.data.local.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import java.util.Locale

/** One qualified listen, keyed by its source, account and original start time. */
@Entity(
    tableName = "listening_history",
    indices = [Index("listenedAtMillis"), Index("trackKey"), Index(value = ["trackKey", "listenedAtMillis"])],
)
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
    val videoId: String? = null,
)

@Entity(
    tableName = "listening_history_import_matches",
    foreignKeys = [ForeignKey(
        entity = ListeningHistoryEntity::class,
        parentColumns = ["eventId"],
        childColumns = ["canonicalEventId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["canonicalEventId", "source"], unique = true)],
)
/** The source-specific identity and time of a play stored on another source's canonical row. */
data class ListeningHistoryImportMatch(
    @PrimaryKey val eventId: String,
    val canonicalEventId: String,
    val source: String,
    val sourceAccount: String,
    val listenedAtMillis: Long,
)

data class ListeningTrackSummary(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val playCount: Long,
    val totalPlayTimeMs: Long,
    val lastPlayedAtMillis: Long,
    val videoId: String? = null,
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

/**
 * True when the row belongs to :account, written "server|user". Wrapped saved the username alone before
 * 6.0.0; those rows count for that user, and still never for another one.
 */
private const val HISTORY_IS_OWNED = """(:account IS NULL OR history.sourceAccount = :account
    OR substr(:account, -length(history.sourceAccount) - 1) = '|' || lower(history.sourceAccount))"""
private const val MATCH_IS_OWNED = """(:account IS NULL OR matches.sourceAccount = :account
    OR substr(:account, -length(matches.sourceAccount) - 1) = '|' || lower(matches.sourceAccount))"""

@Dao
interface ListeningHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(listens: List<ListeningHistoryEntity>): List<Long>

    @Insert
    suspend fun insertImportMatch(match: ListeningHistoryImportMatch)

    @Query("""
        UPDATE listening_history SET videoId = COALESCE(videoId, :videoId),
            durationMs = CASE WHEN durationMs <= 0 AND :durationMs > 0 THEN :durationMs ELSE durationMs END,
            album = CASE WHEN trim(album) = '' AND trim(:album) != '' THEN :album ELSE album END
        WHERE eventId = :eventId
    """)
    suspend fun enrichMatchedPlay(eventId: String, videoId: String?, durationMs: Long, album: String)

    @Query("""
        SELECT EXISTS(SELECT 1 FROM listening_history WHERE eventId = :eventId)
            OR EXISTS(SELECT 1 FROM listening_history_import_matches WHERE eventId = :eventId)
    """)
    suspend fun containsEventOrImportMatch(eventId: String): Boolean

    @Query("""
        SELECT history.eventId FROM listening_history AS history
        WHERE history.trackKey = :trackKey AND history.source != :source
            AND history.listenedAtMillis BETWEEN :startInclusiveMs AND :endInclusiveMs
            AND NOT EXISTS (
                SELECT 1 FROM listening_history_import_matches AS matches
                WHERE matches.canonicalEventId = history.eventId AND matches.source = :source
            )
        ORDER BY ABS(history.listenedAtMillis - :atMillis), history.listenedAtMillis, history.eventId
        LIMIT 1
    """)
    suspend fun findUnclaimedSamePlay(
        trackKey: String,
        source: String,
        atMillis: Long,
        startInclusiveMs: Long,
        endInclusiveMs: Long,
    ): String?

    /** Room serializes the identity check, matching claim and insert across concurrent importers. */
    @Transaction
    suspend fun insertNewListensTransaction(rows: List<ListeningHistoryEntity>): Int {
        var inserted = 0
        for (row in rows) {
            if (row.title.isBlank() || row.listenedAtMillis <= 0L) continue
            if (containsEventOrImportMatch(row.eventId)) continue
            val canonicalEventId = findUnclaimedSamePlay(
                trackKey = row.trackKey,
                source = row.source,
                atMillis = row.listenedAtMillis,
                startInclusiveMs = (row.listenedAtMillis - SAME_PLAY_WINDOW_MS).coerceAtLeast(0L),
                endInclusiveMs = row.listenedAtMillis.coerceAtMost(Long.MAX_VALUE - SAME_PLAY_WINDOW_MS) + SAME_PLAY_WINDOW_MS,
            )
            if (canonicalEventId != null) {
                // Persist skipped identities so reimports cannot consume another repeat's slot.
                insertImportMatch(ListeningHistoryImportMatch(
                    row.eventId, canonicalEventId, row.source, row.sourceAccount, row.listenedAtMillis,
                ))
                enrichMatchedPlay(canonicalEventId, row.videoId, row.durationMs, row.album)
            } else if (insert(listOf(row)).single() != -1L) {
                inserted++
            }
        }
        return inserted
    }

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

    @Query("""
        SELECT trackKey || '|' || (listenedAtMillis / 1000) AS eventId, trackKey,
            MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album,
            MAX(listenedAtMillis) AS listenedAtMillis, MAX(durationMs) AS durationMs,
            MAX(source) AS source, MAX(sourceAccount) AS sourceAccount, MAX(videoId) AS videoId
        FROM (
            SELECT history.trackKey, history.title, history.artist, history.album,
                CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
                    ELSE history.listenedAtMillis END AS listenedAtMillis,
                history.durationMs,
                CASE WHEN matches.eventId IS NOT NULL THEN matches.source
                    ELSE history.source END AS source,
                CASE WHEN matches.eventId IS NOT NULL THEN matches.sourceAccount
                    ELSE history.sourceAccount END AS sourceAccount,
                history.videoId
            FROM listening_history AS history
            LEFT JOIN listening_history_import_matches AS matches
                ON matches.canonicalEventId = history.eventId AND matches.source = :source
                AND $MATCH_IS_OWNED
            WHERE :source IS NULL OR (history.source = :source AND $HISTORY_IS_OWNED)
                OR matches.eventId IS NOT NULL
        )
        WHERE listenedAtMillis >= :sinceMillis
        GROUP BY trackKey, listenedAtMillis / 1000 ORDER BY listenedAtMillis DESC
    """)
    suspend fun getTimelineEvents(sinceMillis: Long = 0L, source: String? = null, account: String? = null): List<ListeningHistoryEntity>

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

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs, MAX(listenedAtMillis) AS lastPlayedAtMillis, MAX(videoId) AS videoId FROM (SELECT trackKey, listenedAtMillis / 1000 AS listenedSecond, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(durationMs) AS durationMs, MAX(listenedAtMillis) AS listenedAtMillis, MAX(videoId) AS videoId FROM listening_history GROUP BY trackKey, listenedSecond) GROUP BY trackKey")
    suspend fun getTrackSummaries(): List<ListeningTrackSummary>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs, MAX(listenedAtMillis) AS lastPlayedAtMillis, MAX(videoId) AS videoId FROM (SELECT trackKey, listenedAtMillis / 1000 AS listenedSecond, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album, MAX(durationMs) AS durationMs, MAX(listenedAtMillis) AS listenedAtMillis, MAX(videoId) AS videoId FROM listening_history WHERE listenedAtMillis >= :sinceMillis GROUP BY trackKey, listenedSecond) GROUP BY trackKey")
    suspend fun getTrackSummariesSince(sinceMillis: Long): List<ListeningTrackSummary>

    @Query("""
        SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(album) AS album,
            COUNT(*) AS playCount, SUM(durationMs) AS totalPlayTimeMs,
            MAX(listenedAtMillis) AS lastPlayedAtMillis, MAX(videoId) AS videoId
        FROM (
            SELECT history.trackKey,
                CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
                    ELSE history.listenedAtMillis END / 1000 AS listenedSecond,
                MAX(history.title) AS title, MAX(history.artist) AS artist, MAX(history.album) AS album,
                MAX(history.durationMs) AS durationMs,
                MAX(CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
                    ELSE history.listenedAtMillis END) AS listenedAtMillis,
                MAX(history.videoId) AS videoId
            FROM listening_history AS history
            LEFT JOIN listening_history_import_matches AS matches
                ON matches.canonicalEventId = history.eventId AND matches.source = :source
                AND $MATCH_IS_OWNED
            WHERE (history.source = :source AND $HISTORY_IS_OWNED) OR matches.eventId IS NOT NULL
            GROUP BY history.trackKey, listenedSecond
        ) GROUP BY trackKey
    """)
    suspend fun getTrackSummariesForSource(source: String, account: String? = null): List<ListeningTrackSummary>

    @Query("SELECT MAX(album) AS album, MAX(artist) AS artist, COUNT(*) AS playCount FROM (SELECT lower(trim(album)) AS albumKey, lower(trim(artist)) AS artistKey, listenedAtMillis / 1000 AS listenedSecond, MAX(album) AS album, MAX(artist) AS artist FROM listening_history WHERE trim(album) != '' GROUP BY albumKey, artistKey, listenedSecond) GROUP BY albumKey, artistKey")
    suspend fun getAlbumSummaries(): List<ListeningAlbumSummary>

    @Query("""
        SELECT MAX(album) AS album, MAX(artist) AS artist, COUNT(*) AS playCount
        FROM (
            SELECT lower(trim(history.album)) AS albumKey, lower(trim(history.artist)) AS artistKey,
                CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
                    ELSE history.listenedAtMillis END / 1000 AS listenedSecond,
                MAX(history.album) AS album, MAX(history.artist) AS artist
            FROM listening_history AS history
            LEFT JOIN listening_history_import_matches AS matches
                ON matches.canonicalEventId = history.eventId AND matches.source = :source
                AND $MATCH_IS_OWNED
            WHERE trim(history.album) != '' AND ((history.source = :source AND $HISTORY_IS_OWNED) OR matches.eventId IS NOT NULL)
            GROUP BY albumKey, artistKey, listenedSecond
        ) GROUP BY albumKey, artistKey
    """)
    suspend fun getAlbumSummariesForSource(source: String, account: String? = null): List<ListeningAlbumSummary>

    @Query("""
        SELECT CASE WHEN matches.eventId IS NOT NULL THEN matches.eventId
                ELSE history.eventId END AS eventId,
            history.trackKey, history.title, history.artist, history.album,
            CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
                ELSE history.listenedAtMillis END AS listenedAtMillis,
            history.durationMs,
            CASE WHEN matches.eventId IS NOT NULL THEN matches.source
                ELSE history.source END AS source,
            CASE WHEN matches.eventId IS NOT NULL THEN matches.sourceAccount
                ELSE history.sourceAccount END AS sourceAccount,
            history.videoId
        FROM listening_history AS history
        LEFT JOIN listening_history_import_matches AS matches
            ON matches.canonicalEventId = history.eventId AND matches.source = :source
                AND $MATCH_IS_OWNED
        WHERE (history.source = :source AND $HISTORY_IS_OWNED) OR matches.eventId IS NOT NULL
        ORDER BY CASE WHEN matches.eventId IS NOT NULL THEN matches.listenedAtMillis
            ELSE history.listenedAtMillis END DESC LIMIT :limit
    """)
    suspend fun getRecentForSource(source: String, limit: Int, account: String? = null): List<ListeningHistoryEntity>

    @Query("SELECT COUNT(*) FROM listening_history")
    fun observeCount(): Flow<Int>

    @Query("""
        SELECT COUNT(*) FROM listening_history AS history
        WHERE history.source = 'listenbrainz' OR EXISTS (
            SELECT 1 FROM listening_history_import_matches AS matches
            WHERE matches.canonicalEventId = history.eventId AND matches.source = 'listenbrainz'
        )
    """)
    suspend fun importedCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addPendingScrobble(row: PendingScrobbleEntity)

    @Query("""
        SELECT * FROM pending_scrobbles WHERE service = :service AND account = :account
        ORDER BY startedAtSec, id LIMIT :limit
    """)
    suspend fun oldestPendingScrobbles(service: String, account: String, limit: Int): List<PendingScrobbleEntity>

    @Query("DELETE FROM pending_scrobbles WHERE id IN (:ids)")
    suspend fun removePendingScrobbles(ids: List<String>)

    @Query("DELETE FROM listening_history")
    suspend fun clearHistory()

    @Query("DELETE FROM pending_scrobbles")
    suspend fun clearPendingScrobbles()

    @Transaction
    suspend fun clearAll() {
        clearHistory()
        clearPendingScrobbles()
    }
}

/** Window within which cross-source listens of the same track can be the same play. */
const val SAME_PLAY_WINDOW_MS = 180_000L

/** Each saved play absorbs at most one identity per other source, including across reimports. */
suspend fun ListeningHistoryDao.insertNewListens(rows: List<ListeningHistoryEntity>): Int =
    insertNewListensTransaction(rows)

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

val LISTENING_HISTORY_VIDEO_ID_MIGRATION = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `listening_history` ADD COLUMN `videoId` TEXT")
        db.execSQL("""CREATE INDEX IF NOT EXISTS `index_listening_history_trackKey_listenedAtMillis`
            ON `listening_history` (`trackKey`, `listenedAtMillis`)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `listening_history_import_matches` (
            `eventId` TEXT NOT NULL, `canonicalEventId` TEXT NOT NULL, `source` TEXT NOT NULL,
            `sourceAccount` TEXT NOT NULL, `listenedAtMillis` INTEGER NOT NULL,
            PRIMARY KEY(`eventId`),
            FOREIGN KEY(`canonicalEventId`) REFERENCES `listening_history`(`eventId`)
                ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS
            `index_listening_history_import_matches_canonicalEventId_source`
            ON `listening_history_import_matches` (`canonicalEventId`, `source`)""")
    }
}
