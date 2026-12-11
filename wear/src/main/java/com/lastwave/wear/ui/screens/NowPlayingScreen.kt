package com.lastwave.wear.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    state: WearPlaybackState,
    connected: Boolean,
    outputOnWatch: Boolean,
    onToggleOutput: () -> Unit,
    onRetry: () -> Unit,
    onAction: (PlaybackCommand.Action) -> Unit,
    onSeekTo: (Long) -> Unit,
    onAdjustVolume: (Float) -> Unit,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    playbackError: String? = null,
) {
    val list = rememberTransformingLazyColumnState()
    val haptic = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    var rotary by remember { mutableFloatStateOf(0f) }
    var volume by remember(state.volumeFraction) { mutableFloatStateOf(state.volumeFraction) }
    var showVolume by remember { mutableStateOf(false) }
    LaunchedEffect(showVolume, volume) { if (showVolume) { delay(1500); showVolume = false } }
    val position = playbackPosition(state, connected || outputOnWatch)
    val progress = if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val accent = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val background = MaterialTheme.colorScheme.background

    Box(Modifier.fillMaxSize().background(background)) {
        if (!state.artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(state.artworkUrl).size(320).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.48f),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(background.copy(alpha = 0.36f), background.copy(alpha = 0.82f), background)),
                ),
            )
        }
        ScreenScaffold(scrollState = list) { padding ->
            TransformingLazyColumn(
                state = list,
                contentPadding = padding,
                rotaryScrollableBehavior = null,
                modifier = Modifier.fillMaxSize().testTag("now-playing-list")
                    .requestFocusOnHierarchyActive().focusRequester(focus)
                    .onPreRotaryScrollEvent { event ->
                        if (!connected && !outputOnWatch) return@onPreRotaryScrollEvent false
                        rotary += event.verticalScrollPixels
                        if (abs(rotary) >= threshold) {
                            val delta = if (rotary > 0) 0.05f else -0.05f
                            volume = (volume + delta).coerceIn(0f, 1f)
                            showVolume = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAdjustVolume(delta)
                            rotary = 0f
                        }
                        true
                    }.focusable(),
            ) {
                if (!connected && !outputOnWatch) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
                if (outputOnWatch && !playbackError.isNullOrBlank()) {
                    item { WatchAction("Playback error", playbackError) { onAction(PlaybackCommand.Action.PLAY) } }
                }
                item {
                    WatchAction(
                        if (outputOnWatch) "Playing on this watch" else "Playing on your phone",
                        if (outputOnWatch) "Tap to switch to phone" else "Tap to play independently",
                        onToggleOutput,
                    )
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!state.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(state.artworkUrl).size(256).crossfade(true).build(),
                                contentDescription = "${state.title} album cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(100.dp).clip(RoundedCornerShape(20.dp)),
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        Text(state.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.titleSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Text(state.artist, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Canvas(
                            Modifier.fillMaxWidth().height(48.dp).pointerInput(state.durationMs) {
                                detectTapGestures { tap ->
                                    if (state.durationMs > 0L && size.width > 0) {
                                        onSeekTo((tap.x / size.width * state.durationMs).toLong().coerceIn(0L, state.durationMs))
                                    }
                                }
                            },
                        ) {
                            val centerY = size.height / 2
                            val bar = 4.dp.toPx()
                            drawLine(trackColor, Offset(0f, centerY), Offset(size.width, centerY), bar)
                            drawLine(accent, Offset(0f, centerY), Offset(size.width * progress, centerY), bar)
                        }
                        Text(
                            if (showVolume) "${if (outputOnWatch) "Watch" else "Phone"} volume ${(volume * 100).toInt()}%"
                            else "${formatTime(position)} / ${formatTime(state.durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                if ((connected || outputOnWatch) && state.songId != null) {
                    item {
                        ControlRow {
                            TransportButton(Icons.Rounded.SkipPrevious, "Previous") { onAction(PlaybackCommand.Action.SKIP_PREVIOUS) }
                            TransportButton(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (state.isPlaying) "Pause" else "Play") { onAction(PlaybackCommand.Action.TOGGLE_PLAY_PAUSE) }
                            TransportButton(Icons.Rounded.SkipNext, "Next") { onAction(PlaybackCommand.Action.SKIP_NEXT) }
                        }
                    }
                    item {
                        ControlRow {
                            TransportButton(if (state.isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                if (state.isLiked) "Unlike" else "Like", state.isLiked) { onAction(PlaybackCommand.Action.TOGGLE_LIKE) }
                            TransportButton(Icons.Rounded.Lyrics, "Lyrics", onClick = onLyrics)
                            TransportButton(Icons.Rounded.Shuffle, if (state.shuffleEnabled) "Shuffle on" else "Shuffle off", state.shuffleEnabled) {
                                onAction(PlaybackCommand.Action.TOGGLE_SHUFFLE)
                            }
                        }
                    }
                    item {
                        ControlRow {
                            TransportButton(if (state.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                when (state.repeatMode) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" }, state.repeatMode != 0) {
                                onAction(PlaybackCommand.Action.CYCLE_REPEAT)
                            }
                            TransportButton(Icons.Rounded.VolumeDown, "Volume down") { onAdjustVolume(-0.05f) }
                            TransportButton(Icons.Rounded.VolumeUp, "Volume up") { onAdjustVolume(0.05f) }
                        }
                    }
                }
                item { WatchAction("Queue", onClick = onQueue) }
            }
        }
    }
}

@Composable
private fun ControlRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun TransportButton(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
    }
}

@Composable
internal fun playbackPosition(state: WearPlaybackState, isActiveOutput: Boolean): Long {
    val owner = LocalLifecycleOwner.current
    var position by remember(state) { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(owner, state, isActiveOutput) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            position = state.extrapolatedPositionMs()
            if (isActiveOutput && state.isPlaying && !state.isBuffering) {
                while (isActive) { delay(250); position = state.extrapolatedPositionMs() }
            }
        }
    }
    return position
}

private fun formatTime(ms: Long): String = "${ms.coerceAtLeast(0) / 60000}:${((ms.coerceAtLeast(0) / 1000) % 60).toString().padStart(2, '0')}"