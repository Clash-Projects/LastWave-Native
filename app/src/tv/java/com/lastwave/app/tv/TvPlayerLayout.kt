package com.lastwave.app.tv

import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import java.util.Date
import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

internal enum class TvPanel { LYRICS, QUEUE }
internal enum class TvControl { LIKE, SHUFFLE, PREVIOUS, PLAY, NEXT, REPEAT, LYRICS, QUEUE, MORE, RETRY }

private const val CONTROLS_HIDE_MS = 7_000L
private const val SEEK_STEP_MS = 10_000L

/** Fades controls out after a while without a key press. */
internal class TvAutoHide {
    var visible by mutableStateOf(true)
    var keyPresses by mutableIntStateOf(0)
        private set
    private var waking = false

    fun onKey(event: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val navigation = event.key in listOf(
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter,
        )
        return when {
            !navigation -> false
            // The press that brings the controls back must not also press one of them.
            event.type == KeyEventType.KeyDown && (!visible || waking) -> { waking = true; keyPresses++; true }
            event.type == KeyEventType.KeyUp && waking -> { waking = false; true }
            else -> { keyPresses++; false }
        }
    }
}

@Composable
internal fun rememberTvAutoHide(active: Boolean): TvAutoHide {
    val state = remember { TvAutoHide() }
    LaunchedEffect(state.keyPresses, active) {
        state.visible = true
        if (active) {
            delay(CONTROLS_HIDE_MS)
            state.visible = false
        }
    }
    return state
}

/** The full-screen player: cover and song on the left, lyrics or queue beside it, controls below. */
@Composable
internal fun TvPlayerLayout(
    state: MusicPlayerState,
    progress: StateFlow<PlaybackProgressState>,
    liked: Boolean,
    panel: TvPanel?,
    notice: String?,
    onSeek: (Long) -> Unit,
    onControl: (TvControl) -> Unit,
    panelContent: @Composable (TvPanel) -> Unit,
) {
    val track = state.current
    val colors = MaterialTheme.colorScheme
    val cover = rememberTvCover(track)
    val play = remember { FocusRequester() }
    var controlsFocused by remember { mutableStateOf(false) }
    val autoHide = rememberTvAutoHide(state.isPlaying && controlsFocused)
    LaunchedEffect(track != null, panel == TvPanel.QUEUE) {
        if (track != null && panel != TvPanel.QUEUE) play.requestFocus()
    }
    val ambient = animateFloatAsState(if (autoHide.visible) 0f else 1f, tween(if (autoHide.visible) 180 else 900), label = "tvAmbient")
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent(autoHide::onKey),
    ) {
        TvBackdrop(cover, strength = 0.75f, drift = state.isPlaying)
        if (track == null) {
            Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
                TvMessage("Nothing is playing. Choose music from Home, Library or Search.")
            }
            return@Box
        }
        Column(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 32.dp, bottom = 24.dp)) {
            // With the controls gone the music takes the whole screen: it grows and settles in the middle.
            Row(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                val grown = 1f + 0.1f * ambient.value
                scaleX = grown
                scaleY = grown
                translationY = ambient.value * 52.dp.toPx()
            }, horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (panel == null) {
                    Crossfade(cover, animationSpec = tween(400), label = "tvCover") { TvArtwork(it, Modifier.size(300.dp), RoundedCornerShape(20.dp), sizePx = 800) }
                    TvPlayerTitles(state, notice, large = true, Modifier.weight(1f))
                } else {
                    Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Crossfade(cover, animationSpec = tween(400), label = "tvCover") { TvArtwork(it, Modifier.size(220.dp), RoundedCornerShape(16.dp), sizePx = 800) }
                        TvPlayerTitles(state, notice, large = false, Modifier.fillMaxWidth())
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) { panelContent(panel) }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { alpha = 1f - ambient.value }
                    .onFocusChanged { controlsFocused = it.hasFocus },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TvSeekBar(progress, onSeek)
                TvPlayerControls(state, liked, panel, play, onControl)
            }
        }
        if (!autoHide.visible) TvAmbientFooter(state, Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = ambient.value })
    }
}

