package com.lastwave.app.data.local.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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
        // This is the complete current schema with only the v16 addition removed.
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE listening_history")
            it.version = 15
        }
        val after = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(LISTENING_HISTORY_MIGRATION).allowMainThreadQueries().build()
        database = after
        assertThat(after.songPlayStatsDao().find("song|artist")).isEqualTo(old)
        after.listeningHistoryDao().insert(listOf(event()))
        assertThat(after.listeningHistoryDao().getAll()).containsExactly(event())
    }
}
