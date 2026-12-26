package com.lastwave.app.tv

import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.common.ExplicitTitle
import android.text.format.DateFormat
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal enum class TvPanel { LYRICS, QUEUE, LYRICS_FULL }
internal enum class TvControl { LIKE, SHUFFLE, PREVIOUS, PLAY, NEXT, REPEAT, LYRICS, QUEUE, MORE, RETRY }

private const val CONTROLS_HIDE_MS = 7_000L
private const val LYRICS_HIDE_MS = 4_000L
private const val PAUSED_HIDE_MS = 120_000L
private const val BUFFERING_SHOW_MS = 600L
private const val SHIFT_EVERY_MS = 60_000L
private const val SEEK_REPEAT_MS = 200L
private const val SEEK_PAUSE_MS = 350L

/** The seek bar and the buttons, with the space around them. */
private val CONTROLS_HEIGHT = 170.dp

/** What the next press of the Lyrics button shows: beside the cover, then the whole screen, then nothing. */
internal fun tvNextLyrics(shown: TvPanel?): TvPanel? = when (shown) {
    TvPanel.LYRICS -> TvPanel.LYRICS_FULL
    TvPanel.LYRICS_FULL -> null
    else -> TvPanel.LYRICS
}

/** How far the part of an animation between [from] and [to] has come, so one thing can end before the next begins. */
internal fun tvPhase(progress: Float, from: Float, to: Float): Float = ((progress - from) / (to - from)).coerceIn(0f, 1f)

/** Where the ambient picture rests during its [step]th minute, so no bright edge burns into the screen. */
internal fun tvBurnInShift(step: Int): Offset = (step % 8 * PI / 4).let { Offset(cos(it).toFloat(), sin(it).toFloat()) }

/** Fades controls out after a while without a key press or a touch. */
internal class TvAutoHide {
    var visible by mutableStateOf(true)
    var keyPresses by mutableIntStateOf(0)
        private set
    private var waking = false

    fun onKey(event: KeyEvent): Boolean {
        val navigation = event.key in listOf(
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter,
        )
        return when {
            !navigation -> false
            // The press that brings the controls back must not also press one of them.
            event.type == KeyEventType.KeyDown && (!visible || waking) -> { waking = true; visible = true; keyPresses++; true }
            event.type == KeyEventType.KeyUp && waking -> { waking = false; true }
            else -> { keyPresses++; false }
        }
    }

    fun onTouch() {
        visible = true
        keyPresses++
    }
}

/** A finger keeps the controls up. The touch that brings [hidden] ones back must not also press one of them. */
@Composable
internal fun Modifier.tvTouchWakes(autoHide: TvAutoHide, hidden: Boolean): Modifier {
    val nowHidden by rememberUpdatedState(hidden)
    return pointerInput(autoHide) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val waking = nowHidden
            if (waking) down.consume()
            autoHide.onTouch()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (waking) event.changes.forEach { it.consume() }
                autoHide.onTouch()
            } while (event.changes.any { it.pressed })
        }
    }
}

