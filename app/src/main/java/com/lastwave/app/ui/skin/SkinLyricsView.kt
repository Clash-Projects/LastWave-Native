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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import com.lastwave.app.data.skin.SkinLyricWord
import com.lastwave.app.data.skin.SkinLyricsLook
import com.lastwave.app.data.skin.SkinMotionProperty
import com.lastwave.app.data.skin.SkinPose
import com.lastwave.app.data.skin.SkinSound
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.LyricWordSweep
import com.lastwave.app.ui.player.LyricWordSweepText
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsPlaybackClock
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.LyricsWordTiming
import com.lastwave.app.ui.player.StagedVocal
import com.lastwave.app.ui.player.lyricsFadingEdge
import com.lastwave.app.ui.player.rememberPlayerWindowActive
import com.lastwave.app.ui.player.romanizedUnitsFor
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
    SkinBarIcons(colors.onBackground)
    val tools = rememberSkinLyricsTools(skin, look.subLine, lyrics, track, progressState)
    val shown = tools.ui.displayMode
    val active = state.isPlaying && !state.isBuffering && isOpen && rememberPlayerWindowActive()
    val touch = remember { SkinTouch() }
    CompositionLocalProvider(
        LocalContentColor provides colors.onBackground,
        LocalSkinShaderInputs provides SkinShaderInputs(progressState, state.isPlaying, colors.primary, active, touch),
    ) {
        Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SkinIconButton(skin, SkinIcon.COLLAPSE, Icons.Rounded.ExpandMore, stringResource(R.string.skin_cd_collapse), onClose)
                Spacer(Modifier.weight(1f))
                if (tools.ui.lines != null) {
                    LyricsTool(Icons.Rounded.Translate, stringResource(R.string.ly_translate_cd), shown.showsTranslation) {
                        tools.toggle(LyricsDisplayMode.Translated)
                    }
                    LyricsTool(Icons.Rounded.Language, stringResource(R.string.ly_romanize_cd), shown.showsRomanization) {
                        tools.toggle(LyricsDisplayMode.Romanized)
                    }
                }
                if (lyrics.shareable) {
                    LyricsTool(Icons.Rounded.Share, stringResource(R.string.lyshare_title), null) { tools.open = SkinLyricsDialog.SHARE }
                }
                LyricsTool(Icons.Rounded.MoreVert, stringResource(R.string.player_lyrics_options), null) { tools.open = SkinLyricsDialog.OPTIONS }
            }
            SkinLyricsView(
                skin, look, lyrics, tools, progressState, player, state.speed,
                active = active,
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
    SkinLyricsView(
        page.skin, look, lyrics, page.lyricsTools, page.progressState, page.player, page.state.speed,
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
    tools: SkinLyricsTools?,
    progressState: StateFlow<PlaybackProgressState>,
    player: MusicPlayer,
    speed: Float,
    /** Playing and on screen. */
    active: Boolean,
    ink: Color,
    modifier: Modifier,
) {
    val family = rememberSkinFont(skin, look.font) ?: MaterialTheme.typography.bodyLarge.fontFamily
    val scale = tools?.ui?.fontScale ?: lyrics.fontScale
    val style = remember(look, family, scale) {
        TextStyle(
            fontSize = (look.textSize * scale).sp,
            lineHeight = (look.textSize * scale * 1.25f).sp,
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
        Box(modifier.lyricsOptionsOnHold(tools), contentAlignment = Alignment.Center) {
            Text(stringResource(note), color = ink.copy(alpha = ink.alpha * 0.6f), fontFamily = family, textAlign = TextAlign.Center)
        }
        return
    }
    val sourceLines = remember(lyrics.state) {
        (lyrics.state as? LyricsUiState.Success)?.takeIf { !it.isInstrumental }?.lines.orEmpty()
    }
    val sung = look.current.color?.toColor() ?: ink
    val unsung = look.unsung?.toColor() ?: sung.copy(alpha = sung.alpha * 0.4f)
    val brush = rememberSkinTextBrush(skin, look.textShader)
    val paint = remember(look, sung, unsung, brush) { SungPaint(look.words, look.word, sung, unsung, brush) }
    val offset by rememberUpdatedState(lyrics.offsetMs)
    val second = tools?.takeIf { it.chosen || look.subLine != SkinSubLine.NONE }?.ui
    val romanizedShown = second?.subLines?.any { !it.isNullOrBlank() } == true
    val everyFrame = active && ((paint.timed && rows.wordTimed) || romanizedShown)
    val position = rememberLyricsPosition(progressState, everyFrame = everyFrame, speed)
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
    SkinShaderBox(skin, look.shader.takeUnless { look.shaderBehind }, modifier.lyricsOptionsOnHold(tools)) {
        if (look.shaderBehind) SkinShaderBox(skin, look.shader, Modifier.fillMaxSize()) {}
        BoxWithConstraints(Modifier.fillMaxSize()) {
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
                    val sourceLine = sourceLines.getOrNull(row.subLineIndex)
                    val romanized = second?.subLines?.getOrNull(row.subLineIndex)
                    val translated = second?.secondarySubLines?.getOrNull(row.subLineIndex)
                    val romanizedUnits = remember(row, romanized, sourceLine) {
                        romanizedUnitsFor(row, romanized, sourceLine)
                    }
                    LyricRow(
                        row, index, rows.synced, look, style, ink, paint,
                        romanized = romanized,
                        translated = translated,
                        romanizedUnits = romanizedUnits,
                        scale, current, browsing, now, onSeek,
                    )
                }
            }
        }
    }
}

