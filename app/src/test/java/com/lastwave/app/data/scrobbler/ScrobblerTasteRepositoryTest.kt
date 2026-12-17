package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.RecentTracksPage
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ScrobblerTasteRepositoryTest {
    private val home = mockk<HomeRepository>()
    private val extraStats = mockk<ExtraStatsRepository>()

    private fun repository(lastFmUser: String = "", brainz: ScrobblerAccount = ScrobblerAccount()) = ScrobblerTasteRepository(
        home,
        mockk<SessionPreferences> { every { session } returns MutableStateFlow(SessionData(username = lastFmUser)) },
        mockk<ExtraScrobblerPreferences> { coEvery { current(ExtraService.LISTENBRAINZ) } returns brainz },
        extraStats,
        RuntimeEnvironment.getApplication(),
    )

    private fun track(name: String) = HomeTrack(name, "Artist", null, null, 3)

    @Test
    fun lastFmHistoryIsKeptWhenLastFmStopsAnswering() = runBlocking<Unit> {
        coEvery { home.fetchTopTracksOverall(any(), any()) } returns Result.success(listOf(track("Top")))
        coEvery { home.fetchRecentTracks(any(), any(), any(), any()) } returns
            Result.success(RecentTracksPage(null, emptyList(), 1, 1))
        coEvery { home.fetchTopArtistsForPeriod(any(), any(), any()) } returns
            Result.success(listOf(HomeArtistItem(name = "Artist", playCount = 3L)))
        val first = repository("listener").get().single()
        assertThat(first.topTracks.map { it.name }).containsExactly("Top")

        coEvery { home.fetchTopTracksOverall(any(), any()) } returns Result.failure(IOException("paid"))
        coEvery { home.fetchTopArtistsForPeriod(any(), any(), any()) } throws IOException("paid")
        assertThat(repository("listener").get().single()).isEqualTo(first)
        // Another account must not inherit it.
        assertThat(repository("someone").get().single()).isEqualTo(ScrobblerTaste())
        assertThat(repository().get()).isEmpty()
    }

    @Test
    fun listenBrainzHistoryIsKeptPerPartThatFails() = runBlocking<Unit> {
        val brainz = ScrobblerAccount("token", "listener")
        coEvery { extraStats.fetchBrainzTopTracks(any(), any(), any()) } returns listOf(track("Top"))
        coEvery { extraStats.fetchRecent(any(), any(), any(), any()) } returns Result.success(ExtraStatsPage(listOf(track("Old"))))
        coEvery { extraStats.fetchBrainzTopArtists(any(), any(), any()) } returns listOf(HomeArtistItem(name = "Artist", playCount = 3L))
        repository(brainz = brainz).get()

        coEvery { extraStats.fetchBrainzTopTracks(any(), any(), any()) } returns emptyList()
        coEvery { extraStats.fetchRecent(any(), any(), any(), any()) } returns Result.success(ExtraStatsPage(listOf(track("New"))))
        val taste = repository(brainz = brainz).get().single()
        assertThat(taste.topTracks.map { it.name }).containsExactly("Top")
        assertThat(taste.recentTracks.map { it.name }).containsExactly("New")
    }

    @Test
    fun clearDropsInFlightRefreshWrite() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        coEvery { home.fetchTopTracksOverall(any(), any()) } coAnswers {
            started.complete(Unit)
            gate.await()
            Result.success(listOf(track("Stale")))
        }
        coEvery { home.fetchRecentTracks(any(), any(), any(), any()) } returns
            Result.success(RecentTracksPage(null, emptyList(), 1, 1))
        coEvery { home.fetchTopArtistsForPeriod(any(), any(), any()) } returns Result.success(emptyList())

        val repo = repository("listener")
        val refresh = async { repo.get() }
        started.await()
        repo.clear()
        gate.complete(Unit)
        refresh.await()

        coEvery { home.fetchTopTracksOverall(any(), any()) } returns Result.success(emptyList())
        assertThat(repo.get().single()).isEqualTo(ScrobblerTaste())
    }
}
