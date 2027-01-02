package com.lastwave.app.ui.playlist

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.music.*
import com.lastwave.app.data.playlist.*
import com.lastwave.app.data.ytmusic.*
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.playback.ListPlaybackState
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.feed.FeedPlaylistDetailUiState
import com.lastwave.app.ui.feed.FeedPlaylistDetailViewModel
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

abstract class Issue914Fixture {
    protected val account = YtConnection(cookies = mapOf("test" to "dummy"), accountName = "Listener", connectedAtMillis = 1000L)
    protected val auth = mockk<YtMusicAuthManager>(relaxed = true).also {
        every { it.connection } returns MutableStateFlow(account)
        coEvery { it.awaitLoadedConnection() } returns account
    }
    protected val prefs = mockk<YtMusicPreferences>(relaxed = true).also {
        every { it.hiddenLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { it.pinnedLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { it.playlistMappings } returns MutableStateFlow(emptyMap())
        every { it.playlistSyncMutex } returns Mutex()
        every { it.syncedPlaylistIds } returns MutableStateFlow(null)
        coEvery { it.isSyncActive() } returns true
        coEvery { it.mappings() } returns emptyMap()
    }
    protected val api = mockk<InnerTubeMusicApi>()
    protected val input = YouTubePlaylistResult("PL_shared", "Road trip", author = "Original curator", trackCount = 1,
        tracks = listOf(YouTubeMusicTrack("playlist001", "Song", "Artist")))

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class Issue914SaveTest : Issue914Fixture() {
    @get:Rule val compose = createComposeRule()

    @Test fun saveCommunityPlaylistToLibraryThenSyncRetainsCreatorInRow() {
        lateinit var row: SavedPlaylist
        runBlocking(Dispatchers.IO) {
            val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
                .allowMainThreadQueries().build()
            Dispatchers.setMain(Dispatchers.Unconfined)
            var viewModel: FeedPlaylistDetailViewModel? = null
            try {
                val repo = PlaylistRepository(db.savedPlaylistDao(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), api)
                val importer = PlaylistImportManager(repo, mockk(), mockk(), mockk(), mockk())
                val feed = mockk<FeedRepository>()
                every { feed.shelfFor(input.id) } returns null
                coEvery { api.fetchPlaylist(input.id, null, true, any()) } returns input
                val vm = FeedPlaylistDetailViewModel(api, mockk(relaxed = true), importer, repo, feed, mockk(), auth)
                viewModel = vm
                vm.load(input.id)
                val loaded = vm.uiState.first { it is FeedPlaylistDetailUiState.Success } as FeedPlaylistDetailUiState.Success
                assertThat(loaded.playlist.author).isEqualTo("Original curator")
                vm.saveToLibrary()
                val result = withTimeout(15000) { vm.uiState.first { it is FeedPlaylistDetailUiState.Success && !it.isSaving } as FeedPlaylistDetailUiState.Success }
                assertThat(result.savedToLibrary).isTrue()
                val library = mockk<YtMusicLibraryManager>(relaxed = true)
                every { library.accountPlaylists } returns MutableStateFlow(emptyList())
                coEvery { api.createRemotePlaylist(input.title) } returns "PL_listener_copy"
                coEvery { api.fetchOwnedPlaylist("PL_listener_copy") } returns YtOwnedPlaylist("PL_listener_copy", input.title)
                coEvery { api.addVideosToRemotePlaylist("PL_listener_copy", listOf("playlist001")) } returns true
                val sync = YtMusicSyncManager(repo, api, auth, prefs, library, this)
                assertThat(sync.syncNow()).isTrue()
                val completed = sync.state.value as YtSyncState.Completed
                assertThat(completed.syncedPlaylists).isEqualTo(1)
                assertThat(completed.failedPlaylists).isEqualTo(0)
                coVerify(exactly = 1) { api.createRemotePlaylist(input.title) }
                coVerify(exactly = 1) { api.addVideosToRemotePlaylist("PL_listener_copy", listOf("playlist001")) }
                row = repo.getAll().single()
            } finally {
                viewModel?.viewModelScope?.cancel()
                Dispatchers.resetMain()
                db.close()
            }
        }
        val artwork = mockk<ArtworkViewModel>(relaxUnitFun = true)
        every { artwork.resolved } returns MutableStateFlow(emptyMap())
        every { artwork.isCellular } returns MutableStateFlow(false)
        val player = mockk<MusicPlayer>(relaxUnitFun = true)
        every { player.listPlaybackState } returns MutableStateFlow(ListPlaybackState())
        val model = mockk<PlaylistViewModel>(relaxUnitFun = true)
        every { model.uiState } returns MutableStateFlow(PlaylistUiState(detailPlaylist = row))
        every { model.syncedPlaylistIds } returns MutableStateFlow(emptySet())
        val showDetail = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalArtworkViewModel provides artwork, LocalMusicPlayer provides player) {
                if (showDetail.value) {
                    PlaylistDetailScreen(row.id, onBack = {}, viewModel = model)
                } else {
                    PlaylistCard(
                        row, isNewest = false, position = GroupPosition.SINGLE, isThisPlaylistPlaying = false,
                        onClick = { showDetail.value = true }, onExport = {}, onRename = {}, onEditCover = {},
                        onTogglePin = {}, onDownload = {}, onDelete = {}, onMakeLocal = {}, onPlay = {},
                    )
                }
            }
        }
        compose.onNodeWithText(input.title).assertIsDisplayed()
        compose.onNodeWithText("Original curator", substring = true).assertIsDisplayed()
        compose.onNodeWithText("1 tracks", substring = true).assertIsDisplayed()
        compose.onNodeWithText(input.title).performClick()
        compose.onNodeWithText("Original curator", substring = true).assertIsDisplayed()
        compose.onNodeWithText("1 songs", substring = true).assertIsDisplayed()
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@OptIn(ExperimentalCoroutinesApi::class)
class Issue914SyncTest : Issue914Fixture() {
    @Test fun syncDoesNotCreditCountLeftInCacheByEarlierParser() = runTest {
        val repo = mockk<PlaylistRepository>()
        every { repo.playlists } returns MutableStateFlow(emptyList())
        coEvery { prefs.cachedLibraryPlaylists(account.channelScopeKey()) } returns listOf(
            YtCachedLibraryPlaylist(input.id, input.title, author = "12 songs", artworkUrl = "https://example.org/cover"))
        coEvery { api.fetchLibraryPlaylists() } returns listOf(YouTubePlaylistSummary(input.id, input.title, trackCountText = "12 songs"))
        val manager = YtMusicLibraryManager(RuntimeEnvironment.getApplication(), auth, prefs, api, mockk(), repo, backgroundScope)
        val row = manager.playlists.first { list -> list.any { it.remotePlaylistId == input.id && it.remoteTrackCount == 12 } }
            .single { it.remotePlaylistId == input.id }
        assertThat(row.youtubeCreator).isNull()
    }

    @Test fun refreshUsesCreatorLearnedFromDetailEvenWhenTheCountHasNotChanged() = runTest {
        val repo = mockk<PlaylistRepository>()
        every { repo.playlists } returns MutableStateFlow(emptyList())
        coEvery { repo.getAll() } returns emptyList()
        coEvery { repo.save(any(), any(), any(), any(), any()) } answers {
            SavedPlaylist(1L, firstArg(), secondArg(), thirdArg(), arg(3), 0L)
        }
        val importer = PlaylistImportManager(repo, mockk(), mockk(), mockk(), mockk())
        coEvery { prefs.cachedLibraryPlaylists(account.channelScopeKey()) } returns emptyList()
        val songs = input.tracks + YouTubeMusicTrack("playlist002", "Second song", "Band")
        coEvery { api.fetchLibraryPlaylists() } returns listOf(YouTubePlaylistSummary(
            input.id, input.title, author = account.accountName, trackCountText = "2 tracks", artworkUrl = "https://example.org/cover"))
        coEvery { api.fetchPlaylist(input.id, null, true, any()) } returns input.copy(tracks = songs, trackCount = 2)
        val manager = YtMusicLibraryManager(RuntimeEnvironment.getApplication(), auth, prefs, api, importer, repo, backgroundScope)
        val before = manager.playlists.first { list -> list.any { it.remotePlaylistId == input.id } }.single { it.remotePlaylistId == input.id }
        val detail = requireNotNull(manager.loadDetail(before.id))
        assertThat(detail.youtubeCreator).isEqualTo("Original curator")
        val sync = YtMusicSyncManager(repo, api, auth, prefs, manager, backgroundScope)
        assertThat(sync.syncNow()).isTrue()
        coVerify(atLeast = 2) { api.fetchLibraryPlaylists() }
        runCurrent()
        val after = manager.playlists.value.single { it.remotePlaylistId == input.id }
        assertThat(after.youtubeCreator).isEqualTo("Original curator")

        coEvery { api.fetchPlaylist(input.id, null, any(), any()) } returns input.copy(author = account.accountName, tracks = songs, trackCount = 2)
        val imported = requireNotNull(manager.makeLocal(before.id))
        assertThat(imported.youtubeCreator).isEqualTo("Original curator")
    }
}
