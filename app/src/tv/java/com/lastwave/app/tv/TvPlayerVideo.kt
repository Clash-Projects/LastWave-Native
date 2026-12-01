package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.SyncedCoverVideoPlayer
import com.lastwave.app.ui.player.SyncedVideoUiState
import com.lastwave.app.ui.player.SyncedVideoViewModel
import com.lastwave.app.ui.player.VideoPickerUiState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun TvPlayerVideoDialog(
    track: PlayableTrack,
    player: MusicPlayer,
    onDismiss: () -> Unit,
    viewModel: SyncedVideoViewModel = hiltViewModel(),
) {
    val currentTrackFlow = remember(player) { player.chromeState.map { it.current }.distinctUntilChanged() }
    val current by currentTrackFlow.collectAsStateWithLifecycle(initialValue = track)
    val shown = current ?: track
    val video by viewModel.uiState.collectAsStateWithLifecycle()
    val chrome by player.listPlaybackState.collectAsStateWithLifecycle()
    var quality by remember { mutableStateOf(false) }
    val close = remember { FocusRequester() }
    LaunchedEffect(shown) {
        viewModel.setVideoActive(true)
        viewModel.loadVideo(shown.title, shown.artist, shown.videoId, shown.durationMs)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.setVideoActive(false); viewModel.player.playWhenReady = false }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(shown.title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton("Close video", onDismiss, Modifier.focusRequester(close))
                    TvButton(if (chrome.isPlaying) "Pause" else "Play", player::togglePlayPause)
                    TvButton("Rewind 10s", { seekRelative(player, -10_000L) })
                    TvButton("Forward 10s", { seekRelative(player, 10_000L) })
                    TvButton("Quality", { quality = true })
                    TvButton("Choose music video", { viewModel.openVideoPicker(shown.title, shown.artist, shown.videoId, shown.durationMs) })
                }
                if (video is SyncedVideoUiState.Error) {
                    TvMessage((video as SyncedVideoUiState.Error).message) {
                        viewModel.retry(shown.title, shown.artist, shown.videoId, shown.durationMs)
                    }
                } else {
                    // Native video keeps its muted renderer, stream headers, decoder fallback and audio-clock sync.
                    // Remote controls stay visible above it; embedded touch controls do not acquire remote focus.
                    SyncedCoverVideoPlayer(
                        shown, player, onCloseVideo = onDismiss,
                        modifier = Modifier.weight(1f).fillMaxWidth().focusProperties { canFocus = false },
                        viewModel = viewModel,
                    )
                }
            }
        }
        LaunchedEffect(Unit) { close.requestFocus() }
    }
    if (quality) TvPlayerDialog("Video quality", { quality = false }) {
        item { TvButton("Auto", { viewModel.selectQuality(null); quality = false }, Modifier.fillMaxWidth()) }
        val ready = video as? SyncedVideoUiState.Ready
        items(ready?.bundle?.availableStreams.orEmpty().distinctBy { it.height }.sortedByDescending { it.height ?: 0 }) { stream ->
            TvButton(stream.displayQuality, { viewModel.selectQuality(stream.height); quality = false }, Modifier.fillMaxWidth())
        }
    }
    TvPlayerVideoPicker(viewModel, shown)
}

@Composable
private fun TvPlayerVideoPicker(viewModel: SyncedVideoViewModel, track: PlayableTrack) {
    val picker by viewModel.videoPickerState.collectAsStateWithLifecycle()
    var link by remember(track) { mutableStateOf("") }
    var invalidLink by remember { mutableStateOf(false) }
    if (picker != VideoPickerUiState.Hidden) TvPlayerDialog("Choose a music video", viewModel::dismissVideoPicker) {
        item { OutlinedTextField(link, { link = it; invalidLink = false }, singleLine = true, label = { Text("YouTube link or video ID") }, isError = invalidLink, modifier = Modifier.fillMaxWidth()) }
        if (link.isNotBlank()) item { TvButton("Use video link", { invalidLink = !viewModel.selectVideoUrl(link) }, Modifier.fillMaxWidth()) }
        item { TvButton("Use automatic match", viewModel::clearVideoOverride, Modifier.fillMaxWidth()) }
        when (val state = picker) {
            VideoPickerUiState.Hidden -> Unit
            VideoPickerUiState.Loading -> item { Text("Searching for music videos…", style = MaterialTheme.typography.bodyLarge) }
            is VideoPickerUiState.Error -> item { TvMessage(state.message) { viewModel.openVideoPicker(track.title, track.artist, track.videoId, track.durationMs) } }
            is VideoPickerUiState.Results -> items(state.candidates, key = { it.videoId }) { candidate ->
                TvButton("${candidate.title} · ${candidate.channel}", { viewModel.selectVideo(candidate) }, Modifier.fillMaxWidth())
            }
        }
    }
}
