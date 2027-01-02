package com.lastwave.app.ui.playlist

import com.lastwave.app.data.download.DownloadProgress
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.lastwave.app.data.local.DownloadFolderStructure
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlaybackChromeState
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.settings.*
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "en")
class DownloadsEntryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun libraryTapShowsEmptyStateThenTabsWhenDownloadStarts() {
        val downloads = mockk<DownloadsViewModel>()
        every { downloads.downloadedTracks } returns MutableStateFlow(emptyList())
        every { downloads.downloadedAlbums } returns MutableStateFlow(emptyList())
        every { downloads.downloadedArtists } returns MutableStateFlow(emptyList())
        val active = MutableStateFlow(emptyMap<String, DownloadProgress>())
        every { downloads.activeDownloads } returns active
        every { downloads.downloadLyrics } returns MutableStateFlow(false)
        every { downloads.totalBytes } returns MutableStateFlow(0L)
        every { downloads.songSort } returns MutableStateFlow(SongSortOption.RECENT)
        every { downloads.albumSort } returns MutableStateFlow(AlbumSortOption.TITLE_AZ)
        every { downloads.artistSort } returns MutableStateFlow(ArtistSortOption.NAME_AZ)
        every { downloads.downloadFolder } returns MutableStateFlow("Music")
        every { downloads.downloadTreeUri } returns MutableStateFlow("")
        every { downloads.downloadStructure } returns MutableStateFlow(DownloadFolderStructure.entries.first())
        every { downloads.useAlbumArtistForFolders } returns MutableStateFlow(false)
        every { downloads.primaryArtistOnly } returns MutableStateFlow(false)
        every { downloads.isOnline } returns MutableStateFlow(false)
        every { downloads.deleteEvents } returns MutableSharedFlow()
        val player = mockk<MusicPlayer>()
        every { player.chromeState } returns MutableStateFlow(PlaybackChromeState())
        val opened = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalMusicPlayer provides player) {
                if (opened.value) DownloadsScreen(onBack = { opened.value = false }, viewModel = downloads)
                else DownloadsHeroCard(isThisPlaylistPlaying = false, downloadedCount = 0, onClick = { opened.value = true })
            }
        }
        compose.onNodeWithText("Downloads").performClick()
        compose.onNodeWithText("No Downloaded Songs", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle {
            active.value = mapOf("key" to DownloadProgress("key", "Example", "Test", progressPercent = 45))
        }
        compose.onNodeWithText("Songs (0)", useUnmergedTree = true).assertIsDisplayed()
    }
}
