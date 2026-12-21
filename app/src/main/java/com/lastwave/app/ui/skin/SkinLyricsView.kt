package com.lastwave.app.ui.skin

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.data.skin.SkinLineAlign
import com.lastwave.app.data.skin.SkinLyricsLook
import com.lastwave.app.data.skin.SkinSound
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsPlaybackClock
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.LyricsWordTiming
import com.lastwave.app.ui.player.StagedVocal
import com.lastwave.app.ui.player.lyricsFadingEdge
import com.lastwave.app.ui.player.rememberPlayerWindowActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI

/** The lyrics page of a skin that styles it itself. */
@Composable
internal fun SkinLyricsPage(
    skin: Skin,
    look: SkinLyricsLook,
    lyrics: SkinLyricsSource,
    progressState: StateFlow<PlaybackProgressState>,
    state: MusicPlayerState,
    player: MusicPlayer,
    isOpen: Boolean,
    onClose: () -> Unit,
) {
    BackHandler(enabled = isOpen, onBack = onClose)
    val track = state.current ?: return
    val colors = MaterialTheme.colorScheme
    val sub = rememberSkinSubLines(look.subLine, lyrics, track)
    val share = rememberLyricsShare(lyrics, track, progressState)
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SkinIconButton(skin, SkinIcon.COLLAPSE, Icons.Rounded.ExpandMore, stringResource(R.string.skin_cd_collapse), onClose)
                Spacer(Modifier.weight(1f))
                if (sub.lines != null) {
                    LyricsTool(Icons.Rounded.Translate, stringResource(R.string.ly_translate_cd), sub.displayMode == LyricsDisplayMode.Translated) {
                        sub.toggle(LyricsDisplayMode.Translated)
                    }
                    LyricsTool(Icons.Rounded.Language, stringResource(R.string.ly_romanize_cd), sub.displayMode == LyricsDisplayMode.Romanized) {
                        sub.toggle(LyricsDisplayMode.Romanized)
                    }
                }
                if (share != null) LyricsTool(Icons.Rounded.Share, stringResource(R.string.lyshare_title), null, share)
            }
            SkinLyricsView(
                skin, look, lyrics, sub.subLines, progressState, player, state.speed,
                active = state.isPlaying && !state.isBuffering && isOpen && rememberPlayerWindowActive(),
                ink = colors.onBackground,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun LyricsTool(icon: ImageVector, label: String, on: Boolean?, onClick: () -> Unit) {
    val sounds = LocalSkinSounds.current
    IconButton(
        onClick = { sounds?.play(SkinSound.TAP); onClick() },
        modifier = if (on != null) Modifier.semantics { selected = on } else Modifier,
    ) {
        Icon(icon, contentDescription = label, tint = if (on == true) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

/** Lyrics placed on a player page. */
@Composable
internal fun SkinLyricsElement(element: SkinElement, page: SkinPage) {
    val lyrics = page.lyrics ?: return
    val look = element.lyrics ?: page.skin.theme.lyricsLook ?: DefaultLook
    val subLines = if (look.subLine == SkinSubLine.NONE) null else rememberSkinSubLines(look.subLine, lyrics, page.track).subLines
    SkinLyricsView(
        page.skin, look, lyrics, subLines, page.progressState, page.player, page.state.speed,
        active = page.active && !page.state.isBuffering,
        ink = page.foreground,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(LIST_HEIGHT),
    )
}

private val DefaultLook = SkinLyricsLook()

/** Share of the page a lyrics or queue element takes when it gives no height. */
internal const val LIST_HEIGHT = 0.4f

@Composable
internal fun SkinLyricsView(
    skin: Skin,
    look: SkinLyricsLook,
    lyrics: SkinLyricsSource,
    subLines: List<String?>?,
    progressState: StateFlow<PlaybackProgressState>,
    player: MusicPlayer,
    speed: Float,
    /** Playing and on screen. */
    active: Boolean,
    ink: Color,
    modifier: Modifier,
) {
    val family = rememberSkinFont(skin, look.font) ?: MaterialTheme.typography.bodyLarge.fontFamily
    val style = remember(look, family) {
        TextStyle(
            fontSize = look.textSize.sp,
            lineHeight = (look.textSize * 1.25f).sp,
            fontWeight = FontWeight(look.weight),
            fontFamily = family,
            textAlign = when (look.align) {
                SkinLineAlign.START -> TextAlign.Start
                SkinLineAlign.CENTER -> TextAlign.Center
                SkinLineAlign.END -> TextAlign.End
            },
        )
    }
    val rows = remember(lyrics.state) { lyricRows(lyrics.state) }
    if (rows == null) {
        val note = when (val state = lyrics.state) {
            LyricsUiState.Loading, LyricsUiState.Idle -> R.string.skin_term_loading
            is LyricsUiState.Success -> if (state.isInstrumental) R.string.skin_term_instrumental else R.string.skin_term_none
            else -> R.string.skin_term_none
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(note), color = ink.copy(alpha = ink.alpha * 0.6f), fontFamily = family, textAlign = TextAlign.Center)
        }
        return
    }
    val offset by rememberUpdatedState(lyrics.offsetMs)
    val position = rememberLyricsPosition(progressState, everyFrame = active && look.words && rows.wordTimed, speed)
    val now: () -> Long = remember(position) { { position.longValue + offset } }
    // Only this reads the playhead, so a line recomposes when it starts or ends and never in between.
    val current = remember(rows, now) { derivedStateOf { rows.at(now()) } }
    val list = remember(rows) { LazyListState(current.value.coerceAtLeast(0), 0) }
    val browsing = remember(rows) { mutableStateOf(false) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(list, dragged) {
        if (dragged) {
            browsing.value = true
        } else {
            delay(BROWSE_MS)
            browsing.value = false
        }
    }
    LaunchedEffect(list, look) {
        snapshotFlow { current.value to browsing.value }.collectLatest { (line, browse) ->
            if (line >= 0 && !browse) list.centre(line, look.ease())
        }
    }
    val sounds = LocalSkinSounds.current
    val onSeek: ((Long) -> Unit)? = if (!rows.synced || !look.seek) null else {
        { timeMs ->
            sounds?.play(SkinSound.TAP)
            browsing.value = false
            // The inverse of the highlight's shift: the player wants audio time.
            player.seekTo((timeMs - offset).coerceAtLeast(0L))
        }
    }
    BoxWithConstraints(modifier) {
        val height = maxHeight
        val edge = height * look.fade
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().then(if (look.fade > 0f) Modifier.lyricsFadingEdge(edge, edge) else Modifier),
            // Starts the list at the anchor, so a line's offset in it is its distance from there.
            contentPadding = if (rows.synced) {
                PaddingValues(top = height * look.anchor, bottom = height * (1f - look.anchor))
            } else PaddingValues(vertical = edge),
        ) {
            itemsIndexed(rows.rows) { index, row ->
                LyricRow(row, index, rows.synced, look, style, ink, subLines?.getOrNull(row.subLineIndex), current, browsing, now, onSeek)
            }
        }
    }
}

@Composable
private fun LyricRow(
    row: LyricLineGroup,
    index: Int,
    synced: Boolean,
    look: SkinLyricsLook,
    style: TextStyle,
    ink: Color,
    subLine: String?,
    current: State<Int>,
    browsing: State<Boolean>,
    now: () -> Long,
    onSeek: ((Long) -> Unit)?,
) {
    // -1 sung, 0 being sung, 1 to come. Lyrics without times all count as being sung.
    val stage by remember(current, index, synced) { derivedStateOf { if (synced) index.compareTo(current.value) else 0 } }
    val hidden by remember(current, browsing, index, look) {
        derivedStateOf { synced && look.lines > 0 && !browsing.value && index !in lyricWindow(current.value, look.lines, look.anchor) }
    }
    val sharp by browsing
    val shown = if (stage < 0) look.past else if (stage > 0) look.next else look.current
    val scale = animateFloatAsState(shown.scale, look.ease(), label = "lyricScale")
    val alpha = animateFloatAsState(if (hidden) 0f else shown.opacity, look.ease(), label = "lyricAlpha")
    val blur = animateFloatAsState(if (sharp) 0f else shown.blur, look.ease(), label = "lyricBlur")
    val sung = look.current.color?.toColor() ?: ink
    val unsung = look.unsung?.toColor() ?: sung.copy(alpha = sung.alpha * 0.4f)
    val sweeps = look.words && synced
    // Words are drawn unsung with the sung part over them, which then fades as the line becomes a past one.
    val lit = animateFloatAsState(if (stage == 0) 1f else 0f, look.ease(), label = "lyricLit")
    @Composable
    fun lineColor(swept: Boolean) = animateColorAsState(
        if (stage == 0) (if (swept) unsung else sung) else shown.color?.toColor() ?: ink,
        look.ease(),
        label = "lyricColor",
    )
    val widest = maxOf(1f, look.past.scale, look.current.scale, look.next.scale)
    val pivot = when (look.align) {
        SkinLineAlign.START -> if (row.main.isRtl) 1f else 0f
        SkinLineAlign.CENTER -> 0.5f
        SkinLineAlign.END -> if (row.main.isRtl) 0f else 1f
    }
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                transformOrigin = TransformOrigin(pivot, 0.5f)
                this.alpha = alpha.value.coerceIn(0f, 1f)
                val radius = blur.value.dp.toPx()
                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radius > 0.5f) {
                    BlurEffect(radius, radius, TileMode.Decal)
                } else null
            }
            .then(if (onSeek != null && !hidden) Modifier.clickable(role = Role.Button) { onSeek(row.seekMs) } else Modifier)
            .padding(vertical = (look.gap / 2).dp),
        contentAlignment = if (pivot == 0f) AbsoluteAlignment.CenterLeft else if (pivot == 1f) AbsoluteAlignment.CenterRight else Alignment.Center,
    ) {
        // Narrower by the largest scale, so a grown line still fits.
        Column(Modifier.fillMaxWidth(1f / widest)) {
            val swept = sweeps && row.main.isWordSynced
            SungText(row.main, style, lineColor(swept), sung, lit.takeIf { swept }, now)
            if (row.lead != null && row.backgrounds.isNotEmpty()) {
                val small = remember(style) { style.copy(fontSize = style.fontSize * BACKING_SIZE, lineHeight = style.lineHeight * BACKING_SIZE) }
                row.backgrounds.forEach { vocal ->
                    val backingSwept = sweeps && vocal.isWordSynced
                    SungText(vocal, small, lineColor(backingSwept), sung, lit.takeIf { backingSwept }, now)
                }
            }
            if (!subLine.isNullOrBlank()) {
                BasicText(
                    subLine,
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    style.copy(
                        fontSize = look.subLineSize.sp,
                        lineHeight = (look.subLineSize * 1.3f).sp,
                        fontWeight = FontWeight.Normal,
                        color = look.subLineColor?.toColor() ?: ink.copy(alpha = ink.alpha * 0.75f),
                    ),
                )
            }
        }
    }
}

