package com.lastwave.app.ui.album

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.download.DownloadProgress
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.model.AlbumPageData
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.repository.AlbumRepository
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en")
class AlbumViewModelTest {
    private val context: android.content.Context = RuntimeEnvironment.getApplication()
    private val repository = mockk<AlbumRepository>()
    private val playlistRepository = mockk<PlaylistRepository>(relaxed = true)
    private val savedLibraryCollections = mockk<com.lastwave.app.data.playlist.SavedLibraryCollections>(relaxed = true)
    private val innerTubeMusicApi = mockk<com.lastwave.app.data.music.InnerTubeMusicApi>(relaxed = true)
    private val musicPlayer = mockk<MusicPlayer>(relaxed = true)
    private val settingsPreferences = mockk<SettingsPreferences>(relaxed = true)
    private val downloadsFlow = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    private val downloadManager = mockk<TrackDownloadManager>(relaxed = true)
    private val mainDispatcher = UnconfinedTestDispatcher()
    private val testScheduler get() = mainDispatcher.scheduler
    private lateinit var applicationScope: CoroutineScope
    private lateinit var viewModel: AlbumViewModel

    private fun track(title: String, artist: String = "Artist") = PlayableTrack(
        title = title,
        artist = artist,
        album = "Test Album",
        artworkUrl = "https://art/x.jpg",
        videoId = "vid_$title",
        durationMs = 201_000L,
    )

    private fun album(vararg tracks: PlayableTrack) = AlbumPageData(
        title = "Test Album",
        artist = "Artist",
        browseId = "MPRE123",
        tracks = tracks.toList(),
    )

    private fun key(title: String, artist: String = "Artist") =
        TrackDownloadManager.makeDownloadKey(title, artist)

    private fun progress(title: String, percent: Int) = DownloadProgress(
        key = key(title),
        title = title,
        artist = "Artist",
        progressPercent = percent,
    )

