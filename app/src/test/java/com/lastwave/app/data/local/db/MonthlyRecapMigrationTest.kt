package com.lastwave.app.data.local.db

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class MonthlyRecapMigrationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val databaseName = "recap-migration-test.db"
    private var database: AppDatabase? = null

    private val migration16To17 = object : Migration(16, 17) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `monthly_recap_snapshots` (
                    `yearMonth` TEXT NOT NULL, `payloadJson` TEXT NOT NULL,
                    `generatedAtMillis` INTEGER NOT NULL, `eventCount` INTEGER NOT NULL,
                    `newestEventAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`yearMonth`)
                )
                """.trimIndent(),
            )
        }
    }

    @After fun close() {
        database?.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun v16DatabaseOpensAtV17AndPreservesData() = runBlocking {
        context.deleteDatabase(databaseName)
        // Build a database at the current version (17) with user data, then
        // rewind the file to version 16 to simulate an installed v16 database.
        val before = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .allowMainThreadQueries()
            .build()
        before.listeningHistoryDao().insert(
            listOf(ListeningHistoryEntity("event-1", "song|artist", "Song", "Artist", "Album",
                1_700_000_000_000L, 240_000L)),
        )
        before.songPlayStatsDao().upsert(SongPlayStatsEntity("song|artist", "Song", "Artist",
            totalPlayTimeMs = 240_000L, playCount = 4))
        before.close()

        SQLiteFile(databaseName, 16)

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(com.lastwave.app.data.local.db.LISTENING_HISTORY_MIGRATION, migration16To17)
            .allowMainThreadQueries()
            .build()
        database = migrated

        // Existing data preserved across the migration.
        assertThat(migrated.listeningHistoryDao().getAll()).hasSize(1)
        assertThat(migrated.listeningHistoryDao().getAll().single().durationMs).isEqualTo(240_000L)
        assertThat(migrated.songPlayStatsDao().find("song|artist")?.playCount).isEqualTo(4)

        // New snapshot table created by the 16→17 migration.
        val tableMigrated = AtomicBoolean(false)
        migrated.query("SELECT name FROM sqlite_master WHERE type='table' AND name='monthly_recap_snapshots'").use { cursor ->
            tableMigrated.set(cursor.moveToFirst())
        }
        assertThat(tableMigrated.get()).isTrue()
    }
}

private fun SQLiteFile(name: String, version: Int) {
    // Rewinds the user_version so Room treats the file as a v16 database.
    androidx.sqlite.db.SQLiteDatabase.openDatabase(
        RuntimeEnvironment.getApplication().getDatabasePath(name).path, null,
        androidx.sqlite.db.SQLiteDatabase.OPEN_READWRITE,
    ).use { it.version = version }
}
