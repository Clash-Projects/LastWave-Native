package com.lastwave.app.ui.playlist

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LikedSongsManager
import com.lastwave.app.data.playlist.PlaylistExportEvents
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Moving songs adds them to the target first, then removes them from the source. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class PlaylistMoveTracksTest {

    private val a = GeneratedTrack(name = "A", artist = "X")
    private val b = GeneratedTrack(name = "B", artist = "X")
    private val c = GeneratedTrack(name = "C", artist = "Y")
    private val import = SavedPlaylist(1L, "Import", "", "custom", listOf(a, b, c), 0L)
    private val liked = SavedPlaylist(2L, "Liked Songs", "", LIKED_SONGS_MODE, emptyList(), 0L)
    private val mix = SavedPlaylist(3L, "Mix", "", "custom", emptyList(), 0L)

    private val playlistRepository = mockk<PlaylistRepository>(relaxed = true)
    private val likedSongsManager = mockk<LikedSongsManager>(relaxed = true)
    private val ytMusicLibraryManager = mockk<YtMusicLibraryManager>(relaxed = true)
    private val created = mutableListOf<PlaylistViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // Hot flows the ViewModel collects in init must be real: a relaxed mock's
        // StateFlow/SharedFlow.collect returns instead of suspending forever, which
        // Kotlin turns into KotlinNothingValueException.
        every { playlistRepository.changes } returns MutableSharedFlow()
        every { ytMusicLibraryManager.playlists } returns MutableStateFlow(emptyList())
        coEvery { playlistRepository.getById(1L) } returns import
        coEvery { playlistRepository.getById(2L) } returns liked
        coEvery { playlistRepository.getById(3L) } returns mix
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun viewModel() = PlaylistViewModel(
        playlistRepository = playlistRepository,
        artworkRepository = mockk(relaxed = true),
        authRepository = mockk(relaxed = true),
        fileExportHelper = mockk(relaxed = true),
        exportEvents = PlaylistExportEvents(),
        ytMusicPreferences = mockk(relaxed = true),
        ytMusicSyncManager = mockk(relaxed = true),
        ytMusicLibraryManager = ytMusicLibraryManager,
        trackDownloadManager = mockk(relaxed = true),
        routeNavigator = mockk(relaxed = true),
        localMusicLibrary = mockk(relaxed = true),
        localOfflineRepository = mockk(relaxed = true),
        spotifyPlaylistImporter = mockk(relaxed = true),
        spotifyPreferences = mockk(relaxed = true),
        settingsPreferences = mockk(relaxed = true),
        likedSongsManager = likedSongsManager,
        savedLibraryCollections = mockk(relaxed = true) {
            every { albums } returns MutableStateFlow(emptyList())
            every { artists } returns MutableStateFlow(emptyList())
        },
        innerTubeMusicApi = mockk(relaxed = true),
        ytMusicAuthManager = mockk(relaxed = true) {
            every { connection } returns MutableStateFlow(com.lastwave.app.data.ytmusic.YtConnection.DISCONNECTED)
        },
        artistAlbumNavigator = mockk(relaxed = true),
        savedStateHandle = SavedStateHandle(),
    ).also { created += it }

    @Test
    fun movingToLikedSongsGoesThroughTheHeartsThenEmptiesTheSource() {
        viewModel().moveTracks(1L, 2L, listOf(a, b, c))

        coVerify { likedSongsManager.mergeTracks(listOf(a, b, c)) }
        coVerify(exactly = 0) { playlistRepository.replaceTracksForSync(2L, any(), any()) }
        coVerify { playlistRepository.replaceTracksForSync(1L, emptyList(), listOf(a, b, c)) }
    }

    @Test
    fun movingToAnotherPlaylistKeepsTheUnpickedSongs() {
        viewModel().moveTracks(1L, 3L, listOf(b))

        coVerify { playlistRepository.replaceTracksForSync(3L, listOf(b), emptyList()) }
        coVerify(exactly = 0) { likedSongsManager.mergeTracks(any()) }
        coVerify { playlistRepository.replaceTracksForSync(1L, listOf(a, c), listOf(a, b, c)) }
    }
}
