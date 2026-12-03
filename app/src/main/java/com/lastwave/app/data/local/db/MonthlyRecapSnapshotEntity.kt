package com.lastwave.app.data.local.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Cached, computed monthly recap for a closed month (yearMonth = "YYYY-MM").
 *
 * The snapshot is authoritative once a month completes: it survives the user
 * clearing listening history and is refreshed only when later-imported history
 * changes that month. [payloadJson] holds the serialized [MonthlyRecap].
 */
@Entity(tableName = "monthly_recap_snapshots", indices = [Index("yearMonth")])
data class MonthlyRecapSnapshotEntity(
    @PrimaryKey val yearMonth: String,
    val payloadJson: String,
    val generatedAtMillis: Long,
    /** Number of qualified local events that fed this snapshot. */
    val eventCount: Int,
    /** Newest event timestamp that fed this snapshot, for staleness detection. */
    val newestEventAtMillis: Long,
)

@Dao
interface MonthlyRecapSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: MonthlyRecapSnapshotEntity): Long

    @Query("SELECT * FROM monthly_recap_snapshots WHERE yearMonth = :yearMonth")
    suspend fun get(yearMonth: String): MonthlyRecapSnapshotEntity?

    @Query("SELECT * FROM monthly_recap_snapshots ORDER BY yearMonth DESC")
    suspend fun getAll(): List<MonthlyRecapSnapshotEntity>

    @Query("DELETE FROM monthly_recap_snapshots")
    suspend fun clearAll()
}
