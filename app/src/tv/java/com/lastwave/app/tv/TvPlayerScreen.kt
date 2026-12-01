package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.common.ArtworkImage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvNowPlayingScreen(
    onNavigate: (String) -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val stableState = remember(viewModel) {
        viewModel.fullPlayerState.map { it.copy(deckBlendTelemetry = DeckBlendTelemetry.IDLE) }.distinctUntilChanged()
    }
    val state by stableState.collectAsStateWithLifecycle(initialValue = viewModel.fullPlayerState.value)
    val extras: TvPlayerViewModel = hiltViewModel()
    val preferences by viewModel.settings.collectAsStateWithLifecycle()
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("Now playing") }
    var playlist by remember { mutableStateOf<PlayableTrack?>(null) }
    var options by remember { mutableStateOf<PlayableTrack?>(null) }
    var output by remember { mutableStateOf<String?>(null) }
    var video by remember { mutableStateOf<PlayableTrack?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val nowPlayingTab = remember { FocusRequester() }
    var restoreTabFocus by remember { mutableStateOf(false) }
    val message by extras.message.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.toastMessage.collect { notice = it } }
    BackHandler(tab != "Now playing") { tab = "Now playing"; restoreTabFocus = true }
    LaunchedEffect(restoreTabFocus) {
        if (restoreTabFocus) { nowPlayingTab.requestFocus(); restoreTabFocus = false }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Now playing", "Queue", "Lyrics").forEach { label ->
                TvButton(label, { tab = label }, if (label == "Now playing") Modifier.focusRequester(nowPlayingTab) else Modifier)
            }
            TvButton("Automix", { onNavigate("tv_automix") })
        }
        when (tab) {
            "Queue" -> TvPlayerQueue(state, viewModel.player, Modifier.weight(1f))
            "Lyrics" -> TvPlayerLyrics(viewModel, Modifier.weight(1f))
            else -> LazyColumn(
                Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    val track = state.current
                    if (track == null) {
                        TvMessage("Choose music from Home, Library or Search to start listening.")
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            ArtworkImage(
                                name = track.title, artist = track.artist, embeddedUrl = track.artworkUrl,
                                fallbackIcon = Icons.Rounded.MusicNote, decodeSizePx = 640,
                                modifier = Modifier.size(216.dp).clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(track.title, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                track.album?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                                Text(
                                    if (state.isBuffering) "Buffering…" else state.sourceLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                state.audioCodec?.let { codec ->
                                    Text(
                                        listOfNotNull(codec, state.bitrateKbps?.let { "$it kbps" }, state.samplingRateKHz?.let { "$it kHz" }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.current != null) {
                    item { TvPlayerProgress(viewModel.player) }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton("Previous", viewModel.player::previous)
                            TvButton(if (state.isPlaying) "Pause" else "Play", viewModel.player::togglePlayPause)
                            TvButton("Next", viewModel.player::next)
                            TvButton("Rewind 10s", { seekRelative(viewModel.player, -10_000L) })
                            TvButton("Forward 10s", { seekRelative(viewModel.player, 10_000L) })
                            TvButton("Stop", viewModel.player::pause)
                        }
                    }
                    item {
                        val track = state.current ?: return@item
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton(if (extras.isLiked(track, keys)) "Unlike" else "Like", { viewModel.toggleLiked(track) })
                            TvButton("Shuffle: ${if (state.shuffleEnabled) "On" else "Off"}", viewModel.player::toggleShuffle)
                            TvButton("Repeat: ${repeatLabel(state.repeatMode)}", viewModel.player::cycleRepeatMode)
                            TvButton("Add to playlist", { playlist = track })
                            TvButton("More actions", { options = track })
                            TvButton("Speed: ${state.speed}×", {
                                val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                                viewModel.player.setSpeed(speeds.firstOrNull { it > state.speed } ?: speeds.first())
                            })
                            TvButton("Pitch: ${state.pitch}×", {
                                viewModel.player.setPitch(if (state.pitch >= 1.5f) 0.5f else (state.pitch + 0.1f).coerceAtMost(1.5f))
                            })
                            TvButton("Reset speed and pitch", viewModel.player::resetPlaybackParameters)
                            TvButton(state.sleepTimerRemainingMs?.let { "Sleep: ${tvTime(it)}" } ?: "Sleep timer: Off", viewModel.player::cycleSleepTimer)
                            if (state.sleepTimerRemainingMs != null) TvButton("Cancel sleep timer", { viewModel.player.setSleepTimerMinutes(0) })
                            TvButton("Volume −", { viewModel.player.setAppVolume(state.appVolume - 0.1f) })
                            TvButton("Volume +", { viewModel.player.setAppVolume(state.appVolume + 0.1f) })
                            TvButton("Audio settings", { onNavigate("tv_audio_settings") })
                            TvButton("Signal path / USB DAC", { output = "signal" })
                            TvButton("Cast", { output = "cast" })
                            if (preferences.musicVideoEnabled) TvButton("Music video", { video = track })
                        }
                    }
                }
                state.error?.let { error -> item { TvMessage(error, viewModel.player::resume) } }
                (notice ?: message)?.let { text -> item { Text(text, style = MaterialTheme.typography.bodyLarge) } }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
    playlist?.let { track -> TvAddToPlaylistDialog(track, { playlist = null }, viewModel) }
    options?.let { track -> TvTrackActions(track, { options = null }, viewModel) }
    if (output == "cast") TvPlayerCastDialog(viewModel.player, { output = null })
    if (output == "signal") TvPlayerSignalPathDialog(viewModel.player, { output = null })
    video?.let { track -> TvPlayerVideoDialog(track, viewModel.player, { video = null }) }
}

@Composable
private fun TvPlayerProgress(player: MusicPlayer) {
    val progress by player.progressState.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Float?>(null) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${tvTime(progress.positionMs)} / ${tvTime(progress.durationMs)}", style = MaterialTheme.typography.titleMedium)
        if (progress.durationMs > 0L) {
            Slider(
                value = pending ?: (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f),
                onValueChange = { pending = it },
                onValueChangeFinished = {
                    pending?.let { player.seekTo((it * progress.durationMs).toLong()) }
                    pending = null
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
                    .onPreviewKeyEvent { event ->
                        // Sliders otherwise consume every arrow, trapping remote focus on the seekbar.
                        val direction = when (event.key) {
                            Key.DirectionUp -> FocusDirection.Up
                            Key.DirectionDown -> FocusDirection.Down
                            else -> null
                        }
                        if (direction == null) false else {
                            if (event.type == KeyEventType.KeyDown) focus.moveFocus(direction)
                            true
                        }
                    }
                    .onFocusChanged { focused = it.hasFocus }
                    .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = "Seek playback" },
            )
        }
    }
}

internal fun seekRelative(player: MusicPlayer, offsetMs: Long) {
    val progress = player.progressState.value
    val position = (progress.positionMs + offsetMs).coerceAtLeast(0L)
    player.seekTo(if (progress.durationMs > 0) position.coerceAtMost(progress.durationMs) else position)
}

internal fun tvTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1_000L
    return if (seconds >= 3_600L) "%d:%02d:%02d".format(seconds / 3_600L, seconds / 60L % 60L, seconds % 60L)
    else "%d:%02d".format(seconds / 60L, seconds % 60L)
}

private fun repeatLabel(mode: Int) = when (mode) {
    Player.REPEAT_MODE_ONE -> "One"
    Player.REPEAT_MODE_ALL -> "All"
    else -> "Off"
}