/** What the sung words are painted with. [brush] is the skin's text shader, given the word's progress. */
private class SungPaint(
    val words: Boolean,
    val word: SkinLyricWord?,
    val sung: Color,
    val unsung: Color,
    val brush: ((Size, Map<String, FloatArray>) -> Brush?)?,
) {
    /** Follows word times when the lyrics have them. */
    val timed = words || word != null

    fun brushFor(size: Size, progress: Float): Brush? = brush?.invoke(
        size,
        mapOf("word" to floatArrayOf(progress), "sung" to sung.floats(), "unsung" to unsung.floats()),
    )
}

private fun Color.floats() = floatArrayOf(red, green, blue, alpha)

@Composable
private fun LyricRow(
    row: LyricLineGroup,
    index: Int,
    synced: Boolean,
    look: SkinLyricsLook,
    style: TextStyle,
    ink: Color,
    paint: SungPaint,
    romanized: String?,
    translated: String?,
    romanizedUnits: List<LyricSyllable>,
    textScale: Float,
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
    val sweeps = paint.timed && synced
    // Words are drawn unsung with the sung part over them, which then fades as the line becomes a past one.
    val lit = animateFloatAsState(if (stage == 0) 1f else 0f, look.ease(), label = "lyricLit")
    @Composable
    fun lineColor(swept: Boolean) = animateColorAsState(
        if (stage == 0) (if (swept) paint.unsung else paint.sung) else shown.color?.toColor() ?: ink,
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
            SungText(row.main, style, lineColor(swept), paint, lit, swept, now)
            if (row.lead != null && row.backgrounds.isNotEmpty()) {
                val small = remember(style) { style.copy(fontSize = style.fontSize * BACKING_SIZE, lineHeight = style.lineHeight * BACKING_SIZE) }
                row.backgrounds.forEach { vocal ->
                    val backingSwept = sweeps && vocal.isWordSynced
                    SungText(vocal, small, lineColor(backingSwept), paint, lit, backingSwept, now)
                }
            }
            val subStyle = style.copy(
                fontSize = (look.subLineSize * textScale).sp,
                lineHeight = (look.subLineSize * textScale * 1.3f).sp,
                fontWeight = FontWeight.Normal,
                color = look.subLineColor?.toColor() ?: ink.copy(alpha = ink.alpha * 0.75f),
            )
            if (!romanized.isNullOrBlank()) {
                val sweep = remember(romanized, romanizedUnits, row.endMs, row.endKnown) {
                    if (romanizedUnits.isEmpty()) null else LyricWordSweep(
                        romanized,
                        romanizedUnits,
                        row.endMs.takeIf { row.endKnown },
                    )
                }
                if (sweep != null && sweep.hasTiming) {
                    val active = stage == 0
                    LyricWordSweepText(
                        text = romanized,
                        sweep = sweep,
                        style = subStyle,
                        color = subStyle.color,
                        inactiveAlpha = if (active) 0.55f else 1f,
                        activeAlpha = 1f,
                        activation = { if (active) 1f else 0f },
                        currentPositionMs = now,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                } else {
                    BasicText(romanized, Modifier.fillMaxWidth().padding(top = 4.dp), subStyle)
                }
            }
            if (!translated.isNullOrBlank()) {
                BasicText(translated, Modifier.fillMaxWidth().padding(top = 4.dp), subStyle)
            }
        }
    }
}

