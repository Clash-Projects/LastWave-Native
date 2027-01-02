package com.lastwave.app.data.local.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.ui.stats.mergeStatsHistory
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

    @Test fun confirmedListenLeavesTheQueueButStaysInHistoryOnce() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        fun row(second: Long, account: String = "me") =
            PendingScrobbleEntity("$account-$second", "LISTENBRAINZ", account, "Artist", "Song", "", second, 60_000L)
        listOf(row(300), row(100), row(200), row(50, "other"), row(100)).forEach { dao.addPendingScrobble(it) }
        assertThat(dao.oldestPendingScrobbles("LISTENBRAINZ", "me", 2)).containsExactly(row(100), row(200)).inOrder()

        // Two plays of a short song inside the matching window, saved here and marked as ListenBrainz listens.
        for (at in listOf(100_000L, 200_000L)) {
            dao.insertNewListens(listOf(scrobbleListen("local", "", "Song", "Artist", "", at)))
            dao.insertNewListens(listOf(scrobbleListen("listenbrainz", "me", "Song", "Artist", "", at)))
        }
        dao.removePendingScrobbles(listOf("me-100", "me-200"))
        assertThat(dao.oldestPendingScrobbles("LISTENBRAINZ", "me", 10)).containsExactly(row(300))
        // The server's copies arrive later.
        dao.insertNewListens(listOf(100_000L, 200_000L).map { scrobbleListen("listenbrainz", "me", "Song", "Artist", "", it) })
        assertThat(dao.getAll()).hasSize(2)
        assertThat(dao.getRecentForSource("listenbrainz", 10).map { it.listenedAtMillis }).containsExactly(200_000L, 100_000L).inOrder()

        dao.clearAll()
        assertThat(dao.getAll()).isEmpty()
        assertThat(dao.oldestPendingScrobbles("LISTENBRAINZ", "me", 10)).isEmpty()
    }

    @Test fun sourceQueriesReturnOnlyTheAskedAccount() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        // One play stored directly and one matched to a local row, for each account.
        for ((account, base) in listOf("old" to 1_000_000L, "new" to 9_000_000L)) {
            dao.insertNewListens(listOf(scrobbleListen("listenbrainz", account, "$account direct", "Artist", "$account album", base)))
            dao.insertNewListens(listOf(scrobbleListen("local", "", "$account played", "Artist", "$account album", base + 1_000_000L)))
            dao.insertNewListens(listOf(scrobbleListen("listenbrainz", account, "$account played", "Artist", "", base + 1_000_000L)))
        }
        val mine = listOf("new direct", "new played")
        assertThat(dao.getRecentForSource("listenbrainz", 10, "new").map { it.title }).containsExactlyElementsIn(mine)
        assertThat(dao.getTimelineEvents(0L, "listenbrainz", "new").map { it.title }).containsExactlyElementsIn(mine)
        assertThat(dao.getTrackSummariesForSource("listenbrainz", "new").map { it.title }).containsExactlyElementsIn(mine)
        assertThat(dao.getAlbumSummariesForSource("listenbrainz", "new").map { it.album }).containsExactly("new album")
        assertThat(dao.getRecentForSource("listenbrainz", 10)).hasSize(4)
        assertThat(dao.getTimelineEvents()).hasSize(4)
    }

    @Test fun usernameOnlyRowsFromOlderVersionsBelongToThatUserOnly() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        val account = "https://api.listenbrainz.org|listener"
        dao.insert(listOf(
            scrobbleListen("listenbrainz", "Listener", "Old direct", "Artist", "Album", 1_000_000L),
            scrobbleListen("local", "", "Old played", "Artist", "Album", 2_000_000L),
            scrobbleListen("listenbrainz", "ener", "Other user", "Artist", "Other", 3_000_000L),
            // The same play saved again by a newer version.
            scrobbleListen("listenbrainz", account, "Old direct", "Artist", "Album", 1_000_000L),
        ))
        dao.insertNewListens(listOf(scrobbleListen("listenbrainz", "Listener", "Old played", "Artist", "", 2_000_000L)))
        val mine = listOf("Old played", "Old direct")
        assertThat(dao.getTimelineEvents(0L, "listenbrainz", account).map { it.title }).containsExactlyElementsIn(mine).inOrder()
        assertThat(dao.getTrackSummariesForSource("listenbrainz", account).map { it.title to it.playCount })
            .containsExactly("Old direct" to 1L, "Old played" to 1L)
        assertThat(dao.getAlbumSummariesForSource("listenbrainz", account).single().playCount).isEqualTo(2L)
        val summary = LocalStatsRepository(db.songPlayStatsDao(), dao).loadSourceSummary("listenbrainz", account = account)
        assertThat(summary.history.map { it.title }).containsExactlyElementsIn(mine).inOrder()
        assertThat(dao.getRecentForSource("listenbrainz", 10, "https://api.listenbrainz.org|someone")).isEmpty()
    }

    @Test fun savedSourceHistoryShowsCleanNames() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        dao.insert(listOf(scrobbleListen("listenbrainz", "me", "Song (Official Audio)", "Artist - Topic", "", 1_000_000L)))
        val saved = LocalStatsRepository(db.songPlayStatsDao(), dao).loadSourceSummary("listenbrainz").history.single()
        assertThat(saved.title to saved.artist).isEqualTo("Song" to "Artist")
    }

    @Test fun nullableVideoIdSurvivesEveryHistoryProjectionWithoutChangingTrackIdentity() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        val withVideo = event().copy(videoId = "abcdefghijk")
        val withoutVideo = event().copy(eventId = "no-video", listenedAtMillis = 1_500_000L)
        dao.insert(listOf(withVideo, withoutVideo))

        assertThat(dao.getAll()).containsExactly(withVideo, withoutVideo)
        assertThat(dao.getInRange(1_234_000L, 1_234_001L)).containsExactly(withVideo)
        assertThat(dao.findByTrackKeys(listOf(withVideo.trackKey))).containsExactly(withVideo, withoutVideo)
        assertThat(dao.getRecent(2)).containsExactly(withoutVideo, withVideo).inOrder()
        assertThat(dao.getRecentForSource("listenbrainz", 2)).containsExactly(withoutVideo, withVideo).inOrder()
        val timeline = dao.getTimelineEvents()
        assertThat(timeline.map { it.videoId }).containsExactly(null, "abcdefghijk").inOrder()
        assertThat(timeline.map { it.trackKey }).containsExactly(withVideo.trackKey, withVideo.trackKey)
        assertThat(dao.getTrackSummaries().single().playCount).isEqualTo(2L)
        assertThat(dao.getTrackSummaries().single().videoId).isEqualTo(withVideo.videoId)
        assertThat(dao.getTrackSummariesSince(withVideo.listenedAtMillis).single().videoId).isEqualTo(withVideo.videoId)
        assertThat(dao.getTrackSummariesSince(withoutVideo.listenedAtMillis).single().videoId).isNull()
        assertThat(dao.getTrackSummariesForSource(withVideo.source).single().videoId).isEqualTo(withVideo.videoId)
        assertThat(listeningTrackKey(withVideo.title, withVideo.artist)).isEqualTo(withVideo.trackKey)
    }

    @Test fun timelineWindowDeduplicatesSourcesWithoutLoadingOlderYears() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        dao.insert(listOf(
            event().copy(eventId = "old", listenedAtMillis = 999_000L),
            event().copy(eventId = "import", listenedAtMillis = 1_000_000L, durationMs = 180_000L, videoId = "abcdefghijk"),
            event().copy(eventId = "local", listenedAtMillis = 1_000_000L, source = "local", durationMs = 0L),
            event().copy(eventId = "latest", listenedAtMillis = 1_001_000L, source = "local"),
        ))

        val timeline = dao.getTimelineEvents(sinceMillis = 1_000_000L)
        assertThat(timeline.map { it.listenedAtMillis }).containsExactly(1_001_000L, 1_000_000L).inOrder()
        assertThat(timeline.last().durationMs).isEqualTo(180_000L)
        assertThat(timeline.last().videoId).isEqualTo("abcdefghijk")
        val imported = dao.getTimelineEvents(sinceMillis = 1_000_000L, source = "listenbrainz")
        assertThat(imported.map { it.listenedAtMillis }).containsExactly(1_000_000L)
        assertThat(imported.single().source).isEqualTo("listenbrainz")
    }

    @Test fun sourceReadersIncludeMatchedPlaysWithoutMultiplyingCombinedTotals() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        val local = event().copy(eventId = "local", source = "local", durationMs = 180_000L)
        val takeout = local.copy(eventId = "takeout", source = "google_takeout", listenedAtMillis = 1_834_000L)
        val direct = local.copy(eventId = "direct", source = "listenbrainz", listenedAtMillis = 2_434_000L)
        val unrelated = local.copy(eventId = "unrelated", listenedAtMillis = 3_034_000L)
        val localMatch = local.copy(eventId = "local-listenbrainz", source = "listenbrainz",
            listenedAtMillis = local.listenedAtMillis + 20_000L)
        val takeoutMatch = takeout.copy(eventId = "takeout-listenbrainz", source = "listenbrainz",
            listenedAtMillis = takeout.listenedAtMillis + 20_000L)
        val matches = listOf(localMatch, takeoutMatch, local.copy(eventId = "lastfm-match", source = "lastfm"))
        assertThat(dao.insertNewListens(listOf(local, takeout, direct, unrelated))).isEqualTo(4)
        assertThat(dao.insertNewListens(matches)).isEqualTo(0)
        assertThat(dao.insertNewListens(matches.reversed())).isEqualTo(0)

        assertThat(dao.getTrackSummariesForSource("listenbrainz").single().playCount).isEqualTo(3L)
        assertThat(dao.getAlbumSummariesForSource("listenbrainz").single().playCount).isEqualTo(3L)
        assertThat(dao.getRecentForSource("listenbrainz", 10))
            .containsExactly(direct, takeoutMatch, localMatch).inOrder()
        assertThat(dao.getRecentForSource("listenbrainz", 2)).containsExactly(direct, takeoutMatch).inOrder()
        assertThat(dao.getTimelineEvents(source = "listenbrainz").map { it.listenedAtMillis })
            .containsExactly(direct.listenedAtMillis, takeoutMatch.listenedAtMillis, localMatch.listenedAtMillis).inOrder()
        assertThat(dao.getTimelineEvents(takeout.listenedAtMillis, "listenbrainz").map { it.listenedAtMillis })
            .containsExactly(direct.listenedAtMillis, takeoutMatch.listenedAtMillis).inOrder()
        assertThat(dao.getTimelineEvents(local.listenedAtMillis + 10_000L, "listenbrainz").map { it.listenedAtMillis })
            .containsExactly(direct.listenedAtMillis, takeoutMatch.listenedAtMillis, localMatch.listenedAtMillis).inOrder()
        assertThat(dao.importedCount()).isEqualTo(3)
        assertThat(dao.getTrackSummariesForSource("lastfm").single().playCount).isEqualTo(1L)
        assertThat(dao.getTrackSummariesForSource("unknown")).isEmpty()
        assertThat(dao.getAlbumSummariesForSource("unknown")).isEmpty()
        assertThat(dao.getRecentForSource("unknown", 10)).isEmpty()
        assertThat(dao.getTimelineEvents(source = "unknown")).isEmpty()
        assertThat(dao.getAll()).hasSize(4)
        assertThat(dao.getTrackSummaries().single().playCount).isEqualTo(4L)
        assertThat(dao.getAlbumSummaries().single().playCount).isEqualTo(4L)
        assertThat(dao.getTimelineEvents()).hasSize(4)
        assertThat(dao.getListeningTimeMs()).isEqualTo(720_000L)

        val repository = LocalStatsRepository(db.songPlayStatsDao(), dao)
        val summary = repository.loadSourceSummary("listenbrainz")
        assertThat(summary.stats.scrobbles).isEqualTo(3L)
        assertThat(summary.topTracks.single().playCount).isEqualTo(3)
        assertThat(summary.topAlbums.single().playCount).isEqualTo(3L)
        assertThat(summary.history).containsExactly(direct, takeoutMatch, localMatch).inOrder()
        assertThat(repository.loadStatsScreenData(takeout.listenedAtMillis, "listenbrainz").history
            .map { it.listenedAtMillis }).containsExactly(direct.listenedAtMillis, takeoutMatch.listenedAtMillis).inOrder()
    }

    @Test fun matchedListenBrainzTimelineUsesSourceTimeAndMergesRemotePlayOnce() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        val dao = db.listeningHistoryDao()
        val local = event().copy(eventId = "local", source = "local", listenedAtMillis = 1_200_000L, durationMs = 180_000L)
        val matchedAt = local.listenedAtMillis + 20_000L
        val matched = local.copy(eventId = "listenbrainz-match", source = "listenbrainz",
            sourceAccount = "brainz-account", listenedAtMillis = matchedAt, durationMs = 0L)
        assertThat(dao.insertNewListens(listOf(local, matched))).isEqualTo(1)

        assertThat(dao.getTimelineEvents(matchedAt, "listenbrainz")).hasSize(1)
        assertThat(dao.getTimelineEvents(matchedAt + 1L, "listenbrainz")).isEmpty()
        val recent = dao.getRecentForSource("listenbrainz", 10).single()
        assertThat(recent.eventId).isEqualTo("listenbrainz-match")
        assertThat(recent.source).isEqualTo("listenbrainz")
        assertThat(recent.sourceAccount).isEqualTo("brainz-account")
        assertThat(recent.listenedAtMillis).isEqualTo(matchedAt)

        val saved = LocalStatsRepository(db.songPlayStatsDao(), dao)
            .loadStatsScreenData(0L, "listenbrainz").history
        assertThat(saved.single().sourceAccount).isEqualTo("brainz-account")
        assertThat(saved.single().listenedAtMillis).isEqualTo(matchedAt)
        val remote = event().copy(eventId = "remote", source = "listenbrainz", listenedAtMillis = matchedAt)
        val merged = mergeStatsHistory(listOf(remote) + saved)
        assertThat(merged).hasSize(1)
        assertThat(merged.single().listenedAtMillis).isEqualTo(matchedAt)
        assertThat(merged.single().durationMs).isEqualTo(180_000L)
        assertThat(dao.getAll()).hasSize(1)
        assertThat(dao.getTrackSummaries().single().playCount).isEqualTo(1L)
    }

    @Test fun upgradeFrom15PreservesExistingPlaybackAndCreatesValidatedHistoryTable() = runBlocking<Unit> {
        context.deleteDatabase(databaseName)
        val before = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).allowMainThreadQueries().build()
        val old = SongPlayStatsEntity("song|artist", "Song", "Artist", totalPlayTimeMs = 456_000L, playCount = 4)
        before.songPlayStatsDao().upsert(old)
        before.close()
        // Recreate the tables that differ from the v15 schema.
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE listening_history_import_matches")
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
            .addMigrations(LISTENING_HISTORY_MIGRATION, COMPANION_PLAYLIST_MIGRATION, LISTENING_HISTORY_VIDEO_ID_MIGRATION, PENDING_SCROBBLES_MIGRATION)
            .allowMainThreadQueries().build()
        database = after
        assertThat(after.songPlayStatsDao().find("song|artist")).isEqualTo(old)
        assertThat(after.savedPlaylistDao().getById(1)?.title).isEqualTo("Saved mix")
        val imported = event().copy(videoId = "abcdefghijk")
        after.listeningHistoryDao().insert(listOf(imported))
        assertThat(after.listeningHistoryDao().getAll()).containsExactly(imported)
        assertThat(after.listeningHistoryDao().insertNewListens(listOf(imported.copy(
            eventId = "local-copy", source = "local",
        )))).isEqualTo(0)
        assertThat(after.listeningHistoryDao().containsEventOrImportMatch("local-copy")).isTrue()
    }

    @Test fun upgradeFrom17PreservesHistoryAndOtherUserDataAndValidatesNewSchema() = runBlocking<Unit> {
        context.deleteDatabase(databaseName)
        val before = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).allowMainThreadQueries().build()
        val stats = SongPlayStatsEntity("song|artist", "Song", "Artist", totalPlayTimeMs = 456_000L, playCount = 4)
        val old = event().copy(durationMs = 180_000L)
        before.songPlayStatsDao().upsert(stats)
        before.close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE listening_history_import_matches")
            it.execSQL("DROP TABLE listening_history")
            it.execSQL("""
                CREATE TABLE listening_history (
                    eventId TEXT NOT NULL PRIMARY KEY, trackKey TEXT NOT NULL, title TEXT NOT NULL,
                    artist TEXT NOT NULL, album TEXT NOT NULL, listenedAtMillis INTEGER NOT NULL,
                    durationMs INTEGER NOT NULL, source TEXT NOT NULL, sourceAccount TEXT NOT NULL
                )
            """.trimIndent())
            it.execSQL("CREATE INDEX index_listening_history_listenedAtMillis ON listening_history (listenedAtMillis)")
            it.execSQL("CREATE INDEX index_listening_history_trackKey ON listening_history (trackKey)")
            it.execSQL("INSERT INTO listening_history VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", arrayOf<Any>(
                old.eventId, old.trackKey, old.title, old.artist, old.album, old.listenedAtMillis,
                old.durationMs, old.source, old.sourceAccount,
            ))
            it.execSQL("DROP TABLE pending_scrobbles")
            it.version = 17
        }
        val after = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(LISTENING_HISTORY_VIDEO_ID_MIGRATION, PENDING_SCROBBLES_MIGRATION).allowMainThreadQueries().build()
        database = after
        val dao = after.listeningHistoryDao()
        assertThat(after.songPlayStatsDao().find(stats.trackKey)).isEqualTo(stats)
        assertThat(dao.getAll()).containsExactly(old)
        assertThat(dao.getAll().single().videoId).isNull()
        assertThat(dao.getListeningTimeMs()).isEqualTo(180_000L)
        val duplicate = old.copy(eventId = "takeout-duplicate", source = "google_takeout", videoId = "abcdefghijk")
        assertThat(dao.insertNewListens(listOf(duplicate))).isEqualTo(0)
        assertThat(dao.containsEventOrImportMatch(duplicate.eventId)).isTrue()
        assertThat(dao.getRecentForSource("google_takeout", 10)).containsExactly(duplicate)
        val next = duplicate.copy(eventId = "next-play", listenedAtMillis = old.listenedAtMillis + 120_000L)
        assertThat(dao.insertNewListens(listOf(next))).isEqualTo(1)
        assertThat(dao.getRecent(1).single()).isEqualTo(next)
    }

    @Test fun importAliasesAndEnrichedMetadataSurviveDatabaseReopen() = runBlocking<Unit> {
        val before = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).allowMainThreadQueries().build()
        val first = event().copy(source = "local")
        val second = first.copy(eventId = "second-local", listenedAtMillis = first.listenedAtMillis + 120_000L)
        val firstCopy = first.copy(eventId = "first-takeout", source = "google_takeout", videoId = "abcdefghijk")
        val secondCopy = second.copy(eventId = "second-takeout", source = "google_takeout")
        before.listeningHistoryDao().insertNewListens(listOf(first, second))
        assertThat(before.listeningHistoryDao().insertNewListens(listOf(firstCopy))).isEqualTo(0)
        before.close()

        val after = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).allowMainThreadQueries().build()
        database = after
        val dao = after.listeningHistoryDao()
        assertThat(dao.getAll()).containsExactly(first.copy(videoId = firstCopy.videoId), second)
        assertThat(dao.getTrackSummariesForSource("google_takeout").single().playCount).isEqualTo(1L)
        assertThat(dao.getRecentForSource("google_takeout", 10)).containsExactly(firstCopy)
        assertThat(dao.insertNewListens(listOf(firstCopy, firstCopy))).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(secondCopy))).isEqualTo(0)
        val third = secondCopy.copy(eventId = "third-takeout", listenedAtMillis = second.listenedAtMillis + 10_000L)
        assertThat(dao.insertNewListens(listOf(firstCopy, secondCopy, third))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(first.copy(videoId = firstCopy.videoId), second, third)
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
