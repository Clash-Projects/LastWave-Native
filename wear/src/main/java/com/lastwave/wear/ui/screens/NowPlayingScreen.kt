package com.lastwave.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** How far the crown turns for one step of volume. */
private const val VOLUME_STEP_PX = 48f

/** Everything on one page. The crown changes the volume, what is used less is behind More. */
@Composable
fun NowPlayingScreen(
    state: WearPlaybackState,
    connected: Boolean,
    outputOnWatch: Boolean,
    onToggleOutput: () -> Unit,
    onRetry: () -> Unit,
    onAction: (PlaybackCommand.Action) -> Unit,
    onAdjustVolume: (Float) -> Unit,
    onLyrics: () -> Unit,
    onMore: () -> Unit,
    playbackError: String? = null,
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag("now-playing")) {
        if (!connected && !outputOnWatch) {
            WatchList("Phone not connected") { spec ->
                item { WatchAction("Retry connection", transformationSpec = spec, onClick = onRetry) }
                item { WatchAction("Play on this watch", "Without your phone", spec, onToggleOutput) }
            }
        } else {
            Player(state, outputOnWatch, onAction, onAdjustVolume, onLyrics, onMore, connected, playbackError)
        }
    }
}

@Composable
private fun Player(
    state: WearPlaybackState,
    outputOnWatch: Boolean,
    onAction: (PlaybackCommand.Action) -> Unit,
    onAdjustVolume: (Float) -> Unit,
    onLyrics: () -> Unit,
    onMore: () -> Unit,
    connected: Boolean,
    playbackError: String?,
) {
    val position = playbackPosition(state, isActiveOutput = true, stepMs = 1_000)
    val focus = remember { FocusRequester() }
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    var turned by remember { mutableFloatStateOf(0f) }
    var volumeSteps by remember { mutableIntStateOf(0) }

    // Runs again after Lyrics or More was closed, so the crown works right away.
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            focus.requestFocus()
            awaitCancellation()
        }
    }
    LaunchedEffect(volumeSteps) {
        if (volumeSteps > 0) {
            delay(1_500)
            volumeSteps = 0
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                turned += event.verticalScrollPixels
                if (abs(turned) >= VOLUME_STEP_PX) {
                    onAdjustVolume(if (turned > 0) 0.05f else -0.05f)
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    turned = 0f
                    volumeSteps++
                }
                true
            }
            .focusRequester(focus)
            .focusable(),
    ) {
        Cover(state.artworkUrl)
        ScreenScaffold {
            // Small round screens and large text have room for one line only.
            val configuration = LocalConfiguration.current
            val titleLines = if (configuration.screenHeightDp < 210 || configuration.fontScale > 1.1f) 1 else 2
            Column(
                modifier = Modifier.fillMaxSize().padding(top = 24.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(0.76f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.title.ifBlank { "Nothing playing" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    val status = when {
                        volumeSteps > 0 -> "Volume ${(state.volumeFraction * 100).roundToInt()}%"
                        !playbackError.isNullOrBlank() -> playbackError
                        else -> state.artist
                    }
                    if (status.isNotBlank()) {
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (volumeSteps == 0 && !playbackError.isNullOrBlank()) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val playable = state.songId != null
                    PlayerButton(Icons.Rounded.SkipPrevious, "Previous", enabled = playable) { onAction(PlaybackCommand.Action.SKIP_PREVIOUS) }
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { if (state.durationMs > 0) (position.value.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 4.dp,
                        )
                        FilledTonalIconButton(
                            onClick = { onAction(PlaybackCommand.Action.TOGGLE_PLAY_PAUSE) },
                            enabled = playable,
                            modifier = Modifier.size(50.dp),
                        ) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    PlayerButton(Icons.Rounded.SkipNext, "Next", enabled = playable) { onAction(PlaybackCommand.Action.SKIP_NEXT) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    PlayerButton(
                        if (state.isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        if (state.isLiked) "Unlike" else "Like",
                        size = 42,
                        // Liked songs are kept on the phone.
                        enabled = state.songId != null && connected,
                        active = state.isLiked,
                    ) { onAction(PlaybackCommand.Action.TOGGLE_LIKE) }
                    PlayerButton(Icons.Rounded.Lyrics, "Lyrics", size = 42, enabled = state.songId != null, onClick = onLyrics)
                    PlayerButton(Icons.Rounded.MoreHoriz, if (outputOnWatch) "More, playing on this watch" else "More", size = 42, onClick = onMore)
                }
            }
        }
    }
}

@Composable
private fun Cover(artworkUrl: String?) {
    if (artworkUrl.isNullOrBlank()) return
    val background = MaterialTheme.colorScheme.background
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(artworkUrl).size(320).crossfade(true).build(),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize().alpha(0.55f),
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(background.copy(alpha = 0.5f), background.copy(alpha = 0.55f), background.copy(alpha = 0.9f))),
        ),
    )
}

@Composable
private fun PlayerButton(
    icon: ImageVector,
    label: String,
    size: Int = 48,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size.dp),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(if (size < 48) 22.dp else 28.dp))
    }
}

