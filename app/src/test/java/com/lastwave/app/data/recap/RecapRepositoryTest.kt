package com.lastwave.app.data.recap

import android.app.Application
import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.MonthlyRecapSnapshotDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.distinctListeningHistory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class RecapRepositoryTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private var database: AppDatabase? = null
    private val zone = ZoneId.systemDefault()
    private val json = Json { ignoreUnknownKeys = true }

    private fun monthStart(year: Int, month: Int, day: Int = 15): Long =
        YearMonth.of(year, month).atDay(day).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun event(trackKey: String, title: String, artist: String, monthStartMillis: Long, durationMs: Long): ListeningHistoryEntity {
        val listenedAt = monthStartMillis + (durationMs % 100_000L) // vary within month
        return ListeningHistoryEntity(
            eventId = listeningEventId("local", "", listenedAt, trackKey),
            trackKey = trackKey, title = title, artist = artist, album = "Album",
            listenedAtMillis = listenedAt, durationMs = durationMs,
        )
    }

    @After fun close() {
        database?.close()
        context.deleteDatabase("recap-repository-test.db")
    }

    private fun freshRepository(): RecapRepository {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        return RecapRepository(
            db.listeningHistoryDao(),
            db.songPlayStatsDao(),
            db.monthlyRecapSnapshotDao(),
            json,
        )
    }

    @Test fun aggregatesMonthFromQualifiedEvents() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 11)
        val nov = listOf(
            event("t|a", "Track A", "Artist A", start, 1_200_000L),
            event("t|b", "Track B", "Artist A", start, 600_000L),
            event("t|c", "Track C", "Artist B", start, 300_000L),
            event("t|d", "Track D", "Artist C", start, 900_000L),
            event("t|e", "Track E", "Artist C", start, 900_000L),
        )
        repo.historyDao.insert(nov)
        val recap = repo.getRecapForMonth("2026-11")!!
        assertThat(recap.totalPlays).isEqualTo(5)
        assertThat(recap.uniqueTracks).isEqualTo(5)
        assertThat(recap.uniqueArtists).isEqualTo(3)
        assertThat(recap.totalListeningMs).isEqualTo(3_900_000L)
    }

    @Test fun topFiveSortByPlaysThenTime() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 10)
        // Artist A: 3 plays (track x x x), Artist B: 2 plays, Artist C: 1 play
        val events = listOf(
            event("x|a", "X", "Artist A", start, 100_000L),
            event("x|a", "X", "Artist A", start + 1000, 100_000L),
            event("x|a", "X", "Artist A", start + 2000, 100_000L),
            event("y|b", "Y", "Artist B", start, 500_000L),
            event("y|b", "Y", "Artist B", start + 1000, 500_000L),
            event("z|c", "Z", "Artist C", start, 50_000L),
        )
        repo.historyDao.insert(events)
        val recap = repo.getRecapForMonth("2026-10")!!
        assertThat(recap.topArtists.map { it.name }).containsExactly("Artist A", "Artist B", "Artist C")
        assertThat(recap.topArtists[0].playSharePercent).isEqualTo(3.0 / 6 * 100)
        assertThat(recap.topTracks.map { it.title }).containsExactly("X", "Y", "Z")
    }

    @Test fun fewerThanFivePlaysStaysUsable() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 9)
        repo.historyDao.insert(listOf(event("a|b", "A", "B", start, 100_000L)))
        val recap = repo.getRecapForMonth("2026-09")!!
        assertThat(recap.totalPlays).isEqualTo(1)
    }

    @Test fun zeroDurationRowsKeepPlaysButMarkTimePartial() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 8)
        val events = listOf(
            event("a|b", "A", "B", start, 0L),
            event("c|d", "C", "D", start, 0L),
            event("e|f", "E", "F", start, 0L),
            event("g|h", "G", "H", start, 0L),
            event("i|j", "I", "J", start, 0L),
        )
        repo.historyDao.insert(events)
        val recap = repo.getRecapForMonth("2026-08")!!
        assertThat(recap.totalPlays).isEqualTo(5)
        assertThat(recap.totalListeningMs).isEqualTo(0L)
        assertThat(recap.hasZeroDurationRows).isTrue()
    }

    @Test fun staleSnapshotRefreshedWhenNewerEventArrives() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 7)
        val first = listOf(event("a|b", "A", "B", start, 100_000L))
        repo.historyDao.insert(first)
        val recap1 = repo.getRecapForMonth("2026-07")!!
        assertThat(recap1.totalPlays).isEqualTo(1)

        val second = listOf(event("c|d", "C", "D", start + 90_000_000L, 200_000L))
        repo.historyDao.insert(second)
        val recap2 = repo.getRecapForMonth("2026-07")!!
        assertThat(recap2.totalPlays).isEqualTo(2)
    }

    @Test fun monthBoundaryIsHalfOpenAndLocal() = runBlocking {
        val repo = freshRepository()
        val novStart = monthStart(2026, 11)
        // An event one millisecond before November belongs to October.
        val octLast = ListeningHistoryEntity(
            eventId = listeningEventId("local", "", novStart - 1, "x|y"),
            trackKey = "x|y", title = "X", artist = "Y", album = "Al",
            listenedAtMillis = novStart - 1, durationMs = 100_000L,
        )
        val novFirst = event("p|q", "P", "Q", novStart, 100_000L)
        repo.historyDao.insert(listOf(octLast, novFirst))
        assertThat(repo.getRecapForMonth("2026-10")?.totalPlays).isEqualTo(1)
        assertThat(repo.getRecapForMonth("2026-11")?.totalPlays).isEqualTo(1)
    }

    @Test fun availableMonthsIncludeCachedSnapshots() = runBlocking {
        val repo = freshRepository()
        val start = monthStart(2026, 6)
        repo.historyDao.insert(listOf(event("a|b", "A", "B", start, 100_000L)))
        repo.getRecapForMonth("2026-06")
        val months = repo.getAvailableRecapMonths()
        assertThat(months).contains("2026-06")
    }
}
