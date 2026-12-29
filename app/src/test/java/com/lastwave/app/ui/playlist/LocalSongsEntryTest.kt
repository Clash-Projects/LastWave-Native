package com.lastwave.app.ui.playlist

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalMusicLibrary
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.playback.ListPlaybackState
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.theme.LocalIosTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w411dp-h891dp")
class LocalSongsEntryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun materialEntry() = openLocalSongs(false)
    @Test fun iosEntry() = openLocalSongs(true)

    private fun openLocalSongs(ios: Boolean) {
        val scan = MutableStateFlow<LocalMusicLibrary.ImportState>(LocalMusicLibrary.ImportState.Idle)
        val library = mockk<LocalMusicLibrary>()
        every { library.state } returns scan
        every { library.folders } returns MutableStateFlow(emptyList())
        every { library.trackFolders } returns MutableStateFlow(emptyMap())
        every { library.autoScanEnabled } returns MutableStateFlow(false)
        every { library.filterNonMusicAudio } returns MutableStateFlow(true)
        every { library.storageBytes() } returns 0L
        val offline = mockk<LocalOfflineRepository>()
        every { offline.likedUrls } returns MutableStateFlow(emptySet())
        every { offline.playlists } returns MutableStateFlow(emptyList())
        val player = mockk<MusicPlayer>()
        every { player.listPlaybackState } returns MutableStateFlow(ListPlaybackState())
        val artwork = mockk<ArtworkViewModel>(relaxUnitFun = true)
        every { artwork.resolved } returns MutableStateFlow(emptyMap())
        every { artwork.isCellular } returns MutableStateFlow(false)
        val model = LocalMusicHubViewModel(library, offline, player, mockk(), SavedStateHandle())
        val opened = mutableStateOf(false)
        val songs = mutableStateOf(SavedPlaylist(1L, "Device songs", "", LOCAL_SONGS_MODE, emptyList(), 0L))
        try {
            compose.setContent {
                CompositionLocalProvider(LocalIosTheme provides ios, LocalMusicPlayer provides player,
                    LocalArtworkViewModel provides artwork) {
                    if (opened.value) LocalMusicHub(songs.value, onBack = { opened.value = false }, viewModel = model)
                    else LocalSongsHeroCard(songs.value, false, "", onClick = { opened.value = true })
                }
            }
            compose.onNodeWithText("Local songs").performClick()
            compose.onNodeWithText("Device songs").assertIsDisplayed()
            compose.onNodeWithText("Device audio permission needed").assertIsDisplayed()
            compose.runOnIdle { scan.value = LocalMusicLibrary.ImportState.Scanning(3) }
            compose.onNodeWithText("3 files found", substring = true).assertIsDisplayed()
            compose.runOnIdle {
                scan.value = LocalMusicLibrary.ImportState.Idle
                songs.value = songs.value.copy(tracks = (1..40).map {
                    GeneratedTrack(name = "Track $it", artist = "Test", url = "/Music/${if (it == 2) 1 else it}.mp3", durationMs = 180000L,
                        artworkUrl = if (it == 1) "file:///Music/art.jpg" else null)
                })
            }
            compose.onNodeWithContentDescription("Grid view").assertIsDisplayed()
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(12)
            compose.onAllNodesWithText("Track ", substring = true, useUnmergedTree = true).onFirst().assertIsDisplayed()
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
            compose.onNodeWithText("Device songs").assertIsDisplayed()
        } finally {
            model.viewModelScope.cancel()
        }
    }
}