/** A vocal's text; with [lit], its words fill with [sung] as they are sung. */
@Composable
private fun SungText(vocal: StagedVocal, style: TextStyle, color: State<Color>, sung: Color, lit: State<Float>?, now: () -> Long) {
    var layout by remember(vocal) { mutableStateOf<TextLayoutResult?>(null) }
    val sweep = remember(vocal, lit != null) { if (lit != null) WordSweep(vocal) else null }
    BasicText(
        vocal.text,
        Modifier.fillMaxWidth().then(
            if (sweep == null || lit == null) Modifier else Modifier.drawWithContent {
                drawContent()
                val strength = lit.value.coerceIn(0f, 1f)
                if (strength > 0f) layout?.let { sweep.draw(this, it, now(), sung.copy(alpha = sung.alpha * strength)) }
            },
        ),
        style = style,
        onTextLayout = { layout = it },
        color = ColorProducer { color.value },
    )
}

/** Draws the sung part of a line over it. The shapes are made again only when the word or the layout changes. */
private class WordSweep(private val vocal: StagedVocal) {
    private val timing = LyricsWordTiming(vocal.units, vocal.endMs)
    private var layout: TextLayoutResult? = null
    private var word = -1
    private var done = Path()
    private var bounds = Rect.Zero
    private var shape = Path()