@Composable
fun MoreScreen(
    state: WearPlaybackState,
    connected: Boolean,
    outputOnWatch: Boolean,
    onToggleOutput: () -> Unit,
    onQueue: () -> Unit,
    onAction: (PlaybackCommand.Action) -> Unit,
    onSeekTo: (Long) -> Unit,
    onAdjustVolume: (Float) -> Unit,
) {
    fun jump(ms: Long) = onSeekTo((state.extrapolatedPositionMs() + ms).coerceIn(0L, state.durationMs.coerceAtLeast(0L)))
    WatchList("More") { spec ->
        item {
            WatchAction(
                if (outputOnWatch) "Playing on this watch" else "Playing on your phone",
                if (outputOnWatch) "Tap to play on your phone" else "Tap to play on this watch",
                spec,
                onToggleOutput,
            )
        }
        item { WatchAction("Queue", "Upcoming songs", spec, onQueue) }
        if (state.songId != null && (connected || outputOnWatch)) {
            item { WatchAction("Shuffle", if (state.shuffleEnabled) "On" else "Off", spec) { onAction(PlaybackCommand.Action.TOGGLE_SHUFFLE) } }
            item {
                WatchAction("Repeat", when (state.repeatMode) { 1 -> "This song"; 2 -> "All songs"; else -> "Off" }, spec) {
                    onAction(PlaybackCommand.Action.CYCLE_REPEAT)
                }
            }
            if (state.durationMs > 0) {
                item { WatchAction("Back 10 seconds", transformationSpec = spec) { jump(-10_000) } }
                item { WatchAction("Forward 30 seconds", transformationSpec = spec) { jump(30_000) } }
            }
            val volume = "Now ${(state.volumeFraction * 100).roundToInt()}%"
            item { WatchAction("Volume up", volume, spec) { onAdjustVolume(0.05f) } }
            item { WatchAction("Volume down", volume, spec) { onAdjustVolume(-0.05f) } }
        }
    }
}

/** Read it while drawing or in derived state, so a tick does not build the whole screen again. */
@Composable
internal fun playbackPosition(state: WearPlaybackState, isActiveOutput: Boolean, stepMs: Long): State<Long> {
    val owner = LocalLifecycleOwner.current
    val position = remember(state) { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(owner, state, isActiveOutput) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            position.longValue = state.extrapolatedPositionMs()
            if (isActiveOutput && state.isPlaying && !state.isBuffering) {
                while (isActive) {
                    delay(stepMs)
                    position.longValue = state.extrapolatedPositionMs()
                }
            }
        }
    }
    return position
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
internal fun NowPlayingScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            NowPlayingScreen(
                state = WearPlaybackState(
                    songId = "1",
                    title = "Midnight City",
                    artist = "M83",
                    isPlaying = true,
                    positionMs = 64_000L,
                    durationMs = 244_000L,
                ),
                connected = true,
                outputOnWatch = false,
                onToggleOutput = {},
                onRetry = {},
                onAction = {},
                onAdjustVolume = {},
                onLyrics = {},
                onMore = {},
            )
        }
    }
}
