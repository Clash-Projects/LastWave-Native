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

    @Query("SELECT COUNT(*) FROM listening_history")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM listening_history WHERE source = 'listenbrainz'")
    suspend fun importedCount(): Int

    /** Dated plays within a half-open month range [startInclusive, endExclusive). */
    @Query("""
        SELECT * FROM listening_history
        WHERE listenedAtMillis >= :startInclusiveMillis AND listenedAtMillis < :endExclusiveMillis
        ORDER BY listenedAtMillis DESC
    """)
    suspend fun getInRange(startInclusiveMillis: Long, endExclusiveMillis: Long): List<ListeningHistoryEntity>

    /** Months ("YYYY-MM", device-local time) that contain at least one dated listen. */
    @Query("""
        SELECT DISTINCT strftime('%Y-%m', listenedAtMillis / 1000, 'unixepoch', 'localtime') AS yearMonth
        FROM listening_history
        ORDER BY yearMonth DESC
    """)
    suspend fun getAvailableMonths(): List<String>

    @Query("DELETE FROM listening_history")
    suspend fun clearAll()
}

/** Kept public so the real upgrade path can be exercised without deleting user data. */
val LISTENING_HISTORY_MIGRATION = object : Migration(15, 16) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("""CREATE TABLE IF NOT EXISTS `listening_history` (
            `eventId` TEXT NOT NULL, `trackKey` TEXT NOT NULL, `title` TEXT NOT NULL,
            `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `listenedAtMillis` INTEGER NOT NULL,
            `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `sourceAccount` TEXT NOT NULL,
            PRIMARY KEY(`eventId`))""")
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_listenedAtMillis` ON `listening_history` (`listenedAtMillis`)")
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_trackKey` ON `listening_history` (`trackKey`)")
    }
}
