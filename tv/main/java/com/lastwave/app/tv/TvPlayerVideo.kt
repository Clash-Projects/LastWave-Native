package com.lastwave.app.tv

import com.lastwave.app.ui.common.ExplicitTitle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.keepScreenOn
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
    val play = remember { FocusRequester() }
    LaunchedEffect(shown) {
        viewModel.setVideoActive(true)
        viewModel.loadVideo(shown.title, shown.artist, shown.videoId, shown.durationMs)
    }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.setVideoActive(false)
            // Gives the TV's video decoder back. Opening the video again loads it where the song is.
            viewModel.player.stop()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val failure = video as? SyncedVideoUiState.Error
        val autoHide = rememberTvAutoHide(chrome.isPlaying && failure == null)
        val controlsAlpha by animateFloatAsState(if (autoHide.visible) 1f else 0f, label = "tvVideoControls")
        Box(Modifier.fillMaxSize().background(Color.Black).then(if (chrome.isPlaying) Modifier.keepScreenOn() else Modifier).tvMediaKeys().onPreviewKeyEvent(autoHide::onKey).tvTouchWakes(autoHide, !autoHide.visible)) {
            if (failure != null) Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
                TvMessage(failure.message) {
                    // This button goes away with the message, so the focus moves on first.
                    play.requestFocus()
                    viewModel.retry(shown.title, shown.artist, shown.videoId, shown.durationMs)
                }
            } else {
                // Native video keeps its muted renderer, stream headers, decoder fallback and audio-clock sync.
                // The remote's controls sit over it; its own touch controls never take the focus.
                SyncedCoverVideoPlayer(
                    shown, player, onCloseVideo = onDismiss,
                    modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
                    viewModel = viewModel,
                )
                // Keeps fingers off the phone's controls underneath.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { })
            }
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = controlsAlpha }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(start = 48.dp, end = 48.dp, top = 64.dp, bottom = 27.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExplicitTitle(shown.isExplicit, tagColor = Color.White, tagSize = TvTagSize) {
                    Text(shown.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(shown.artist, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvIconButton(if (chrome.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (chrome.isPlaying) "Pause" else "Play", player::togglePlayPause, Modifier.focusRequester(play), filled = true)
                    TvIconButton(Icons.Rounded.Replay10, "Back 10 seconds", { seekRelative(player, -10_000L) }, filled = true)
                    TvIconButton(Icons.Rounded.Forward10, "Forward 10 seconds", { seekRelative(player, 10_000L) }, filled = true)
                    Spacer(Modifier.weight(1f))
                    TvButton("Quality", { quality = true }, icon = Icons.Rounded.HighQuality)
                    TvButton("Choose video", { viewModel.openVideoPicker(shown.title, shown.artist, shown.videoId, shown.durationMs) }, icon = Icons.Rounded.VideoLibrary)
                    TvButton("Close", onDismiss, icon = Icons.Rounded.Close)
                }
            }
        }
        LaunchedEffect(Unit) { play.requestFocus() }
    }
    if (quality) {
        val ready = video as? SyncedVideoUiState.Ready
        val streams = ready?.bundle?.availableStreams.orEmpty().distinctBy { it.height }.sortedByDescending { it.height ?: 0 }
        TvOptionsDialog(
            "Video quality",
            listOf(TvOption("Auto", ready?.isAuto != false) { viewModel.selectQuality(null) }) + streams.map { stream ->
                TvOption(stream.displayQuality, ready?.isAuto == false && stream.height == ready.selectedHeight) { viewModel.selectQuality(stream.height) }
            },
        ) { quality = false }
    }
    TvPlayerVideoPicker(viewModel, shown)
}

@Composable
private fun TvPlayerVideoPicker(viewModel: SyncedVideoViewModel, track: PlayableTrack) {
    val picker by viewModel.videoPickerState.collectAsStateWithLifecycle()
    var link by remember(track) { mutableStateOf("") }
    var invalidLink by remember { mutableStateOf(false) }
    if (picker != VideoPickerUiState.Hidden) TvPlayerDialog("Choose a music video", viewModel::dismissVideoPicker) {
        item { TvTextField(link, { link = it; invalidLink = false }, "YouTube link or video ID", error = invalidLink) }
        if (link.isNotBlank()) item { TvButton("Use video link", { invalidLink = !viewModel.selectVideoUrl(link) }, Modifier.fillMaxWidth()) }
        item { TvButton("Use automatic match", viewModel::clearVideoOverride, Modifier.fillMaxWidth()) }
        when (val state = picker) {
            VideoPickerUiState.Hidden -> Unit
            VideoPickerUiState.Loading -> item { TvLoading("Searching for music videos") }
            is VideoPickerUiState.Error -> item { TvMessage(state.message) { viewModel.openVideoPicker(track.title, track.artist, track.videoId, track.durationMs) } }
            is VideoPickerUiState.Results -> items(state.candidates, key = { it.videoId }) { candidate ->
                TvButton("${candidate.title} · ${candidate.channel}", { viewModel.selectVideo(candidate) }, Modifier.fillMaxWidth())
            }
        }
    }
}