    private fun waitUntil(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition() && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(20)
        }
        assertThat(condition()).isTrue()
    }

    private fun createLoadedViewModel(data: AlbumPageData): AlbumViewModel {
        coEvery { repository.getAlbumDetails(any(), any(), any(), any()) } returns data
        viewModel = AlbumViewModel(
            context,
            repository,
            playlistRepository,
            savedLibraryCollections,
            innerTubeMusicApi,
            musicPlayer,
            settingsPreferences,
            downloadManager,
            applicationScope,
        )
        viewModel.loadAlbum(data.title, data.artist, data.browseId)
        waitUntil { viewModel.uiState.value is AlbumUiState.Success }
        return viewModel
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        applicationScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        every { settingsPreferences.settings } returns flowOf(MiscSettings())
        every { downloadManager.downloads } returns downloadsFlow
        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns false
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) {
            viewModel.viewModelScope.cancel()
        }
        applicationScope.cancel()
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun downloadAlbumQueuesMissingTracksAndSkipsSavedOnes() {
        coEvery { downloadManager.isTrackDownloaded("Two", "Artist") } returns true
        createLoadedViewModel(album(track("One"), track("Two"), track("Three")))
        waitUntil { viewModel.downloadUiState.value.downloadedCount == 1 }
        assertThat(viewModel.downloadUiState.value.totalCount).isEqualTo(3)
        assertThat(viewModel.downloadUiState.value.allDownloaded).isFalse()

        viewModel.downloadAlbum()

        verify(exactly = 1) {
            downloadManager.downloadTrack("One", "Artist", "Test Album", "https://art/x.jpg", null, "vid_One", 201_000L, null)
        }
        verify(exactly = 1) {
            downloadManager.downloadTrack("Three", "Artist", "Test Album", "https://art/x.jpg", null, "vid_Three", 201_000L, null)
        }
        verify(exactly = 0) {
            downloadManager.downloadTrack("Two", any(), any(), any(), any(), any(), any(), any())
        }
        assertThat(viewModel.downloadUiState.value.notice).isNull()
    }

    @Test
    fun duplicateAlbumRowsShareOneDownloadRequest() {
        createLoadedViewModel(album(track("One"), track("One"), track("Two")))
        waitUntil { viewModel.downloadUiState.value.totalCount == 2 }

        viewModel.downloadAlbum()

        verify(exactly = 1) {
            downloadManager.downloadTrack("One", "Artist", "Test Album", "https://art/x.jpg", null, "vid_One", 201_000L, null)
        }
        verify(exactly = 1) {
            downloadManager.downloadTrack("Two", "Artist", "Test Album", "https://art/x.jpg", null, "vid_Two", 201_000L, null)
        }
    }

    @Test
    fun downloadAlbumSkipsTracksAlreadyTransferring() {
        every { downloadManager.isDownloading("One", "Artist") } returns true
        createLoadedViewModel(album(track("One"), track("Two")))

        viewModel.downloadAlbum()

        verify(exactly = 0) {
            downloadManager.downloadTrack("One", any(), any(), any(), any(), any(), any(), any())
        }
        verify(exactly = 1) {
            downloadManager.downloadTrack("Two", "Artist", "Test Album", "https://art/x.jpg", null, "vid_Two", 201_000L, null)
        }
    }

    @Test
    fun downloadAlbumWhenEverythingIsSavedOrRunningReportsWhyNothingQueued() {
        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns true
        createLoadedViewModel(album(track("One"), track("Two")))
        waitUntil { viewModel.downloadUiState.value.allDownloaded }

        viewModel.downloadAlbum()
        waitUntil { viewModel.downloadUiState.value.notice != null }
        assertThat(viewModel.downloadUiState.value.notice).isEqualTo("All songs already downloaded")
        verify(exactly = 0) {
            downloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }

        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns false
        every { downloadManager.isDownloading(any(), any()) } returns true
        viewModel.downloadAlbum()
        waitUntil { viewModel.downloadUiState.value.notice == "Album download is already in progress" }
        verify(exactly = 0) {
            downloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun cancelAlbumDownloadsOnlyCancelsThisAlbumsActiveTracks() {
        every { downloadManager.isDownloading("Two", "Artist") } returns true
        createLoadedViewModel(album(track("One"), track("Two"), track("Three")))

        viewModel.cancelAlbumDownloads()

        verify(exactly = 1) { downloadManager.cancelDownload("Two", "Artist") }
        verify(exactly = 0) { downloadManager.cancelDownload("One", "Artist") }
        verify(exactly = 0) { downloadManager.cancelDownload("Three", "Artist") }
        assertThat(viewModel.downloadUiState.value.notice).isEqualTo("Cancelled 1 downloads")

        every { downloadManager.isDownloading(any(), any()) } returns false
        viewModel.cancelAlbumDownloads()
        assertThat(viewModel.downloadUiState.value.notice).isEqualTo("No active album downloads")
    }

    @Test
    fun progressAndCompletionFollowDownloadManagerState() {
        createLoadedViewModel(album(track("One"), track("Two")))
        waitUntil { viewModel.downloadUiState.value.totalCount == 2 }

        downloadsFlow.value = mapOf(key("One") to progress("One", 50))
        waitUntil { viewModel.downloadUiState.value.activeCount == 1 }
        assertThat(viewModel.downloadUiState.value.isDownloading).isTrue()
        assertThat(viewModel.downloadUiState.value.progressPercent).isEqualTo(25)

        // First track lands on disk and leaves the transfer set.
        coEvery { downloadManager.isTrackDownloaded("One", "Artist") } returns true
        downloadsFlow.value = emptyMap()
        waitUntil {
            viewModel.downloadUiState.value.downloadedCount == 1 && !viewModel.downloadUiState.value.isDownloading
        }
        assertThat(viewModel.downloadUiState.value.allDownloaded).isFalse()

        downloadsFlow.value = mapOf(key("Two") to progress("Two", 80))
        waitUntil { viewModel.downloadUiState.value.activeCount == 1 }
        assertThat(viewModel.downloadUiState.value.progressPercent).isEqualTo((100 + 80) / 2)

        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns true
        downloadsFlow.value = emptyMap()
        waitUntil { viewModel.downloadUiState.value.allDownloaded }
        assertThat(viewModel.downloadUiState.value.progressPercent).isEqualTo(100)
        assertThat(viewModel.downloadUiState.value.downloadedCount).isEqualTo(2)
    }

    @Test
    fun cancelDuringSavedCheckStopsQueueingRemainingSongs() {
        val slowCheck = CompletableDeferred<Boolean>()
        coEvery { downloadManager.isTrackDownloaded("Two", "Artist") } coAnswers { slowCheck.await() }
        createLoadedViewModel(album(track("One"), track("Two"), track("Three")))
        testScheduler.runCurrent()

        viewModel.downloadAlbum()
        testScheduler.runCurrent()
        viewModel.cancelAlbumDownloads()
        slowCheck.complete(false)
        testScheduler.advanceUntilIdle()

        verify(exactly = 0) {
            downloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
        assertThat(viewModel.downloadUiState.value.notice).isEqualTo("No active album downloads")
    }

    @Test
    fun leavingTheAlbumPageDoesNotStopQueueingMissingSongs() {
        val slowCheck = CompletableDeferred<Boolean>()
        coEvery { downloadManager.isTrackDownloaded("Two", "Artist") } coAnswers { slowCheck.await() }
        createLoadedViewModel(album(track("One"), track("Two")))
        testScheduler.runCurrent()

        viewModel.downloadAlbum()
        testScheduler.runCurrent()
        // Popping the album page cancels viewModelScope while the saved-track check runs.
        viewModel.viewModelScope.cancel()
        slowCheck.complete(false)
        testScheduler.advanceUntilIdle()

        verify(exactly = 1) {
            downloadManager.downloadTrack("One", "Artist", "Test Album", "https://art/x.jpg", null, "vid_One", 201_000L, null)
        }
        verify(exactly = 1) {
            downloadManager.downloadTrack("Two", "Artist", "Test Album", "https://art/x.jpg", null, "vid_Two", 201_000L, null)
        }
    }

    @Test
    fun queuedAlbumJobStillShowsDownloadingAndOffersCancel() {
        every { downloadManager.isDownloading("One", "Artist") } returns true
        createLoadedViewModel(album(track("One"), track("Two")))

        waitUntil {
            viewModel.downloadUiState.value.totalCount == 2 &&
                viewModel.downloadUiState.value.activeCount == 1
        }
        assertThat(viewModel.downloadUiState.value.isDownloading).isTrue()

        viewModel.cancelAlbumDownloads()

        verify(exactly = 1) { downloadManager.cancelDownload("One", "Artist") }
        verify(exactly = 0) { downloadManager.cancelDownload("Two", "Artist") }
        assertThat(viewModel.downloadUiState.value.notice).isEqualTo("Cancelled 1 downloads")
    }

    @Test
    fun refreshDownloadStatusClearsSavedStateAfterSongsAreDeleted() {
        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns true
        createLoadedViewModel(album(track("One")))
        waitUntil { viewModel.downloadUiState.value.allDownloaded }

        coEvery { downloadManager.isTrackDownloaded(any(), any()) } returns false
        viewModel.refreshDownloadStatus()

        waitUntil {
            !viewModel.downloadUiState.value.allDownloaded &&
                viewModel.downloadUiState.value.downloadedCount == 0
        }
        assertThat(viewModel.downloadUiState.value.isDownloading).isFalse()
    }
}
