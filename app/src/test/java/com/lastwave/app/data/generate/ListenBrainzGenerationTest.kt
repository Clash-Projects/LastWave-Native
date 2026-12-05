package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.ViewingProfileState
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsPage
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ListenBrainzGenerationTest {
    private val api = mockk<LastFmApiService>(relaxed = true)
    private val session = mockk<SessionPreferences> {
        every { session } returns MutableStateFlow(SessionData())
    }
    private val playlists = mockk<PlaylistRepository>(relaxed = true) {
        every { changes } returns MutableSharedFlow<Unit>()
    }
    private val extraPrefs = mockk<ExtraScrobblerPreferences>()
    private val stats = mockk<ExtraStatsRepository>()
    private val listenBrainzClient = mockk<ListenBrainzClient>(relaxed = true)
    private val innerTube = mockk<InnerTubeMusicApi>()
    private val account = ScrobblerAccount(credential = "token", user = "brainz-user")
    private val track = HomeTrack("Personal song", "Personal artist", null, 1000L, 12)

    private fun repository(): GenerateRepository {
        coEvery { extraPrefs.current(ExtraService.LISTENBRAINZ) } returns account
        coEvery { innerTube.findBestMatchOrNull(any(), any(), false, any()) } coAnswers {
            YouTubeMusicTrack("abcdefghijk", firstArg(), secondArg())
        }
        return GenerateRepository(
            api = api, sessionPreferences = session,
            recommendationExclusionDao = mockk(relaxed = true),
            tasteProfileProvider = mockk(relaxed = true),
            playlistRepository = playlists, viewingProfileState = ViewingProfileState(),
            innerTube = innerTube, recommendationRepository = mockk(relaxed = true),
            songPlayStatsDao = mockk(relaxed = true), downloadedTrackDao = mockk(relaxed = true),
            extraScrobblerPreferences = extraPrefs, extraStatsRepository = stats,
            listenBrainzClient = listenBrainzClient,
        )
    }

    @Test
    fun topAndLibraryUseListenBrainzSelectedPeriodWithoutLastFmAccount() = runTest {
        coEvery { stats.fetchBrainzTopTracks(account, "month", 20) } returns listOf(track)
        val result = repository().fetchTopTracks(10, "1month")
        assertThat(result.map { it.name }).containsExactly(track.name)
        assertThat(result.single().url).isEqualTo("https://music.youtube.com/watch?v=abcdefghijk")
        coVerify(exactly = 1) { stats.fetchBrainzTopTracks(account, "month", 20) }
        coVerify(exactly = 0) { api.get(any()) }
    }

    @Test
    fun recentUsesListenBrainzListensWithoutFallingBackToGlobalCharts() = runTest {
        coEvery { stats.fetchRecent(ExtraService.LISTENBRAINZ, account, 1, null) } returns
            Result.success(ExtraStatsPage(listOf(track)))
        val result = repository().fetchRecentTracks(10)
        assertThat(result.map { it.name }).containsExactly(track.name)
        coVerify(exactly = 0) { innerTube.fetchCharts() }
        coVerify(exactly = 0) { api.get(any()) }
    }

    @Test
    fun mixUsesListenBrainzRecommendationsWithoutLastFmKey() = runTest {
        val cfTitle = "Recommended Gem"
        val cfArtist = "Indie Act"
        coEvery { stats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(
            com.lastwave.app.data.scrobbler.ExtraStatsData(
                stats = com.lastwave.app.data.repository.HomeStats(5, 1, 1, 0),
                recent = listOf(track),
                nowPlaying = null,
                topTracks = listOf(track),
                topTracks7Days = emptyList(),
                topTracks30Days = emptyList(),
                topArtists = emptyList(),
                topAlbums = emptyList(),
            ),
        )
        coEvery { listenBrainzClient.userRecommendations(account, any()) } returns listOf(cfTitle to cfArtist)
        coEvery { innerTube.fetchHomeMixes() } returns emptyList()
        coEvery { innerTube.fetchHomeSongs() } returns emptyList()
        coEvery { innerTube.fetchCharts() } returns emptyList()
        val result = repository().fetchMix(10)
        assertThat(result.map { it.name }).contains(cfTitle)
        coVerify(exactly = 0) { api.get(any()) }
    }
}
