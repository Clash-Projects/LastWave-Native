package com.lastwave.app.data.local.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.lastwave.app.data.repository.LocalStatsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class ListeningHistoryDaoTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val databaseName = "listening-history-migration-test.db"
    private var database: AppDatabase? = null
    private fun event() = ListeningHistoryEntity("event-id", "song|artist", "Song", "Artist", "Album", 1_234_000L,
        source = "listenbrainz", sourceAccount = "account")

    @After fun close() {
        database?.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun repeatedImportKeepsOneListenAndItsOriginalTimestamp() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        assertThat(dao.insert(listOf(event())).single()).isAtLeast(0L)
        assertThat(dao.insert(listOf(event())).single()).isEqualTo(-1L)
        assertThat(dao.importedCount()).isEqualTo(1)
        assertThat(dao.getAll().single().listenedAtMillis).isEqualTo(1_234_000L)
    }

    @Test fun timelineWindowDeduplicatesSourcesWithoutLoadingOlderYears() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        dao.insert(listOf(
            event().copy(eventId = "old", listenedAtMillis = 999_000L),
            event().copy(eventId = "import", listenedAtMillis = 1_000_000L, durationMs = 180_000L),
            event().copy(eventId = "local", listenedAtMillis = 1_000_000L, source = "local", durationMs = 0L),
            event().copy(eventId = "latest", listenedAtMillis = 1_001_000L, source = "local"),
        ))

        val timeline = dao.getTimelineEvents(sinceMillis = 1_000_000L)
        assertThat(timeline.map { it.listenedAtMillis }).containsExactly(1_001_000L, 1_000_000L).inOrder()
        assertThat(timeline.last().durationMs).isEqualTo(180_000L)
        val imported = dao.getTimelineEvents(sinceMillis = 1_000_000L, source = "listenbrainz")
        assertThat(imported.map { it.listenedAtMillis }).containsExactly(1_000_000L)
        assertThat(imported.single().source).isEqualTo("listenbrainz")
    }

    @Test fun upgradeFrom15PreservesExistingPlaybackAndCreatesValidatedHistoryTable() = runBlocking<Unit> {
        context.deleteDatabase(databaseName)
        val before = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).allowMainThreadQueries().build()
        val old = SongPlayStatsEntity("song|artist", "Song", "Artist", totalPlayTimeMs = 456_000L, playCount = 4)
        before.songPlayStatsDao().upsert(old)
        before.close()
        // Recreate the two tables that differ from the v15 schema.
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE listening_history")
            it.execSQL("DROP TABLE saved_playlists")
            it.execSQL("""
                CREATE TABLE saved_playlists (
                    id INTEGER NOT NULL PRIMARY KEY, title TEXT NOT NULL, subtitle TEXT NOT NULL,
                    mode TEXT NOT NULL, tracksJson TEXT NOT NULL, createdAtMillis INTEGER NOT NULL,
                    discoverSignature TEXT, customCoverUri TEXT, isPinned INTEGER NOT NULL
                )
            """.trimIndent())
            it.execSQL("INSERT INTO saved_playlists VALUES (1, 'Saved mix', '', 'custom', '[]', 10, NULL, NULL, 0)")
            it.version = 15
        }
        val after = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(
                com.lastwave.app.data.jellyfin.download.MIGRATION_15_16, com.lastwave.app.data.jellyfin.download.MIGRATION_16_17,
                LISTENING_HISTORY_MIGRATION, COMPANION_PLAYLIST_MIGRATION,
            ).allowMainThreadQueries().build()
        database = after
        assertThat(after.songPlayStatsDao().find("song|artist")).isEqualTo(old)
        assertThat(after.savedPlaylistDao().getById(1)?.title).isEqualTo("Saved mix")
        after.listeningHistoryDao().insert(listOf(event()))
        assertThat(after.listeningHistoryDao().getAll()).containsExactly(event())
    }

    @Test fun homeTimerUsesTimelineInsteadOfInflatedLegacyDuration() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val songDao = db.songPlayStatsDao()
        val historyDao = db.listeningHistoryDao()
        songDao.upsert(SongPlayStatsEntity("song|artist", "Song", "Artist",
            totalPlayTimeMs = 408L * 86_400_000L, playCount = 100_000))
        historyDao.insert(listOf(
            event().copy(eventId = "first", durationMs = 180_000L),
            event().copy(eventId = "duplicate", source = "local", durationMs = 0L),
            event().copy(eventId = "next", listenedAtMillis = 1_500_000L, durationMs = 240_000L),
        ))

        val snapshot = LocalStatsRepository(songDao, historyDao).loadFast(historyLimit = 1)

        assertThat(snapshot.history).hasSize(1)
        assertThat(snapshot.stats.knownListeningSeconds).isEqualTo(420L)
        assertThat(historyDao.getTimelineEvents().sumOf { it.durationMs } / 1000L).isEqualTo(420L)
    }

    @Test fun timerUsesLatestKnownTrackDurationThenEstimateForUnknownTracks() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        dao.insert(listOf(
            event().copy(eventId = "old", listenedAtMillis = 1_000_000L, durationMs = 180_000L),
            event().copy(eventId = "known", listenedAtMillis = 1_500_000L, durationMs = 240_000L),
            event().copy(eventId = "unknown", listenedAtMillis = 2_000_000L),
            event().copy(eventId = "other", trackKey = "other|artist", title = "Other", listenedAtMillis = 2_500_000L),
        ))

        assertThat(dao.getListeningTimeMs()).isEqualTo(180_000L + 240_000L + 240_000L + 210_000L)
    }

    @Test fun emptyTimelineHasNoInventedListeningTime() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        assertThat(db.listeningHistoryDao().getListeningTimeMs()).isEqualTo(0L)
    }
}
