package com.lastwave.app.ui.playlist

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.playback.ListPlaybackState
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.player.LocalMusicPlayer
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w411dp-h891dp")
class PlaylistCreatorTest {
    @get:Rule val compose = createComposeRule()

    private val shared = SavedPlaylist(
        -1L, "Road trip", "Original curator", "youtube_remote", emptyList(), 0L, remotePlaylistId = "PL_shared",
    )

    @Test fun libraryRowShowsCreatorAndKeepsTheCountWhenDetailsLoad() {
        val playlist = mutableStateOf(shared)
        compose.setContent {
            PlaylistCard(
                playlist.value, isNewest = false, position = GroupPosition.SINGLE,
                isThisPlaylistPlaying = false, onClick = {}, onExport = {}, onRename = {},
                onEditCover = {}, onTogglePin = {}, onDownload = {}, onDelete = {}, onMakeLocal = {}, onPlay = {},
            )
        }
        compose.onNodeWithText("Original curator", substring = true).assertIsDisplayed()
        compose.runOnIdle { playlist.value = playlist.value.copy(remoteTrackCount = 12) }
        compose.onNodeWithText("Original curator", substring = true).assertIsDisplayed()
        compose.onNodeWithText("12 tracks", substring = true).assertIsDisplayed()
        compose.runOnIdle { playlist.value = playlist.value.copy(subtitle = "YouTube Music • Connected account") }
        compose.onNodeWithText("YouTube Music • 12 tracks").assertIsDisplayed()
    }

    @Test fun detailShowsTheCreatorAlongsideYouTubeMusicAndTheSongCount() {
        val player = mockk<MusicPlayer>(relaxUnitFun = true)
        every { player.listPlaybackState } returns MutableStateFlow(ListPlaybackState())
        val model = mockk<PlaylistViewModel>(relaxUnitFun = true)
        every { model.uiState } returns MutableStateFlow(PlaylistUiState(detailPlaylist = shared.copy(remoteTrackCount = 12)))
        every { model.syncedPlaylistIds } returns MutableStateFlow(emptySet())
        compose.setContent {
            CompositionLocalProvider(LocalMusicPlayer provides player) {
                PlaylistDetailScreen(shared.id, onBack = {}, viewModel = model)
            }
        }
        compose.onNodeWithText("12 songs • YouTube Music", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Original curator", substring = true).assertIsDisplayed()
    }
}
