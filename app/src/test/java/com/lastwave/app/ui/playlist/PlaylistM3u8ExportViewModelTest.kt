package com.lastwave.app.ui.playlist

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.playlist.PlaylistExportEvents
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.data.ytmusic.YtMusicPreferences
import com.lastwave.app.util.FileExportHelper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistM3u8ExportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<PlaylistRepository>(relaxed = true)
    private val ytPreferences = mockk<YtMusicPreferences>()
    private val library = mockk<YtMusicLibraryManager>(relaxed = true)
    private val spotify = mockk<SpotifyPreferences>()
    private val settings = mockk<SettingsPreferences>()
    private val exportEvents = mockk<PlaylistExportEvents>()
    private val fileExportHelper = mockk<FileExportHelper>(relaxed = true)
    private val savedState = SavedStateHandle()
    private lateinit var viewModel: PlaylistViewModel

    private val local = GeneratedTrack("First", "Artist A", url = "/storage/emulated/0/Music/First.mp3")
    private val streamed = GeneratedTrack("Streamed", "Artist B", url = "https://stream.example.com/audio?token=SECRET")
    private val localSecond = GeneratedTrack("Second", "Artist C", url = "content://media/external/audio/media/42")
    private val mixedPlaylist = SavedPlaylist(1L, "Road Trip", "", "custom", listOf(local, streamed, localSecond), 0L)
    private val streamingOnly = SavedPlaylist(2L, "Streams", "", "custom", listOf(streamed), 0L)
    private val localPlaylist = SavedPlaylist(3L, "Offline", "", "custom", listOf(local), 0L)
    private val emptyPlaylist = SavedPlaylist(4L, "Empty", "", "custom", emptyList(), 0L)
    private val allPlaylists = listOf(mixedPlaylist, streamingOnly, localPlaylist, emptyPlaylist)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.getAll() } returns allPlaylists
        coEvery { repository.getById(any()) } answers { allPlaylists.firstOrNull { it.id == firstArg<Long>() } }
        every { repository.changes } returns MutableSharedFlow()
        every { library.playlists } returns MutableStateFlow(emptyList())
        every { ytPreferences.syncedPlaylistIds } returns MutableStateFlow(null)
        every { spotify.isConnected } returns MutableStateFlow(false)
        every { settings.settings } returns MutableStateFlow(MiscSettings())
        every { exportEvents.failures } returns MutableSharedFlow()
        every { fileExportHelper.sanitizeFilename(any()) } answers { firstArg() }
        viewModel = createViewModel()
    }

    private fun createViewModel(handle: SavedStateHandle = savedState) = PlaylistViewModel(
        playlistRepository = repository,
        artworkRepository = mockk(relaxed = true),
        authRepository = mockk(relaxed = true),
        fileExportHelper = fileExportHelper,
        exportEvents = exportEvents,
        ytMusicPreferences = ytPreferences,
        ytMusicSyncManager = mockk(relaxed = true),
        ytMusicLibraryManager = library,
        trackDownloadManager = mockk(relaxed = true),
        routeNavigator = mockk(relaxed = true),
        localMusicLibrary = mockk(relaxed = true),
        localOfflineRepository = mockk(relaxed = true),
        spotifyPlaylistImporter = mockk(relaxed = true),
        spotifyPreferences = spotify,
        settingsPreferences = settings,
        likedSongsManager = mockk(relaxed = true),
        savedLibraryCollections = mockk(relaxed = true) {
            every { albums } returns MutableStateFlow(emptyList())
            every { artists } returns MutableStateFlow(emptyList())
        },
        innerTubeMusicApi = mockk(relaxed = true),
        ytMusicAuthManager = mockk(relaxed = true) {
            every { connection } returns MutableStateFlow(com.lastwave.app.data.ytmusic.YtConnection.DISCONNECTED)
        },
        artistAlbumNavigator = mockk(relaxed = true),
        savedStateHandle = handle,
    )

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun m3u8SaveRequestsPickerForPlaylistWithLocalFiles() = runTest(dispatcher) {
        runCurrent()
        viewModel.openExportSheet(mixedPlaylist.id)
        val suggestedFilename = viewModel.prepareM3u8Export(mixedPlaylist.id)
        runCurrent()

        assertThat(suggestedFilename).isEqualTo("Road Trip.m3u8")
        val state = viewModel.uiState.value
        assertThat(state.exportSheetForPlaylistId).isNull()
        assertThat(state.pendingM3u8Export).isEqualTo(PendingM3u8Export(mixedPlaylist.id, "Road Trip.m3u8"))
        assertThat(state.toastMessage).isNull()
    }

    @Test
    fun m3u8SaveForStreamingOnlyPlaylistExplainsAndNeverOpensPicker() = runTest(dispatcher) {
        runCurrent()
        viewModel.openExportSheet(streamingOnly.id)
        val suggestedFilename = viewModel.prepareM3u8Export(streamingOnly.id)
        runCurrent()

        assertThat(suggestedFilename).isNull()
        val state = viewModel.uiState.value
        assertThat(state.pendingM3u8Export).isNull()
        assertThat(state.exportSheetForPlaylistId).isNull()
        assertThat(state.toastMessage)
            .isEqualTo("M3U8 export includes only files stored on this device. Skipped 1 streaming-only track.")
    }

    @Test
    fun m3u8SaveForEmptyPlaylistExplainsThereIsNothingToExport() = runTest(dispatcher) {
        runCurrent()
        assertThat(viewModel.prepareM3u8Export(emptyPlaylist.id)).isNull()
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.pendingM3u8Export).isNull()
        assertThat(state.toastMessage).isEqualTo("No local files to export as M3U8.")
    }

    @Test
    fun completingM3u8ExportWritesLocalOnlyContentToPickedUri() = runTest(dispatcher) {
        runCurrent()
        val uri = mockk<Uri>()
        val written = slot<String>()
        coEvery { fileExportHelper.writeTextToUri(uri, capture(written)) } returns 128L
        viewModel.prepareM3u8Export(mixedPlaylist.id)
        runCurrent()
        viewModel.completeM3u8Export(uri)
        runCurrent()

        coVerify(exactly = 1) { fileExportHelper.writeTextToUri(uri, any()) }
        assertThat(written.captured).isEqualTo(
            "#EXTM3U\n" +
                "#PLAYLIST:Road Trip\n" +
                "#EXTINF:-1,Artist A - First\n" +
                "/storage/emulated/0/Music/First.mp3\n" +
                "#EXTINF:-1,Artist C - Second\n" +
                "content://media/external/audio/media/42\n",
        )
        assertThat(written.captured).doesNotContain("https://")
        assertThat(written.captured).doesNotContain("SECRET")
        val state = viewModel.uiState.value
        assertThat(state.pendingM3u8Export).isNull()
        assertThat(state.toastMessage).isEqualTo("Saved Road Trip.m3u8. Skipped 1 streaming-only track.")
    }

    @Test
    fun completingCleanM3u8ExportUsesSavedMessage() = runTest(dispatcher) {
        runCurrent()
        val uri = mockk<Uri>()
        coEvery { fileExportHelper.writeTextToUri(uri, any()) } returns 64L
        viewModel.prepareM3u8Export(localPlaylist.id)
        runCurrent()
        viewModel.completeM3u8Export(uri)
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.pendingM3u8Export).isNull()
        assertThat(state.toastMessage).isEqualTo("Saved Offline.m3u8")
    }

    @Test
    fun cancelledPickerClearsPendingWithoutWriting() = runTest(dispatcher) {
        runCurrent()
        viewModel.prepareM3u8Export(mixedPlaylist.id)
        runCurrent()
        viewModel.completeM3u8Export(null)
        runCurrent()

        assertThat(viewModel.uiState.value.pendingM3u8Export).isNull()
        coVerify(exactly = 0) { fileExportHelper.writeTextToUri(any(), any()) }
        assertThat(viewModel.uiState.value.toastMessage).isNull()
    }

    @Test
    fun writeFailureReportsErrorAndClearsPending() = runTest(dispatcher) {
        runCurrent()
        val uri = mockk<Uri>()
        coEvery { fileExportHelper.writeTextToUri(uri, any()) } throws IOException("disk full")
        viewModel.prepareM3u8Export(localPlaylist.id)
        runCurrent()
        viewModel.completeM3u8Export(uri)
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.pendingM3u8Export).isNull()
        assertThat(state.toastMessage).isEqualTo("Couldn't save Offline.m3u8. Try again.")
    }

    @Test
    fun m3u8ShareSharesOnlyLocalContentAndReportsSkippedTracks() = runTest(dispatcher) {
        runCurrent()
        val sharedContent = slot<String>()
        every { fileExportHelper.shareFile(any(), capture(sharedContent), any()) } returns Unit
        viewModel.openExportSheet(mixedPlaylist.id)
        viewModel.exportShare(mixedPlaylist.id, ExportFormat.M3U8)
        runCurrent()

        verify(exactly = 1) { fileExportHelper.shareFile("Road Trip.m3u8", any(), "audio/x-mpegurl") }
        assertThat(sharedContent.captured).contains("/storage/emulated/0/Music/First.mp3")
        assertThat(sharedContent.captured).doesNotContain("https://")
        assertThat(sharedContent.captured).doesNotContain("SECRET")
        assertThat(viewModel.uiState.value.exportSheetForPlaylistId).isNull()
        assertThat(viewModel.uiState.value.toastMessage)
            .isEqualTo("Shared Road Trip.m3u8. Skipped 1 streaming-only track.")
    }

    @Test
    fun m3u8ShareWithOnlyStreamingTracksDoesNotShare() = runTest(dispatcher) {
        runCurrent()
        viewModel.openExportSheet(streamingOnly.id)
        viewModel.exportShare(streamingOnly.id, ExportFormat.M3U8)
        runCurrent()

        verify(exactly = 0) { fileExportHelper.shareFile(any(), any(), any()) }
        assertThat(viewModel.uiState.value.exportSheetForPlaylistId).isNull()
        assertThat(viewModel.uiState.value.toastMessage)
            .isEqualTo("M3U8 export includes only files stored on this device. Skipped 1 streaming-only track.")
    }

    @Test
    fun csvAndM3uSaveKeepWritingToAppDocuments() = runTest(dispatcher) {
        runCurrent()
        viewModel.exportSave(localPlaylist.id, ExportFormat.CSV)
        viewModel.exportSave(localPlaylist.id, ExportFormat.M3U)
        runCurrent()

        verify(exactly = 1) { fileExportHelper.saveToDocuments("Offline.csv", "Track,Artist\nFirst,Artist A") }
        verify(exactly = 1) {
            fileExportHelper.saveToDocuments(
                "Offline(AiMix).m3u",
                "#EXTM3U\n#PLAYLIST:Offline\n#EXTINF:-1,Artist A - First\n/storage/emulated/0/Music/First.mp3\n",
            )
        }
        assertThat(viewModel.uiState.value.toastMessage).isEqualTo("Saved Offline(AiMix).m3u")
    }

    @Test
    fun exportSaveWithM3u8DoesNotWriteToAppDocuments() = runTest(dispatcher) {
        runCurrent()
        viewModel.exportSave(localPlaylist.id, ExportFormat.M3U8)
        runCurrent()

        verify(exactly = 0) { fileExportHelper.saveToDocuments(any(), any()) }
        assertThat(viewModel.uiState.value.pendingM3u8Export).isNull()
    }

    @Test
    fun failedPickerLaunchClearsPendingExport() = runTest(dispatcher) {
        runCurrent()
        assertThat(viewModel.prepareM3u8Export(mixedPlaylist.id)).isEqualTo("Road Trip.m3u8")
        runCurrent()
        viewModel.cancelPendingM3u8Export()
        runCurrent()

        assertThat(viewModel.uiState.value.pendingM3u8Export).isNull()
        val recreated = createViewModel()
        assertThat(recreated.uiState.value.pendingM3u8Export).isNull()
        recreated.viewModelScope.cancel()
    }

    @Test
    fun recreatedViewModelRestoresPendingExportAndReloadsPlaylistForWrite() = runTest(dispatcher) {
        runCurrent()
        viewModel.prepareM3u8Export(mixedPlaylist.id)
        runCurrent()
        viewModel.viewModelScope.cancel()

        // Process death while the picker is open: the recreated ViewModel gets
        // the saved state, and its playlist list has not loaded yet.
        val loadGate = CompletableDeferred<List<SavedPlaylist>>()
        coEvery { repository.getAll() } coAnswers { loadGate.await() }
        viewModel = createViewModel()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
        assertThat(viewModel.uiState.value.pendingM3u8Export)
            .isEqualTo(PendingM3u8Export(mixedPlaylist.id, "Road Trip.m3u8"))

        val uri = mockk<Uri>()
        val written = slot<String>()
        coEvery { fileExportHelper.writeTextToUri(uri, capture(written)) } returns 128L
        viewModel.completeM3u8Export(uri)
        runCurrent()

        coVerify(exactly = 1) { repository.getById(mixedPlaylist.id) }
        coVerify(exactly = 1) { fileExportHelper.writeTextToUri(uri, any()) }
        assertThat(written.captured).contains("/storage/emulated/0/Music/First.mp3")
        assertThat(written.captured).doesNotContain("https://")
        assertThat(viewModel.uiState.value.toastMessage)
            .isEqualTo("Saved Road Trip.m3u8. Skipped 1 streaming-only track.")

        val afterRestart = createViewModel()
        assertThat(afterRestart.uiState.value.pendingM3u8Export).isNull()
        afterRestart.viewModelScope.cancel()
        loadGate.complete(allPlaylists)
        runCurrent()
    }

    @Test
    fun leavingScreenDuringWriteStillWritesThePickedFile() = runTest(dispatcher) {
        runCurrent()
        val uri = mockk<Uri>()
        coEvery { fileExportHelper.writeTextToUri(uri, any()) } returns 128L
        viewModel.prepareM3u8Export(localPlaylist.id)
        runCurrent()

        viewModel.completeM3u8Export(uri)
        // Detail screen pops before the write coroutine gets to run.
        viewModel.viewModelScope.cancel()
        runCurrent()

        coVerify(exactly = 1) { fileExportHelper.writeTextToUri(uri, any()) }
        assertThat(viewModel.uiState.value.toastMessage).isEqualTo("Saved Offline.m3u8")
    }
}