/** What is worth reading from across the room: the time and the next song. */
@Composable
private fun TvAmbientFooter(state: MusicPlayerState, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clock by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    // Shuffle and repeat-one pick the next song elsewhere, so it is only named when the queue decides.
    val next = if (state.shuffleEnabled || state.repeatMode == Player.REPEAT_MODE_ONE) null else state.queue.getOrNull(state.currentIndex + 1)
    Row(modifier.fillMaxWidth().padding(horizontal = 56.dp, vertical = 27.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (next == null) "" else "Next: ${next.title} · ${next.artist}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(clock, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
    }
}

@Composable
private fun TvPlayerTitles(state: MusicPlayerState, notice: String?, large: Boolean, modifier: Modifier) {
    val track = state.current ?: return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (large) 8.dp else 2.dp)) {
        Text(
            track.title, style = if (large) type.displaySmall else type.titleLarge, fontWeight = FontWeight.Bold,
            maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis, color = colors.onSurface,
        )
        Text(track.artist, style = if (large) type.titleLarge else type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (large) track.album?.takeIf(String::isNotBlank)?.let {
            Text(it, style = type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val format = listOfNotNull(
            state.audioCodec, state.bitrateKbps?.let { "$it kbps" },
            state.samplingRateKHz?.let { "${if (it % 1.0 == 0.0) it.toInt() else it} kHz" },
        ).joinToString(" · ")
        val status = state.error ?: notice ?: when {
            state.isBuffering -> "Buffering…"
            format.isNotEmpty() -> format
            else -> state.sourceLabel
        }
        Text(
            status, style = type.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (state.error != null) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp).border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun TvPlayerControls(
    state: MusicPlayerState,
    liked: Boolean,
    panel: TvPanel?,
    play: FocusRequester,
    onControl: (TvControl) -> Unit,
) {
    var hint by remember { mutableStateOf<TvControl?>(null) }
    val labels = mapOf(
        TvControl.LIKE to if (liked) "Unlike" else "Like",
        TvControl.SHUFFLE to "Shuffle: ${enabled(state.shuffleEnabled)}",
        TvControl.PREVIOUS to "Previous",
        TvControl.PLAY to if (state.isPlaying) "Pause" else "Play",
        TvControl.NEXT to "Next",
        TvControl.REPEAT to "Repeat: " + when (state.repeatMode) {
            Player.REPEAT_MODE_ONE -> "One"
            Player.REPEAT_MODE_ALL -> "All"
            else -> "Off"
        },
        TvControl.LYRICS to "Lyrics",
        TvControl.QUEUE to "Queue",
        TvControl.MORE to "More",
        TvControl.RETRY to "Try again",
    )
    @Composable
    fun control(id: TvControl, icon: ImageVector, on: Boolean = false, modifier: Modifier = Modifier, main: Boolean = false) = TvIconButton(
        icon, labels.getValue(id), { onControl(id) },
        modifier.onFocusChanged { if (it.isFocused) hint = id else if (hint == id) hint = null },
        size = if (main) 68.dp else 52.dp, selected = on, filled = main,
    )
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            control(TvControl.LIKE, if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, liked)
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            control(TvControl.SHUFFLE, Icons.Rounded.Shuffle, state.shuffleEnabled)
            control(TvControl.PREVIOUS, Icons.Rounded.SkipPrevious)
            Box(contentAlignment = Alignment.Center) {
                val playId = if (state.error != null) TvControl.RETRY else TvControl.PLAY
                control(playId, if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, modifier = Modifier.focusRequester(play), main = true)
                if (state.isBuffering) CircularProgressIndicator(Modifier.size(76.dp), strokeWidth = 3.dp)
            }
            control(TvControl.NEXT, Icons.Rounded.SkipNext)
            control(TvControl.REPEAT, if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, state.repeatMode != Player.REPEAT_MODE_OFF)
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            control(TvControl.LYRICS, Icons.Rounded.Lyrics, panel == TvPanel.LYRICS)
            control(TvControl.QUEUE, Icons.AutoMirrored.Rounded.QueueMusic, panel == TvPanel.QUEUE)
            control(TvControl.MORE, Icons.Rounded.MoreHoriz)
        }
    }
    Text(hint?.let(labels::getValue).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** Left and right move ten seconds. Holding the key keeps moving, and the song jumps once it is released. */
@Composable
private fun TvSeekBar(progress: StateFlow<PlaybackProgressState>, onSeek: (Long) -> Unit) {
    val current = progress.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf<Long?>(null) }
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // The position moves many times a second: the bar reads it while drawing, the numbers once per second.
    val duration by remember { derivedStateOf { current.value.durationMs } }
    val seconds by remember { derivedStateOf { (target ?: current.value.positionMs) / 1_000L * 1_000L } }
    LaunchedEffect(target) {
        target?.let {
            delay(350)
            onSeek(it)
            delay(500)
            target = null
        }
    }
    Row(
        Modifier.fillMaxWidth().height(36.dp)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -SEEK_STEP_MS
                    Key.DirectionRight -> SEEK_STEP_MS
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && duration > 0L) target = tvSeekTarget(target ?: progress.value.positionMs, step, duration)
                true
            }
            .focusable()
            .semantics { contentDescription = "Seek, ${tvTime(seconds)} of ${tvTime(duration)}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(tvTime(seconds), style = MaterialTheme.typography.labelSmall, color = if (focused) colors.onSurface else colors.onSurfaceVariant)
        Canvas(Modifier.weight(1f).height(18.dp)) {
            val position = target ?: current.value.positionMs
            val bar = (if (focused) 8.dp else 4.dp).toPx()
            val top = (size.height - bar) / 2
            val played = if (duration > 0L) size.width * (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            drawRoundRect(colors.onSurface.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
            drawRoundRect(colors.primary, Offset(0f, top), Size(played, bar), CornerRadius(bar / 2))
            if (focused) drawCircle(colors.onSurface, 9.dp.toPx(), Offset(played, size.height / 2))
        }
        Text(tvTime(duration), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

internal fun tvSeekTarget(fromMs: Long, stepMs: Long, durationMs: Long): Long = (fromMs + stepMs).coerceIn(0L, durationMs)