    fun draw(scope: DrawScope, text: TextLayoutResult, atMs: Long, color: Color) {
        val index = timing.indexAt(atMs)
        if (index < 0) return
        if (text !== layout || index != word) {
            layout = text
            word = index
            val (start, end) = vocal.charRanges[index]
            done = text.getPathForRange(0, start)
            shape = text.getPathForRange(start, end)
            bounds = shape.getBounds()
        }
        val filled = bounds.width * timing.progress(index, atMs)
        val left = if (vocal.isRtl) bounds.right - filled else bounds.left
        with(scope) {
            clipPath(done) { drawText(text, color) }
            clipPath(shape) {
                clipRect(left, bounds.top, left + filled, bounds.bottom) { drawText(text, color) }
            }
        }
    }
}

/** The playhead for drawing: between player ticks too when [everyFrame], for a smooth sweep. */
@Composable
private fun rememberLyricsPosition(progressState: StateFlow<PlaybackProgressState>, everyFrame: Boolean, speed: Float): LongState {
    val position = remember(progressState) { mutableLongStateOf(progressState.value.positionMs) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(progressState, lifecycle, everyFrame, speed) {
        val ticks = progressState.flowWithLifecycle(lifecycle)
        if (!everyFrame) {
            ticks.collect { position.longValue = it.positionMs }
        } else {
            val clock = LyricsPlaybackClock(progressState.value.positionMs, System.nanoTime())
            clock.setPlayback(true, speed, System.nanoTime())
            launch { ticks.collect { clock.observe(it.positionMs, System.nanoTime()) } }
            while (true) withFrameNanos { position.longValue = clock.frame(it) }
        }
    }
    return position
}

/** Brings line [index] to the anchor, where the list's content starts. */
private suspend fun LazyListState.centre(index: Int, ease: FiniteAnimationSpec<Float>) {
    fun row() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (row() == null) scrollToItem(index)
    val row = row() ?: return
    animateScrollBy(row.offset + row.size / 2f, ease)
}

private fun <T> SkinLyricsLook.ease(): FiniteAnimationSpec<T> =
    if (bounce > 0f) spring(dampingRatio = 1f - bounce * 0.8f, stiffness = springStiffness(transitionMs)) else tween(transitionMs)

/** The stiffness of a spring that swings once in [ms]. */
internal fun springStiffness(ms: Int): Float {
    val turn = 2 * PI * 1000 / ms.coerceAtLeast(50)
    return (turn * turn).toFloat()
}

private const val BROWSE_MS = 3_000L
private const val BACKING_SIZE = 0.65f
