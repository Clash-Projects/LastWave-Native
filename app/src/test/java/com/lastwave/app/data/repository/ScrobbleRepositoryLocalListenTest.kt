package com.lastwave.app.data.repository

import android.app.Application
import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmRateGuard
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.local.SessionPreferences
import io.mockk.MockKAnnotations
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class ScrobbleRepositoryLocalListenTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private var database: AppDatabase? = null
    private lateinit var dao: ListeningHistoryDao
    private lateinit var repo: ScrobbleRepository

    @Before fun setUp() = runBlocking {
        MockKAnnotations.init(this, relaxed = true)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        database = db
        dao = db.listeningHistoryDao()
        repo = ScrobbleRepository(
            api = mockk(),
            sessionPreferences = mockk(),
            rateGuard = mockk(),
            extras = mockk(),
            history = dao,
        )
    }

    @After fun close() {
        database?.close()
        context.deleteDatabase("scrobble-local-listen-test.db")
    }

    @Test fun recordsQualifiedListenWithDurationAndStartTimestamp() = runBlocking {
        val key = listeningTrackKey("Bohemian Rhapsody", "Queen")
        val startedAtMs = 1_700_000_000_000L
        val durationMs = 45_000L
        assertThat(repo.recordLocalListen("Bohemian Rhapsody", "Queen", "A Night at the Opera", key, startedAtMs, durationMs)).isTrue()

        val row = dao.getAll().single()
        assertThat(row.eventId).isEqualTo(listeningEventId("local", "", startedAtMs, key))
        assertThat(row.trackKey).isEqualTo(key)
        assertThat(row.title).isEqualTo("Bohemian Rhapsody")
        assertThat(row.artist).isEqualTo("Queen")
        assertThat(row.album).isEqualTo("A Night at the Opera")
        assertThat(row.listenedAtMillis).isEqualTo(startedAtMs)
        assertThat(row.durationMs).isEqualTo(durationMs)
        assertThat(row.source).isEqualTo("local")
    }

    @Test fun duplicateEventIdIsIgnored() = runBlocking {
        val key = listeningTrackKey("Bohemian Rhapsody", "Queen")
        val startedAtMs = 1_700_000_000_000L
        assertThat(repo.recordLocalListen("Bohemian Rhapsody", "Queen", "Album", key, startedAtMs, 45_000L)).isTrue()
        // Re-inserting the same event id must not create a second row.
        assertThat(repo.recordLocalListen("Bohemian Rhapsody", "Queen", "Album", key, startedAtMs, 999_000L)).isTrue()
        assertThat(dao.getAll()).hasSize(1)
        assertThat(dao.getAll().single().durationMs).isEqualTo(45_000L)
    }

    @Test fun blankMetadataOrNonpositiveTimestampIsNotRecorded() = runBlocking {
        val key = listeningTrackKey("T", "A")
        assertThat(repo.recordLocalListen("", "A", null, key, 1_700_000_000_000L, 45_000L)).isFalse()
        assertThat(repo.recordLocalListen("T", "", null, key, 1_700_000_000_000L, 45_000L)).isFalse()
        assertThat(repo.recordLocalListen("T", "A", null, key, 0L, 45_000L)).isFalse()
        assertThat(dao.getAll()).isEmpty()
    }
}
