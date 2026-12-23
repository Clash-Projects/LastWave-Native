package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class TvPlayerPanelDialog { MORE, SONG, PLAYLIST, LYRICS, CAST, VIDEO }

@Composable
fun TvNowPlayingScreen(
    onNavigate: (String) -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val player = viewModel.player
    // The position ticks 16 times a second; the seek bar reads it on its own.
    val stableState = remember(viewModel) {
        viewModel.fullPlayerState.map { it.copy(deckBlendTelemetry = DeckBlendTelemetry.IDLE, positionMs = 0L) }.distinctUntilChanged()
    }
    val state by stableState.collectAsStateWithLifecycle(initialValue = viewModel.fullPlayerState.value)
    val extras: TvPlayerViewModel = hiltViewModel()
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val lyricsUi = rememberTvLyricsState(viewModel, lyrics)
    val message by extras.message.collectAsStateWithLifecycle()
    var showLyrics by rememberSaveable { mutableStateOf(true) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<TvPlayerPanelDialog?>(null) }
    val track = state.current
    val hasLyrics = (lyrics as? LyricsUiState.Success)?.isInstrumental == false
    val panel = when {
        showQueue -> TvPanel.QUEUE
        showLyrics && hasLyrics -> TvPanel.LYRICS
        else -> null
    }
    BackHandler(showQueue) { showQueue = false }
    TvPlayerLayout(
        state = state,
        progress = viewModel.progressState,
        liked = track != null && extras.isLiked(track, keys),
        panel = panel,
        notice = message,
        onSeek = player::seekTo,
        onControl = { control ->
            when (control) {
                TvControl.LIKE -> track?.let(viewModel::toggleLiked)
                TvControl.SHUFFLE -> player.toggleShuffle()
                TvControl.PREVIOUS -> player.previous()
                TvControl.PLAY -> player.togglePlayPause()
                TvControl.NEXT -> player.next()
                TvControl.REPEAT -> player.cycleRepeatMode()
                TvControl.LYRICS -> if (hasLyrics) { showLyrics = showQueue || !showLyrics; showQueue = false } else dialog = TvPlayerPanelDialog.LYRICS
                TvControl.QUEUE -> showQueue = !showQueue
                TvControl.MORE -> dialog = TvPlayerPanelDialog.MORE
                TvControl.RETRY -> player.resume()
            }
        },
    ) { shown ->
        if (shown == TvPanel.QUEUE) TvPlayerQueue(state, player) else TvPlayerLyrics(viewModel, lyricsUi)
    }
    if (track == null) return
    val close = { dialog = null }
    when (dialog) {
        TvPlayerPanelDialog.MORE -> TvPlayerMore(viewModel, onNavigate, { dialog = it }, close)
        TvPlayerPanelDialog.SONG -> TvTrackActions(track, close, viewModel)
        TvPlayerPanelDialog.PLAYLIST -> TvAddToPlaylistDialog(track, close, viewModel)
        TvPlayerPanelDialog.LYRICS -> TvLyricsOptions(viewModel, lyricsUi, close)
        TvPlayerPanelDialog.CAST -> TvPlayerCastDialog(player, close)
        TvPlayerPanelDialog.VIDEO -> TvPlayerVideoDialog(track, player, close)
        null -> Unit
    }
}

/** Everything the player can do that does not need a button on screen. */
@Composable
private fun TvPlayerMore(
    viewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    open: (TvPlayerPanelDialog) -> Unit,
    onDismiss: () -> Unit,
) {
    val player = viewModel.player
    val stable = remember(viewModel) {
        viewModel.fullPlayerState.map { it.copy(deckBlendTelemetry = DeckBlendTelemetry.IDLE, positionMs = 0L) }.distinctUntilChanged()
    }
    val state by stable.collectAsStateWithLifecycle(initialValue = viewModel.fullPlayerState.value)
    val preferences by viewModel.settings.collectAsStateWithLifecycle()
    val wide = Modifier.fillMaxWidth()
    var pick by remember { mutableStateOf<Pair<String, List<TvOption>>?>(null) }
    pick?.let { (title, options) ->
        TvOptionsDialog(title, options) { pick = null }
        return
    }
    TvPlayerDialog("Player options", onDismiss) {
        item { TvButton("Song options", { open(TvPlayerPanelDialog.SONG) }, wide, Icons.Rounded.MoreHoriz) }
        item { TvButton("Add to playlist", { open(TvPlayerPanelDialog.PLAYLIST) }, wide, Icons.AutoMirrored.Rounded.PlaylistAdd) }
        item { TvButton("Lyrics options", { open(TvPlayerPanelDialog.LYRICS) }, wide, Icons.Rounded.Lyrics) }
        if (preferences.musicVideoEnabled) item { TvButton("Music video", { open(TvPlayerPanelDialog.VIDEO) }, wide, Icons.Rounded.MusicVideo) }
        item { TvButton("Cast", { open(TvPlayerPanelDialog.CAST) }, wide, Icons.Rounded.Cast) }
        item { TvButton("Automix", { onDismiss(); onNavigate("tv_automix") }, wide, Icons.Rounded.GraphicEq) }
        item { TvButton("Audio settings", { onDismiss(); onNavigate("tv_audio_settings") }, wide, Icons.Rounded.Tune) }
        item { TvButton(state.sleepTimerRemainingMs?.let { "Sleep in ${tvTime(it)}" } ?: "Sleep timer: Off", {
            pick = "Sleep timer" to listOf(0, 15, 30, 45, 60, 90).map { minutes ->
                TvOption(if (minutes == 0) "Off" else "$minutes minutes", minutes == 0 && state.sleepTimerRemainingMs == null) { player.setSleepTimerMinutes(minutes) }
            }
        }, wide, Icons.Rounded.Bedtime) }
        item { TvButton("Volume up · ${(state.appVolume * 100).toInt()}%", { player.setAppVolume(state.appVolume + 0.1f) }, wide, Icons.AutoMirrored.Rounded.VolumeUp) }
        item { TvButton("Volume down", { player.setAppVolume(state.appVolume - 0.1f) }, wide, Icons.AutoMirrored.Rounded.VolumeDown) }
        item { TvButton("Speed: ${state.speed}×", {
            pick = "Speed" to listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map { TvOption("$it×", it == state.speed) { player.setSpeed(it) } }
        }, wide, Icons.Rounded.Speed) }
        item { TvButton("Pitch: ${"%.1f".format(state.pitch)}×", {
            pick = "Pitch" to (5..15).map { it / 10f }.map { TvOption("$it×", kotlin.math.abs(it - state.pitch) < 0.05f) { player.setPitch(it) } }
        }, wide, Icons.Rounded.Tune) }
        item { TvButton("Reset speed and pitch", player::resetPlaybackParameters, wide, Icons.Rounded.RestartAlt) }
    }
}

internal fun tvTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1_000L
    return if (seconds >= 3_600L) "%d:%02d:%02d".format(seconds / 3_600L, seconds / 60L % 60L, seconds % 60L)
    else "%d:%02d".format(seconds / 60L, seconds % 60L)
}

internal fun seekRelative(player: MusicPlayer, offsetMs: Long) {
    val now = player.progressState.value
    player.seekTo(if (now.durationMs > 0L) tvSeekTarget(now.positionMs, offsetMs, now.durationMs) else (now.positionMs + offsetMs).coerceAtLeast(0L))
}