/** A vocal's text; while [lit], its sung words are painted over it, or each word drawn on its own when the skin moves them. */
@Composable
private fun SungText(vocal: StagedVocal, style: TextStyle, color: State<Color>, paint: SungPaint, lit: State<Float>, swept: Boolean, now: () -> Long) {
    var layout by remember(vocal) { mutableStateOf<TextLayoutResult?>(null) }
    val timing = remember(vocal, swept) { if (swept) LyricsWordTiming(vocal.units, vocal.endMs) else null }
    val motion = remember(timing, paint.word) { paint.word?.let { word -> timing?.let { WordMotion(vocal, it, word) } } }
    val sweep = remember(timing, paint.words, paint.word) { timing?.takeIf { paint.words && paint.word == null }?.let { WordSweep(vocal, it) } }
    BasicText(
        vocal.text,
        Modifier.fillMaxWidth().then(
            if (timing == null && paint.brush == null) Modifier else Modifier.drawWithContent {
                val strength = lit.value.coerceIn(0f, 1f)
                val text = layout
                if (strength <= 0f || text == null) {
                    drawContent()
                    return@drawWithContent
                }
                val at = now()
                val brush = paint.brushFor(size, timing?.wordProgress(at) ?: vocal.lineProgress(at))
                when {
                    motion != null -> motion.draw(this, text, at, strength, color.value, paint, brush)
                    sweep != null -> {
                        drawContent()
                        sweep.draw(this, text, at, paint.sung, brush, strength)
                    }
                    else -> {
                        drawContent()
                        if (brush != null) drawText(text, brush, alpha = strength)
                    }
                }
            },
        ),
        style = style,
        onTextLayout = { layout = it },
        color = ColorProducer { color.value },
    )
}

private fun LyricsWordTiming.wordProgress(atMs: Long): Float = indexAt(atMs).let { if (it < 0) 0f else progress(it, atMs) }

private fun StagedVocal.lineProgress(atMs: Long): Float =
    endMs?.takeIf { it > startMs }?.let { ((atMs - startMs).toFloat() / (it - startMs)).coerceIn(0f, 1f) } ?: 0f

/** Draws the sung part of a line over it. The shapes are made again only when the word or the layout changes. */
private class WordSweep(private val vocal: StagedVocal, private val timing: LyricsWordTiming) {
    private var layout: TextLayoutResult? = null
    private var word = -1
    private var done = Path()
    private var pieces = emptyList<WordPiece>()

    fun draw(scope: DrawScope, text: TextLayoutResult, atMs: Long, sung: Color, brush: Brush?, strength: Float) {
        val index = timing.indexAt(atMs)
        if (index < 0) return
        if (text !== layout || index != word) {
            layout = text
            word = index
            done = text.getPathForRange(0, vocal.charRanges[index].first)
            pieces = text.wordPieces(vocal, index)
        }
        val progress = timing.progress(index, atMs)
        with(scope) {
            clipPath(done) { drawSung(text, sung, brush, strength) }
            pieces.forEach { piece ->
                piece.sungPart(progress, vocal.isRtl).let { clipRect(it.left, it.top, it.right, it.bottom) { drawSung(text, sung, brush, strength) } }
            }
        }
    }
}

/** The part of a word that stands on one row, which holds the word from [from] to [to] of its width. */
private class WordPiece(val box: Rect, val from: Float, val to: Float) {
    fun sungPart(progress: Float, rtl: Boolean): Rect {
        val filled = box.width * pieceProgress(from, to, progress)
        return if (rtl) box.copy(left = box.right - filled) else box.copy(right = box.left + filled)
    }
}

