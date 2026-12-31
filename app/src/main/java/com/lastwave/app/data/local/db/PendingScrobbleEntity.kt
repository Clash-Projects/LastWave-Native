package com.lastwave.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * A listen one service has not confirmed yet. Deleted on confirmation; [ListeningHistoryEntity] keeps the
 * play itself. [account] is the owner, so a listen is never sent to whoever signs in next.
 */
@Entity(
    tableName = "pending_scrobbles",
    indices = [Index(value = ["service", "account", "startedAtSec"])],
)
data class PendingScrobbleEntity(
    @PrimaryKey val id: String,
    val service: String,
    val account: String,
    val artist: String,
    val track: String,
    val album: String,
    val startedAtSec: Long,
    val durationMs: Long,
)

val PENDING_SCROBBLES_MIGRATION = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `pending_scrobbles` (
            `id` TEXT NOT NULL, `service` TEXT NOT NULL, `account` TEXT NOT NULL,
            `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL,
            `startedAtSec` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`))""")
        db.execSQL("""CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_service_account_startedAtSec`
            ON `pending_scrobbles` (`service`, `account`, `startedAtSec`)""")
    }
}
