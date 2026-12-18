package com.lastwave.app.ui.home

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = android.app.Application::class)
class HomeLocalStatsTest {
    private val playerState = MutableStateFlow(MusicPlayerState())
    private val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val local: LocalStatsRepository = mockk()
    private val submissions: ScrobbleRepository = mockk()
    private val musicPlayer: MusicPlayer = mockk(relaxed = true)
    private val store = ViewModelStore()

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { musicPlayer.state } returns playerState
        every { musicPlayer.stateWithoutProgress } returns playerState
        every { submissions.scrobbleEvents } returns MutableSharedFlow()
        every { local.observeChanges() } returns localChanges
        coEvery { local.loadFast(any()) } returns LocalStatsRepository.LocalStats(
            HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
        )
        coEvery { local.loadPeriodTracks(any()) } returns emptyList()
    }

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun create() = HomeViewModel(
        localStatsRepository = local,
        themeRepository = mockk<ThemeRepository>(relaxed = true),
        scrobbleRepository = submissions,
        artworkRepository = mockk<ArtworkRepository>(relaxed = true),
        musicPlayer = musicPlayer,
    ).also { store.put("home", it) }

    private suspend fun HomeViewModel.awaitState(predicate: (HomeUiState) -> Boolean): HomeUiState =
        withTimeout(5_000) { uiState.first(predicate) }

    @Test fun localStatsUpdatesAutomaticallyOnNewHistoryAndTracksNowPlaying(): Unit = runBlocking {
        val vm = create()
        val initial = vm.awaitState { !it.isLoading }
        assertThat(initial.sortMode).isEqualTo(HomeSortMode.RECENT)
        assertThat(initial.nowPlaying).isNull()

        playerState.value = MusicPlayerState(
            isPlaying = true,
            current = PlayableTrack("New Track", "Cool Artist", artworkUrl = "https://art.example/cover.jpg"),
        )
        val playing = vm.awaitState { it.nowPlaying?.name == "New Track" }
        assertThat(playing.nowPlaying?.isNowPlaying).isTrue()
        assertThat(playing.nowPlaying?.artist).isEqualTo("Cool Artist")
        assertThat(playing.nowPlaying?.artworkUrl).isEqualTo("https://art.example/cover.jpg")

        val key = listeningTrackKey("New Track", "Cool Artist")
        val ts = System.currentTimeMillis()
        val event = ListeningHistoryEntity(
            eventId = listeningEventId("local", "", ts, key),
            trackKey = key,
            title = "New Track",
            artist = "Cool Artist",
            listenedAtMillis = ts,
            source = "local",
        )
        val track = HomeTrack("New Track", "Cool Artist", "https://art.example/cover.jpg", ts, 1)
        coEvery { local.loadFast(any()) } returns LocalStatsRepository.LocalStats(
            stats = HomeStats(1, 1, 1, 0),
            topTracks = listOf(track),
            topArtists = listOf(HomeArtistItem("Cool Artist", 1)),
            topAlbums = emptyList(),
            history = listOf(event),
        )
        localChanges.emit(Unit)

        val updated = vm.awaitState { it.stats?.scrobbles == 1L && it.allTracks.isNotEmpty() }
        assertThat(updated.sortMode).isEqualTo(HomeSortMode.RECENT)
        assertThat(updated.allTracks.first().name).isEqualTo("New Track")
        assertThat(updated.nowPlaying?.name).isEqualTo("New Track")

        playerState.value = playerState.value.copy(isPlaying = false)
        assertThat(vm.awaitState { it.nowPlaying == null }.nowPlaying).isNull()
    }

    @Test fun onlyUndatedPlaysOpenOnMostPlayed(): Unit = runBlocking {
        coEvery { local.loadFast(any()) } returns LocalStatsRepository.LocalStats(
            HomeStats(3, 1, 1, 0), listOf(HomeTrack("Old", "Artist", null, null, 3)), emptyList(), emptyList(),
        )
        val state = create().awaitState { !it.isLoading }
        assertThat(state.sortMode).isEqualTo(HomeSortMode.MOST_PLAYED)
        assertThat(state.stats?.scrobbles).isEqualTo(3L)
    }
}