/** While [active] the controls hide after [hideMs]. Otherwise they come back, and stay unless [restMs] is set. */
@Composable
internal fun rememberTvAutoHide(active: Boolean, hideMs: Long = CONTROLS_HIDE_MS, restMs: Long? = null): TvAutoHide {
    val state = remember { TvAutoHide() }
    LaunchedEffect(active, hideMs, restMs) {
        if (!active) state.visible = true
        snapshotFlow { state.keyPresses }.collectLatest {
            delay(if (active) hideMs else restMs ?: return@collectLatest)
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
    val lyricsButton = remember { FocusRequester() }
    val queueButton = remember { FocusRequester() }
    var controlsFocused by remember { mutableStateOf(false) }
    var lyricsFocused by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf(panel) }
    val full = panel == TvPanel.LYRICS_FULL
    // A song that is still loading counts as playing, so skipping does not disturb the picture.
    val playing = state.isPlaying || state.isBuffering
    val touch = LocalTvTouch.current
    val mayHide = track != null && state.error == null && (controlsFocused || touch)
    val autoHide = rememberTvAutoHide(playing && mayHide, if (full) LYRICS_HIDE_MS else CONTROLS_HIDE_MS, PAUSED_HIDE_MS.takeIf { mayHide })
    val hidden = track != null && (!autoHide.visible || (full && lyricsFocused && !touch))
    // Quick skips and short stalls are not worth a word.
    var buffering by remember { mutableStateOf(false) }
    LaunchedEffect(state.isBuffering, track?.title) {
        buffering = false
        if (state.isBuffering) { delay(BUFFERING_SHOW_MS); buffering = true }
    }
    LaunchedEffect(track == null, panel) {
        val left = before
        before = panel
        when {
            track == null -> play.requestFocus()
            // The queue takes the focus to the song that plays.
            panel == TvPanel.QUEUE -> Unit
            left == panel -> play.requestFocus()
            controlsFocused -> Unit
            left == TvPanel.QUEUE -> queueButton.requestFocus()
            else -> lyricsButton.requestFocus()
        }
    }
    val fade = tween<Float>(if (hidden) 900 else 180, easing = LinearEasing)
    val ambient = animateFloatAsState(if (hidden) 1f else 0f, fade, label = "tvAmbient")
    // Paused for long: the picture stays, but dimmer.
    val calm = animateFloatAsState(if (!autoHide.visible && !playing) 0.5f else 0f, fade, label = "tvCalm")
    val inAmbient by remember { derivedStateOf { ambient.value > 0f } }
    var minutes by remember { mutableIntStateOf(0) }
    LaunchedEffect(hidden) { while (hidden) { delay(SHIFT_EVERY_MS); withFrameNanos { }; minutes++ } }
    val shift = animateOffsetAsState(tvBurnInShift(minutes), tween(4_000), label = "tvShift")
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent(autoHide::onKey).tvTouchWakes(autoHide, hidden),
    ) {
        TvBackdrop(cover, strength = 0.75f, drift = playing, ambient = true)
        if (track == null) {
            val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Nothing is playing. Choose music from Home, Library or Search.", Modifier.padding(24.dp),
                    style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant,
                )
                TvButton("Go back", { back?.onBackPressed() }, Modifier.focusRequester(play))
            }
            return@Box
        }
        // With the controls gone the music takes the whole screen. It moves only once they have faded.
        Crossfade(panel, Modifier.fillMaxSize().graphicsLayer {
            val settled = FastOutSlowInEasing.transform(tvPhase(ambient.value, 0.4f, 1f))
            if (panel == null) {
                val grown = 1f + 0.08f * settled
                scaleX = grown
                scaleY = grown
                // Grows from where the cover's left edge is, so it stays inside the TV's edges.
                transformOrigin = TransformOrigin(56f / 960f, 0.37f)
            }
            val down = when (panel) { null -> 48.dp; TvPanel.LYRICS_FULL -> 0.dp; else -> 36.dp }
            translationX = settled * shift.value.x * 8.dp.toPx()
            translationY = settled * (down.toPx() + shift.value.y * 8.dp.toPx())
        }, tween(220), label = "tvPanel") { shown ->
            if (shown == TvPanel.LYRICS_FULL) Column(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 28.dp)) {
                Row(Modifier.padding(end = 180.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvPlayerCover(cover, Modifier.size(60.dp), RoundedCornerShape(10.dp), sizePx = 160)
                    TvPlayerTitles(state, notice, buffering, large = false, Modifier.weight(1f), alwaysStatus = false)
                }
                TvPlayerLyricsSide(play, { lyricsFocused = it }, Modifier.fillMaxSize().padding(top = 8.dp)) { panelContent(shown) }
            } else Row(
                Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 32.dp, bottom = CONTROLS_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (shown == null) {
                    TvPlayerCover(cover, Modifier.size(300.dp), RoundedCornerShape(20.dp), sizePx = 800)
                    TvPlayerTitles(state, notice, buffering, large = true, Modifier.weight(1f).padding(end = 72.dp))
                } else {
                    Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        TvPlayerCover(cover, Modifier.size(220.dp), RoundedCornerShape(16.dp), sizePx = 800)
                        TvPlayerTitles(state, notice, buffering, large = false, Modifier.fillMaxWidth())
                    }
                    if (shown == TvPanel.LYRICS) TvPlayerLyricsSide(play, {}, Modifier.weight(1f).fillMaxHeight()) { panelContent(shown) }
                    else Box(Modifier.weight(1f).fillMaxHeight()) { panelContent(shown) }
                }
            }
        }
        if (inAmbient) TvAmbientInfo(state, full, Modifier.align(if (full) Alignment.TopCenter else Alignment.BottomCenter).graphicsLayer {
            alpha = tvPhase(ambient.value, 0.6f, 1f)
            translationX = shift.value.x * 8.dp.toPx()
            translationY = shift.value.y * 8.dp.toPx()
        })
        val controlsAlpha = Modifier.graphicsLayer { alpha = 1f - tvPhase(ambient.value, 0f, 0.4f) }
        // Full-screen lyrics run on under the controls, but no words may show between the buttons.
        if (full) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(CONTROLS_HEIGHT + 70.dp).then(controlsAlpha)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to colors.background)),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 56.dp, end = 56.dp, bottom = 24.dp).then(controlsAlpha)
                // A group, so the remote moves from button to button and not to the full-screen lyrics behind them.
                .onFocusChanged { controlsFocused = it.hasFocus }.focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TvSeekBar(progress, "${state.currentIndex}|${track.title}|${track.artist}", onSeek)
            TvPlayerControls(state, liked, panel, buffering, play, lyricsButton, queueButton, onControl)
        }
        if (touch) TvBackButton(48.dp, Modifier.padding(start = 4.dp, top = 28.dp).then(controlsAlpha))
        Box(Modifier.fillMaxSize().drawBehind { if (calm.value > 0f) drawRect(Color.Black, alpha = calm.value) })
    }
}

