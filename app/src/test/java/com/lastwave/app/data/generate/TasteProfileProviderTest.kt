package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.ListeningTrackSummary
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YtMusicTasteSignals
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class TasteProfileProviderTest {
    private val innerTube = mockk<InnerTubeMusicApi>()
    private val auth = mockk<YtMusicAuthManager>().apply {
        every { connection } returns MutableStateFlow(YtConnection.DISCONNECTED)
    }
    private val history = mockk<ListeningHistoryDao>()
    private val stats = mockk<SongPlayStatsDao>()
    private val provider = TasteProfileProvider(innerTube, auth, history, stats)
    private val row = ListeningHistoryEntity(
        eventId = "takeout-play", trackKey = "song|artist", title = "Song", artist = "Artist",
        listenedAtMillis = 1_700_000_000_000L, source = "google_takeout", videoId = "abcdefghijk",
    )
    private fun summary(videoId: String? = row.videoId) = ListeningTrackSummary(
        trackKey = row.trackKey, title = row.title, artist = row.artist, album = "",
        playCount = 8L, totalPlayTimeMs = 0L, lastPlayedAtMillis = row.listenedAtMillis, videoId = videoId,
    )

    private fun stub() {
        coEvery { innerTube.fetchTasteSignals(any(), any(), any()) } returns YtMusicTasteSignals()
        coEvery { stats.getAll() } returns emptyList()
        coEvery { history.getRecent(80) } returns listOf(row)
        coEvery { history.getTrackSummaries() } returns listOf(summary())
    }

    @Test fun importedHistoryProvidesPlayableRecentAndRankedTasteSignalsWithoutLegacyStats() = runBlocking<Unit> {
        stub()

        val profile = provider.get()

        assertThat(profile.hasPersonalSignals).isTrue()
        assertThat(profile.recentTracksRaw.single().url).isEqualTo("https://music.youtube.com/watch?v=abcdefghijk")
        assertThat(profile.topTracksRaw.single().url).isEqualTo("https://music.youtube.com/watch?v=abcdefghijk")
        assertThat(profile.topTracksRaw.single().playcount).isEqualTo(8L)
        assertThat(profile.topArtistsRaw).contains("Artist")
    }

    @Test fun importInvalidationPreventsAnInFlightOldProfileFromRepopulatingCache() = runBlocking<Unit> {
        stub()
        val reading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { history.getTrackSummaries() } coAnswers {
            reading.complete(Unit)
            release.await()
            listOf(summary(videoId = null))
        }

        val old = async { provider.get() }
        withTimeout(5_000) { reading.await() }
        provider.invalidate()
        coEvery { history.getTrackSummaries() } returns listOf(summary())
        release.complete(Unit)
        withTimeout(5_000) { old.await() }

        val updated = provider.get()

        assertThat(updated.topTracksRaw.single().url).isEqualTo("https://music.youtube.com/watch?v=abcdefghijk")
        coVerify(exactly = 2) { history.getTrackSummaries() }
    }
}