/** Word [index] row by row: a long word, or a phrase timed as one, can wrap. */
private fun TextLayoutResult.wordPieces(vocal: StagedVocal, index: Int): List<WordPiece> {
    val (from, to) = vocal.charRanges[index]
    // The space before a word that starts a row still stands on the row above.
    val (start, end) = inkRange(vocal.text, from, to) ?: return emptyList()
    val boxes = (getLineForOffset(start)..getLineForOffset(end - 1)).mapNotNull { row ->
        val first = maxOf(start, getLineStart(row))
        val last = minOf(end, getLineEnd(row))
        if (first >= last) return@mapNotNull null
        val glyphs = getPathForRange(first, last).getBounds()
        Rect(glyphs.left, getLineTop(row), glyphs.right, getLineBottom(row)).takeIf { it.width > 0f }
    }
    val width = boxes.fold(0f) { sum, box -> sum + box.width }
    var before = 0f
    return boxes.map { box -> WordPiece(box, before / width, (before + box.width) / width).also { before += box.width } }
}

/** Each word of the sung line on its own, moved and coloured by the skin's word animation; blur is left out. */
private class WordMotion(private val vocal: StagedVocal, private val timing: LyricsWordTiming, private val word: SkinLyricWord) {
    private val pose = SkinPose()
    private var layout: TextLayoutResult? = null
    private var words = emptyList<List<WordPiece>>()

    fun draw(scope: DrawScope, text: TextLayoutResult, atMs: Long, strength: Float, line: Color, paint: SungPaint, brush: Brush?) {
        if (text !== layout) {
            layout = text
            words = vocal.charRanges.indices.map { text.wordPieces(vocal, it) }
        }
        val current = timing.indexAt(atMs)
        for (i in words.indices) {
            val progress = if (i == current) timing.progress(i, atMs) else 0f
            val stage = wordStage(i, current, progress)
            word.poseOf(stage, progress, pose)
            // Fades back to the plain line as it stops being the sung one.
            fun value(property: SkinMotionProperty) = property.neutral + (pose[property] - property.neutral) * strength
            val own = word.colorOf(stage, progress)?.toColor()
            val alpha = value(SkinMotionProperty.OPACITY).coerceIn(0f, 1f)
            val grow = value(SkinMotionProperty.SCALE)
            for (piece in words[i]) with(scope) {
                val box = piece.box
                val room = size.width
                val growX = (grow * value(SkinMotionProperty.SCALE_X)).coerceAtMost(maxOf(1f, room / box.width))
                // The transform block has no density of its own, so the offsets are worked out first.
                val moved = box.center.x + value(SkinMotionProperty.X).dp.toPx()
                val half = box.width * growX / 2
                val dx = moved - box.center.x + shiftInside(moved - half, moved + half, room)
                val dy = value(SkinMotionProperty.Y).dp.toPx()
                withTransform({
                    translate(dx, dy)
                    rotate(value(SkinMotionProperty.ROTATE), box.center)
                    scale(growX, grow * value(SkinMotionProperty.SCALE_Y), box.center)
                }) {
                    clipRect(box.left, box.top, box.right, box.bottom) {
                        drawText(text, lerp(line, own ?: if (stage < 0) paint.sung else paint.unsung, strength), alpha = alpha)
                        if (own == null && stage < 0 && brush != null) drawText(text, brush, alpha = alpha * strength)
                        if (own == null && stage == 0) {
                            piece.sungPart(progress, vocal.isRtl).let {
                                clipRect(it.left, it.top, it.right, it.bottom) { drawSung(text, paint.sung, brush, alpha * strength) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawSung(text: TextLayoutResult, sung: Color, brush: Brush?, strength: Float) {
    if (brush != null) drawText(text, brush, alpha = strength) else drawText(text, sung, alpha = strength)
}

/** The playhead for drawing: between player ticks too when [everyFrame], for a smooth sweep. */
@Composable
internal fun rememberLyricsPosition(progressState: StateFlow<PlaybackProgressState>, everyFrame: Boolean, speed: Float): LongState {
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