/** Left and right do nothing in the lyrics, so they lead back to the controls. */
@Composable
private fun TvPlayerLyricsSide(play: FocusRequester, onFocus: (Boolean) -> Unit, modifier: Modifier, content: @Composable () -> Unit) = Box(
    modifier.onFocusChanged { onFocus(it.hasFocus) }.onKeyEvent {
        (it.key == Key.DirectionLeft || it.key == Key.DirectionRight) && it.type == KeyEventType.KeyDown && play.requestFocus()
    },
) { content() }

@Composable
private fun TvPlayerCover(cover: String?, modifier: Modifier, shape: RoundedCornerShape, sizePx: Int) =
    Crossfade(cover, animationSpec = tween(400), label = "tvCover") { TvArtwork(it, modifier, shape, sizePx) }

/** What is worth reading from across the room: the time and the next song. Over full-screen lyrics, only the time. */
@Composable
private fun TvAmbientInfo(state: MusicPlayerState, full: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clock by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    // Shuffle and repeat-one pick the next song elsewhere, so it is only named when the queue decides.
    val next = if (full || state.shuffleEnabled || state.repeatMode == Player.REPEAT_MODE_ONE) null else state.queue.getOrNull(state.currentIndex + 1)
    Row(modifier.fillMaxWidth().padding(horizontal = 56.dp, vertical = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (next == null) "" else "Next: ${next.title} · ${next.artist}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(clock, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
    }
}

/** [alwaysStatus] off keeps the line below the names for errors and waiting. */
@Composable
private fun TvPlayerTitles(
    state: MusicPlayerState, notice: String?, buffering: Boolean, large: Boolean, modifier: Modifier, alwaysStatus: Boolean = true,
) {
    val track = state.current ?: return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val format = listOfNotNull(
        state.audioCodec, state.bitrateKbps?.let { "$it kbps" },
        state.samplingRateKHz?.let { "${if (it % 1.0 == 0.0) it.toInt() else it} kHz" },
    ).joinToString(" · ")
    val status = state.error ?: notice ?: when {
        buffering -> "Buffering…"
        !alwaysStatus -> null
        format.isNotEmpty() -> format
        else -> state.sourceLabel
    }
    Crossfade(Triple(track.title to track.isExplicit, track.artist, track.album), modifier, tween(300), label = "tvTitles") { (name, artist, album) ->
        val (title, isExplicit) = name
        Column(verticalArrangement = Arrangement.spacedBy(if (large) 8.dp else 2.dp)) {
            ExplicitTitle(isExplicit, tagSize = if (large) 16.sp else TvTagSize) {
                Text(
                    title, style = if (large) type.displaySmall else type.titleLarge, fontWeight = FontWeight.Bold,
                    maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis, color = colors.onSurface,
                )
            }
            Text(artist, style = if (large) type.titleLarge else type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (large && !album.isNullOrBlank()) Text(album, style = type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (status != null) Text(
                status, style = type.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (state.error != null) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp).border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun TvPlayerControls(
    state: MusicPlayerState,
    liked: Boolean,
    panel: TvPanel?,
    buffering: Boolean,
    play: FocusRequester,
    lyrics: FocusRequester,
    queue: FocusRequester,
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
        TvControl.LYRICS to when (panel) {
            TvPanel.LYRICS -> "Full-screen lyrics"
            TvPanel.LYRICS_FULL -> "Hide lyrics"
            else -> "Lyrics"
        },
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
    Box(Modifier.fillMaxWidth().focusProperties { down = FocusRequester.Cancel }) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            control(TvControl.LIKE, if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, liked)
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            control(TvControl.SHUFFLE, Icons.Rounded.Shuffle, state.shuffleEnabled)
            control(TvControl.PREVIOUS, Icons.Rounded.SkipPrevious)
            Box(contentAlignment = Alignment.Center) {
                val failed = state.error != null
                val icon = if (failed) Icons.Rounded.Refresh else if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                control(if (failed) TvControl.RETRY else TvControl.PLAY, icon, modifier = Modifier.focusRequester(play), main = true)
                if (buffering) CircularProgressIndicator(Modifier.size(76.dp), strokeWidth = 3.dp)
            }
            control(TvControl.NEXT, Icons.Rounded.SkipNext)
            control(TvControl.REPEAT, if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, state.repeatMode != Player.REPEAT_MODE_OFF)
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            control(TvControl.LYRICS, Icons.Rounded.Lyrics, panel == TvPanel.LYRICS || panel == TvPanel.LYRICS_FULL, Modifier.focusRequester(lyrics))
            control(TvControl.QUEUE, Icons.AutoMirrored.Rounded.QueueMusic, panel == TvPanel.QUEUE, Modifier.focusRequester(queue))
            control(TvControl.MORE, Icons.Rounded.MoreHoriz)
        }
    }
    Text(hint?.let(labels::getValue).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** One song's seeking. A new song gets a new one, so a place chosen in the last song never reaches it. */
private class TvSeek(private val scope: CoroutineScope) {
    var target by mutableStateOf<Long?>(null)
        private set
    private var sending: Job? = null
    private var pressed = false
    private var held = false
    private var steppedAt = 0L

    fun onKey(event: KeyEvent, now: PlaybackProgressState, onSeek: (Long) -> Unit): Boolean {
        val direction = when (event.key) {
            Key.DirectionLeft -> -1
            Key.DirectionRight -> 1
            else -> return false
        }
        val press = event.nativeKeyEvent
        if (event.type == KeyEventType.KeyUp) {
            release(onSeek)
            return true
        }
        if (press.repeatCount == 0) {
            pressed = true
            held = false
        } else {
            // A key held since the last song does nothing here.
            if (!pressed || press.eventTime - steppedAt < SEEK_REPEAT_MS) return true
            held = true
        }
        if (now.durationMs <= 0L) return true
        sending?.cancel()
        steppedAt = press.eventTime
        target = tvSeekTarget(target ?: now.positionMs, direction * tvSeekStep(press.eventTime - press.downTime), now.durationMs)
        return true
    }

    /** A finger [at] this part of the bar. Its lifting is a [release]. */
    fun onTouch(at: Float, durationMs: Long) {
        if (durationMs <= 0L) return
        sending?.cancel()
        pressed = true
        held = true
        target = (durationMs * at).toLong()
    }

    /** After holding, the song jumps at once. After a tap it waits a moment, as more taps may follow. */
    fun release(onSeek: (Long) -> Unit) {
        if (!pressed) return
        pressed = false
        if (target == null) return
        sending?.cancel()
        sending = scope.launch {
            if (!held) delay(SEEK_PAUSE_MS)
            target?.let(onSeek)
            // The bar keeps the new place until the player has reached it.
            delay(500)
            target = null
        }
    }

    fun cancel() { sending?.cancel() }
}

/** Left and right move ten seconds, and further the longer the key is held. A finger taps or drags to a place. */
@Composable
private fun TvSeekBar(progress: StateFlow<PlaybackProgressState>, song: String, onSeek: (Long) -> Unit) {
    val current = progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val seek = remember(song) { TvSeek(scope) }
    DisposableEffect(seek) { onDispose { seek.cancel() } }
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // The position moves many times a second: the bar reads it while drawing, the numbers once per second.
    val duration by remember { derivedStateOf { current.value.durationMs } }
    val seconds by remember(seek) { derivedStateOf { (seek.target ?: current.value.positionMs) / 1_000L * 1_000L } }
    val length = if (duration > 0L) tvTime(duration) else "-:--"
    fun played() = if (duration > 0L) ((seek.target ?: current.value.positionMs).toFloat() / duration).coerceIn(0f, 1f) else 0f
    Row(
        Modifier.fillMaxWidth().height(36.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) seek.release(onSeek)
            }
            .onKeyEvent { seek.onKey(it, progress.value, onSeek) }
            .focusable()
            .semantics { contentDescription = "Seek, ${tvTime(seconds)} of $length" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(tvTime(seconds), style = type.labelSmall, color = if (focused) colors.onSurface else colors.onSurfaceVariant)
        Box(
            Modifier.weight(1f).fillMaxHeight().tvTouchSlide({ seek.release(onSeek) }) { seek.onTouch(it, duration) },
            contentAlignment = Alignment.Center,
        ) {
            val active = focused || seek.target != null
            Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                val bar = (if (active) 8.dp else 4.dp).toPx()
                val top = (size.height - bar) / 2
                val end = size.width * played()
                drawRoundRect(colors.onSurface.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
                drawRoundRect(colors.primary, Offset(0f, top), Size(end, bar), CornerRadius(bar / 2))
                if (active) drawCircle(colors.onSurface, 9.dp.toPx(), Offset(end, size.height / 2))
            }
            if (seek.target != null) Text(
                tvTime(seconds),
                Modifier.layout { measurable, constraints ->
                    val bubble = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val x = (constraints.maxWidth * played() - bubble.width / 2f).roundToInt()
                        bubble.place(x.coerceIn(0, (constraints.maxWidth - bubble.width).coerceAtLeast(0)), -bubble.height)
                    }
                }.background(colors.inverseSurface, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 4.dp),
                style = type.titleMedium, fontWeight = FontWeight.Bold, color = colors.inverseOnSurface, maxLines = 1,
            )
        }
        Text(length, style = type.labelSmall, color = colors.onSurfaceVariant)
    }
}

internal fun tvSeekTarget(fromMs: Long, stepMs: Long, durationMs: Long): Long = (fromMs + stepMs).coerceIn(0L, durationMs)

/** One step of the seek bar after the key was held for [heldMs]. */
internal fun tvSeekStep(heldMs: Long): Long = when {
    heldMs < 1_500L -> 10_000L
    heldMs < 3_000L -> 20_000L
    heldMs < 5_000L -> 30_000L
    else -> 60_000L
}
