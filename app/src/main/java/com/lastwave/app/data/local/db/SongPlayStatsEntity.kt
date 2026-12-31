package com.lastwave.app.data.local.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Local listening-behavior stats per track — no Last.fm/YouTube account
 * needed. Keyed the same way as GeneratedTrack.key ("$title|$artist",
 * lowercased) so it lines up with the rest of the recommendation pipeline.
 *
 * Written by MusicPlayer (via SongPlayStatsRepository) as tracks actually
 * play and get skipped. Read by TasteProfileProvider.
 */
@Entity(tableName = "song_play_stats")
data class SongPlayStatsEntity(
    @PrimaryKey val trackKey: String,
    val title: String = "",
    val artist: String = "",
    val videoId: String? = null,
    val artworkUrl: String? = null,
    // Real accumulated listened duration, not just "saved somewhere" — the
    // signal Nocturne's ForYouSuggestionEngine scores on.
    val totalPlayTimeMs: Long = 0L,
    val playCount: Int = 0,
    val skipCount: Int = 0,
    val lastPlayedAtMillis: Long = 0L,
)

data class SongPlayStatsSummary(
    val trackKey: String,
    val title: String,
    val artist: String,
    val videoId: String?,
    val artworkUrl: String?,
    val totalPlayTimeMs: Long,
    val playCount: Long,
    val lastPlayedAtMillis: Long,
)

@Dao
interface SongPlayStatsDao {
    @Query("SELECT * FROM song_play_stats WHERE trackKey = :trackKey LIMIT 1")
    suspend fun find(trackKey: String): SongPlayStatsEntity?

    @Query("SELECT * FROM song_play_stats WHERE trackKey IN (:trackKeys)")
    suspend fun findByTrackKeys(trackKeys: List<String>): List<SongPlayStatsEntity>

    @Upsert
    suspend fun upsert(entity: SongPlayStatsEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: SongPlayStatsEntity): Long

    @Query("""
        UPDATE song_play_stats
        SET videoId = :videoId,
            artworkUrl = CASE
                WHEN (artworkUrl IS NULL OR artworkUrl = '') AND :artworkUrl IS NOT NULL AND :artworkUrl != '' THEN :artworkUrl
                ELSE artworkUrl
            END
        WHERE trackKey = :trackKey
          AND (
              videoId IS NULL OR videoId != :videoId
              OR ((artworkUrl IS NULL OR artworkUrl = '') AND :artworkUrl IS NOT NULL AND :artworkUrl != '')
          )
    """)
    suspend fun updateVideoIdIfExists(trackKey: String, videoId: String, artworkUrl: String?)

    /** Most-listened tracks within a recency window — Nocturne's mostPlayedSongs(fromTimeStamp). */
    @Query("SELECT * FROM song_play_stats WHERE lastPlayedAtMillis >= :sinceMillis ORDER BY totalPlayTimeMs DESC LIMIT :limit")
    suspend fun mostPlayedSince(sinceMillis: Long, limit: Int): List<SongPlayStatsEntity>

    @Query("SELECT * FROM song_play_stats WHERE lastPlayedAtMillis >= :sinceMillis")
    suspend fun getAllSince(sinceMillis: Long): List<SongPlayStatsEntity>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(videoId) AS videoId, MAX(artworkUrl) AS artworkUrl, SUM(totalPlayTimeMs) AS totalPlayTimeMs, SUM(playCount) AS playCount, MAX(lastPlayedAtMillis) AS lastPlayedAtMillis FROM song_play_stats WHERE lastPlayedAtMillis >= :sinceMillis GROUP BY trackKey")
    suspend fun getSummariesSince(sinceMillis: Long): List<SongPlayStatsSummary>

    @Query("SELECT * FROM song_play_stats WHERE lastPlayedAtMillis > 0 ORDER BY lastPlayedAtMillis DESC LIMIT :limit")
    suspend fun recentlyPlayed(limit: Int): List<SongPlayStatsEntity>

    @Query("SELECT * FROM song_play_stats WHERE totalPlayTimeMs > 0 ORDER BY totalPlayTimeMs DESC LIMIT :limit")
    fun observeTopPlayed(limit: Int): Flow<List<SongPlayStatsEntity>>

    // Include recent listens even when long-time favorites fill the entire first window.
    @Query("""
        SELECT * FROM (
            SELECT * FROM song_play_stats WHERE lastPlayedAtMillis > 0
            ORDER BY playCount DESC, totalPlayTimeMs DESC, trackKey LIMIT :limit
        )
        UNION
        SELECT * FROM (
            SELECT * FROM song_play_stats WHERE lastPlayedAtMillis > 0
            ORDER BY lastPlayedAtMillis DESC, trackKey LIMIT :limit
        )
    """)
    fun observeQuickDialPlays(limit: Int): Flow<List<SongPlayStatsEntity>>

    @Query("SELECT * FROM song_play_stats")
    suspend fun getAll(): List<SongPlayStatsEntity>

    @Query("SELECT trackKey, MAX(title) AS title, MAX(artist) AS artist, MAX(videoId) AS videoId, MAX(artworkUrl) AS artworkUrl, SUM(totalPlayTimeMs) AS totalPlayTimeMs, SUM(playCount) AS playCount, MAX(lastPlayedAtMillis) AS lastPlayedAtMillis FROM song_play_stats GROUP BY trackKey")
    suspend fun getSummaries(): List<SongPlayStatsSummary>

    @Query("SELECT COALESCE(SUM(playCount), 0) + COALESCE(SUM(totalPlayTimeMs), 0) + COUNT(*) FROM song_play_stats")
    fun observeChangeToken(): Flow<Long>

    @Query("DELETE FROM song_play_stats")
    suspend fun clearAll()
}
