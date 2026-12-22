package com.lastwave.app.ui.feed

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.music.YtFetchResult
import com.lastwave.app.data.music.YtSyncFailureKind
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.SpotifyPlaylistImporter
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.MusicPlayer
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class FeedPlaylistDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun account(name: String, pageId: String = "") = YtConnection(
        cookies = mapOf("SAPISID" to "dummy_sap", "SID" to "dummy_sid"),
        accountName = name,
        connectedAtMillis = 100L,
        pageId = pageId,
    )

    private fun createVm(
        connectionFlow: MutableStateFlow<YtConnection>,
        innerTube: InnerTubeMusicApi = mockk(relaxed = true),
        playlistRepository: PlaylistRepository = mockk(relaxed = true),
        feedRepository: FeedRepository = mockk(relaxed = true),
    ): FeedPlaylistDetailViewModel {
        val ytAuth = mockk<YtMusicAuthManager>(relaxed = true)
        every { ytAuth.connection } returns connectionFlow
        coEvery { feedRepository.getCachedFeed(any(), any()) } returns null
        return FeedPlaylistDetailViewModel(
            innerTube = innerTube,
            musicPlayer = mockk<MusicPlayer>(relaxed = true),
            importManager = mockk<PlaylistImportManager>(relaxed = true),
            playlistRepository = playlistRepository,
            feedRepository = feedRepository,
            spotifyPlaylistImporter = mockk<SpotifyPlaylistImporter>(relaxed = true),
            ytAuth = ytAuth,
        )
    }

    @Test
    fun ytLikedAuthExpiredDoesNotSubstituteLocalLikes() = runTest(dispatcher) {
        val connection = MutableStateFlow(account("Channel A"))
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val playlistRepo = mockk<PlaylistRepository>(relaxed = true)
        coEvery { playlistRepo.getLikedSongs() } returns SavedPlaylist(
            id = 1L,
            title = "Local Liked",
            subtitle = "",
            mode = LIKED_SONGS_MODE,
            tracks = listOf(GeneratedTrack("Local Only", "Artist", url = "https://music.youtube.com/watch?v=local000001")),
            createdAtMillis = 0L,
        )
        coEvery { innerTube.fetchLikedSongsResult(any(), any(), any(), any()) } returns
            YtFetchResult.Failure(YtSyncFailureKind.AUTH_EXPIRED, "Session expired. Please sign in again.", 401)

        val vm = createVm(connection, innerTube, playlistRepo)
        vm.load("yt_liked")
        advanceUntilIdle()

        val state = vm.uiState.value as FeedPlaylistDetailUiState.Error
        assertThat(state.isAuthExpired).isTrue()
        assertThat(state.message).contains("expired")
        coVerify(exactly = 0) { playlistRepo.getLikedSongs() }
    }

    @Test
    fun ytRecentEmptyAndParseErrorSurfaceDistinctStates() = runTest(dispatcher) {
        val connection = MutableStateFlow(account("Channel A"))
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        coEvery { innerTube.fetchHistoryResult(any(), any()) } returns
            YtFetchResult.Empty("Watch history is paused on this YouTube Music account.")

        val vm = createVm(connection, innerTube)
        vm.load("yt_recent")
        advanceUntilIdle()

        val empty = vm.uiState.value as FeedPlaylistDetailUiState.Empty
        assertThat(empty.isAuthExpired).isFalse()
        assertThat(empty.message).contains("paused")

        coEvery { innerTube.fetchHistoryResult(any(), any()) } returns
            YtFetchResult.Failure(YtSyncFailureKind.PARSE_ERROR, "Couldn't read YouTube Music listening history.")
        vm.load("yt_recent", force = true)
        advanceUntilIdle()

        val err = vm.uiState.value as FeedPlaylistDetailUiState.Error
        assertThat(err.isAuthExpired).isFalse()
        assertThat(err.message).contains("listening history")
    }

    @Test
    fun accountSwitchClearsOutgoingTracksAndDiscardsLateResponse() = runTest(dispatcher) {
        val channelA = account("Channel A", pageId = "111")
        val channelB = account("Channel B", pageId = "222")
        val connection = MutableStateFlow(channelA)
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val gateA = CompletableDeferred<Unit>()

        coEvery { innerTube.fetchLikedSongsResult(any(), any(), eq(channelA), any()) } coAnswers {
            gateA.await()
            YtFetchResult.Success(
                YouTubePlaylistResult(
                    id = "LM",
                    title = "Liked Music",
                    tracks = listOf(YouTubeMusicTrack("vidA0000001", "A Song", "Artist A")),
                ),
            )
        }
        coEvery { innerTube.fetchLikedSongsResult(any(), any(), eq(channelB), any()) } returns
            YtFetchResult.Success(
                YouTubePlaylistResult(
                    id = "LM",
                    title = "Liked Music",
                    tracks = listOf(YouTubeMusicTrack("vidB0000001", "B Song", "Artist B")),
                ),
            )

        val vm = createVm(connection, innerTube)
        vm.load("yt_liked")
        advanceUntilIdle()

        connection.value = channelB
        gateA.complete(Unit)
        advanceUntilIdle()

        val success = vm.uiState.value as FeedPlaylistDetailUiState.Success
        assertThat(success.playlist.tracks.map { it.videoId }).containsExactly("vidB0000001")

        // Signing out hides account data immediately.
        connection.value = YtConnection.DISCONNECTED
        advanceUntilIdle()
        val signedOut = vm.uiState.value as FeedPlaylistDetailUiState.Empty
        assertThat(signedOut.isAuthExpired).isTrue()
    }
}
