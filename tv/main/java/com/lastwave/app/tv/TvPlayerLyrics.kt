package com.lastwave.app.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.data.lyrics.isRtlText
import com.lastwave.app.data.lyrics.providerForSource
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.playback.PlaybackUiDemand
import com.lastwave.app.ui.player.LYRIC_EASE
import com.lastwave.app.ui.player.LyricInterlude
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsItem
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.player.LyricsThemeSpec
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerLyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.StagedVocal
import com.lastwave.app.ui.player.buildLyricsStage
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import com.lastwave.app.ui.player.toThemeSpec
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** A break at least this long shows the three dots. */
private const val DOTS_MIN_MS = 5_000L

/** This long after the last key press the lyrics follow the song again. */
private const val BROWSE_MS = 5_000L

/** Two can be on screen while one view fades into the other, and only the last one may switch things off. */
private var lyricsShown = 0

/** The words of the song. [large] is the sing-along view that fills the whole screen. */
@Composable
internal fun TvPlayerLyrics(viewModel: PlayerViewModel, ui: PlayerLyricsUiState, large: Boolean = false) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val speeds = remember(viewModel) { viewModel.fullPlayerState.map { it.speed }.distinctUntilChanged() }
    val speed by speeds.collectAsStateWithLifecycle(initialValue = viewModel.fullPlayerState.value.speed)
    val view = LocalView.current
    val awake = settings.keepLyricsScreenAwake
    DisposableEffect(view, awake) {
        lyricsShown++
        // Without this the player reports its position only four times a second.
        PlaybackUiDemand.needsHighFrequency = true
        view.keepScreenOn = awake
        onDispose {
            if (--lyricsShown == 0) {
                PlaybackUiDemand.needsHighFrequency = false
                view.keepScreenOn = false
            }
        }
    }
    (lyrics as? LyricsUiState.Success)?.let { target ->
        TvLyricsList(
            lyrics = target,
            progress = viewModel.progressState,
            offsetMs = offset,
            fontScale = settings.lyricsFontScale,
            centered = settings.lyricsCentered,
            theme = remember(settings.lyricsStyle) { settings.lyricsStyle.toThemeSpec() },
            subLines = ui.subLines,
            secondarySubLines = ui.secondarySubLines,
            speed = speed,
            large = large,
            onSeek = viewModel.player::seekTo,
        )
    }
}

/** Romanized and translated lines, shared by the lyrics and their options. */
@Composable
internal fun rememberTvLyricsState(viewModel: PlayerViewModel, lyrics: LyricsUiState): PlayerLyricsUiState {
    val trackFlow = remember(viewModel) { viewModel.chromeState.map { it.current }.distinctUntilChanged() }
    val track by trackFlow.collectAsStateWithLifecycle(initialValue = viewModel.chromeState.value.current)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val trackKey = track?.let { it.videoId ?: it.playbackUrl ?: "${it.artist}|${it.title}" }.orEmpty()
    return rememberPlayerLyricsUiState(trackKey, lyrics, settings.translationLanguage, settings.lyricsFontScale)
}

/** What the list shows: the phone's staging for timed lyrics, so backing vocals sit under their line, and plain lines for the rest. */
internal fun tvLyricRows(lyrics: LyricsUiState.Success): List<LyricsItem> {
    if (lyrics.isSynced && lyrics.lines.isNotEmpty()) {
        return buildLyricsStage(lyrics.lines).items.filter { it is LyricLineGroup || it.endMs - it.startMs >= DOTS_MIN_MS }
    }
    val lines = if (lyrics.lines.isEmpty()) lyrics.plainLyrics.orEmpty().lines() else lyrics.lines.map { it.text }
    return lines.mapIndexedNotNull { index, text ->
        if (text.isBlank()) null else LyricLineGroup(
            lead = StagedVocal(index, 0L, null, text, emptyList(), emptyList(), isRtlText(text)), backgrounds = emptyList(),
            role = VocalRole.LEAD_LEFT, startMs = 0L, endMs = 0L, endKnown = false, stanzaGapAfter = lines.getOrNull(index + 1)?.isBlank() == true,
        )
    }
}

/** How visible a line is that is [distance] lines away from the sung one. */
internal fun tvLyricInk(distance: Int): Float = (0.5f - 0.08f * distance).coerceIn(0.2f, 0.42f)

/** The side of the screen a line sits on, whichever way it is read. */
internal fun tvLyricAlign(role: VocalRole, rtl: Boolean, centered: Boolean): TextAlign = when {
    centered || role == VocalRole.UNISON_CENTER -> TextAlign.Center
    (role == VocalRole.DUET_RIGHT) != rtl -> TextAlign.Right
    else -> TextAlign.Left
}

private val TextAlign.side: Float get() = when (this) {
    TextAlign.Center -> 0.5f
    TextAlign.Right -> 1f
    else -> 0f
}

/** The list follows the song. Moving through the lines stops that for a few seconds, or until the focus leaves. */
@Composable
internal fun TvLyricsList(
    lyrics: LyricsUiState.Success,
    progress: StateFlow<PlaybackProgressState>,
    offsetMs: Long,
    fontScale: Float,
    centered: Boolean,
    theme: LyricsThemeSpec,
    subLines: List<String?>?,
    secondarySubLines: List<String?>?,
    speed: Float = 1f,
    large: Boolean = false,
    onSeek: (Long) -> Unit,
) {
    val rows = remember(lyrics) { tvLyricRows(lyrics) }
    val synced = lyrics.isSynced && lyrics.lines.isNotEmpty()
    val rtl = remember(lyrics) { lyrics.isRtl }
    val tick = progress.collectAsStateWithLifecycle()
    val active by remember(rows, synced, offsetMs) {
        derivedStateOf { if (synced) rows.indexOfLast { it.startMs <= tick.value.positionMs + offsetMs } else -1 }
    }
    val list = remember(rows) { LazyListState(active.coerceAtLeast(0), 0) }
    val requesters = remember(rows) { List(rows.size) { FocusRequester() } }
    var hasFocus by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }
    var sought by remember(rows) { mutableIntStateOf(-1) }
    fun browse() {
        browsing = true
        touches++
    }
    LaunchedEffect(Unit) {
        snapshotFlow { touches }.collectLatest {
            delay(BROWSE_MS)
            browsing = false
        }
    }
    LaunchedEffect(list, active, browsing, sought, subLines, secondarySubLines, fontScale) {
        if (sought >= 0 && sought == active) {
            // The song has arrived at the chosen line.
            sought = -1
            browsing = false
            return@LaunchedEffect
        }
        if (browsing || active !in rows.indices) return@LaunchedEffect
        // Far away, as after a seek: be there at once instead of rushing past every line.
        if (list.layoutInfo.visibleItemsInfo.none { it.index == active }) list.scrollToItem(active)
        // The focus stays with the sung line, so the next key press starts from there.
        if (hasFocus) requesters[active].requestFocus()
        withFrameNanos { }
        val away = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }?.offset ?: 0
        if (away != 0) list.animateScrollBy(away.toFloat(), tween(550, easing = LYRIC_EASE))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The list rests with the sung line under this space.
        val above = maxHeight * 0.33f
        LazyColumn(
            Modifier.fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) browse()
                    false
                }
                .onFocusChanged {
                    if (it.hasFocus && !hasFocus) browse()
                    if (!it.hasFocus) browsing = false
                    hasFocus = it.hasFocus
                }
                .focusProperties { onEnter = { requesters.getOrNull(active)?.requestFocus() } }
                .focusGroup()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val fade = Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent)
                    onDrawWithContent {
                        drawContent()
                        drawRect(fade, blendMode = BlendMode.DstIn)
                    }
                },
            state = list,
            contentPadding = if (synced) PaddingValues(top = above, bottom = maxHeight - above) else PaddingValues(vertical = 40.dp),
        ) {
            itemsIndexed(rows, key = { index, row -> "$index:${row.startMs}" }, contentType = { _, row -> row is LyricLineGroup }) { index, row ->
                val current = index == active
                if (row is LyricLineGroup) TvLyricLine(
                    group = row,
                    distance = abs(index - active),
                    active = current || !synced,
                    synced = synced,
                    browsing = browsing,
                    marked = browsing || !large || !synced,
                    progress = progress,
                    offsetMs = offsetMs,
                    speed = speed,
                    fontScale = fontScale,
                    centered = centered,
                    theme = theme,
                    large = large,
                    subLine = subLines?.getOrNull(row.subLineIndex),
                    secondarySubLine = secondarySubLines?.getOrNull(row.subLineIndex),
                    modifier = Modifier.focusRequester(requesters[index]),
                    onClick = {
                        when {
                            !synced -> Unit
                            // Nothing is marked while the song leads, so the first press only shows which line has the focus.
                            large && !browsing -> browse()
                            else -> {
                                sought = index
                                onSeek((row.seekMs - offsetMs).coerceAtLeast(0L))
                            }
                        }
                    },
                ) else TvLyricDots(
                    row, current, progress, offsetMs, large,
                    tvLyricAlign((row as? LyricInterlude)?.role ?: VocalRole.LEAD_LEFT, rtl, centered),
                )
            }
        }
    }
}

@Composable
internal fun TvLyricsOptions(viewModel: PlayerViewModel, ui: PlayerLyricsUiState, onDismiss: () -> Unit) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    var sources by remember { mutableStateOf(false) }
    var styles by remember { mutableStateOf(false) }
    // Stays once shown: a button that goes away under the focus would leave the remote with nothing.
    val missing = remember { lyrics !is LyricsUiState.Success }
    val provider = providerForSource((lyrics as? LyricsUiState.Success)?.source)
    TvPlayerDialog("Lyrics options", onDismiss) {
        item {
            val status = when (val current = lyrics) {
                LyricsUiState.Idle -> "Play a song to see its lyrics."
                LyricsUiState.Loading -> "Finding lyrics…"
                LyricsUiState.Empty -> "No lyrics found."
                is LyricsUiState.Error -> current.message
                is LyricsUiState.Success -> if (current.isInstrumental) "Instrumental" else "Lyrics from ${current.source ?: "this song"}"
            }
            Text(status, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (missing || lyrics !is LyricsUiState.Success) item { TvButton("Search again", viewModel::retryLyrics, Modifier.fillMaxWidth()) }
        item { TvSettingRow("Style", settings.lyricsStyle.displayName, { styles = true }) }
        item {
            TvSliderRow("Size", settings.lyricsFontScale, 0.7f..1.5f, 0.1f, "${(settings.lyricsFontScale * 100).roundToInt()}%") { viewModel.setLyricsFontScale(it) }
        }
        item {
            // A higher offset shows the lyrics earlier, and earlier belongs on the left.
            TvSliderRow("Timing", -offset.toFloat(), -10_000f..10_000f, 100f, tvLyricTiming(offset)) { viewModel.setLyricsOffsetMs(-it.roundToLong()) }
        }
        item { TvButton("Reset timing", { viewModel.setLyricsOffsetMs(0L) }, Modifier.fillMaxWidth()) }
        item { TvSettingRow("Romanize", enabled(ui.displayMode.showsRomanization), { ui.toggle(LyricsDisplayMode.Romanized) }) }
        item { TvSettingRow("Translate", enabled(com.lastwave.app.ui.player.LyricsTranslateMemory.state(androidx.compose.ui.platform.LocalContext.current).value), { ui.toggle(LyricsDisplayMode.Translated) }) }
        item { TvSettingRow("Provider", provider?.title ?: "Choose", { sources = true; viewModel.probeLyricsProviders() }) }
        item { TvButton("Try another source", { viewModel.tryAnotherLyricsSource(); onDismiss() }, Modifier.fillMaxWidth()) }
    }
    if (styles) TvOptionsDialog("Lyrics style", LyricsStyle.entries.map { style ->
        TvOption(style.displayName, style == settings.lyricsStyle) { viewModel.setLyricsStyle(style) }
    }) { styles = false }
    if (sources) TvOptionsDialog("Lyrics provider", (LyricsProvider.entries - LyricsProvider.SPOTIFY).map { choice ->
        TvOption("${choice.title}${providerStatuses[choice]?.label?.let { " · $it" }.orEmpty()}", choice == provider) { viewModel.selectLyricsProvider(choice) }
    }) { sources = false }
}

internal fun tvLyricTiming(offsetMs: Long): String =
    if (offsetMs == 0L) "On time" else "%.1f s %s".format(abs(offsetMs) / 1_000f, if (offsetMs > 0L) "early" else "late")

/** One line with its backing vocals and, when switched on, how it sounds and what it means. */
@Composable
private fun TvLyricLine(
    group: LyricLineGroup,
    distance: Int,
    active: Boolean,
    synced: Boolean,
    browsing: Boolean,
    marked: Boolean,
    progress: StateFlow<PlaybackProgressState>,
    offsetMs: Long,
    speed: Float,
    fontScale: Float,
    centered: Boolean,
    theme: LyricsThemeSpec,
    large: Boolean,
    subLine: String?,
    secondarySubLine: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val color = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val vocals = remember(group) { listOfNotNull(group.lead) + group.backgrounds }
    val text = vocals.first().text
    val align = tvLyricAlign(group.role, vocals.first().isRtl, centered)
    val size = (if (large) 44.sp else type.headlineSmall.fontSize * 1.12f) * (fontScale * theme.fontSizeMultiplier)
    val position = remember { mutableLongStateOf(progress.value.positionMs) }
    if (active && group.isWordSynced) LaunchedEffect(progress, speed) { followTvPlayhead(progress, speed, position) }
    val lit = animateFloatAsState(if (active) 1f else 0f, tween(if (active) 250 else 500), label = "tvLyricLit")
    TvAction(
        "${group.startMs}:$text", onClick,
        modifier.padding(bottom = if (group.stanzaGapAfter) 12.dp else 0.dp).fillMaxWidth()
            .semantics { contentDescription = if (synced) "Seek to lyric: $text" else text },
        focusScale = 1f, color = Color.Transparent, focusedColor = if (marked) color.onSurface.copy(alpha = 0.12f) else Color.Transparent,
        focusedContentColor = color.onSurface,
    ) { focused ->
        val rest = animateFloatAsState(
            when {
                active -> 0.42f
                focused && marked -> 1f
                browsing -> 0.6f
                else -> tvLyricInk(distance)
            },
            tween(400), label = "tvLyricRest",
        )
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = if (large) 14.dp else 10.dp).graphicsLayer {
                scaleX = 0.96f + 0.04f * lit.value
                scaleY = scaleX
                transformOrigin = TransformOrigin(align.side, 0.5f)
            },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            vocals.forEachIndexed { index, vocal ->
                val textSize = if (index == 0) size else size * 0.7f
                TvKaraokeText(
                    vocal,
                    type.headlineSmall.copy(
                        fontSize = textSize, lineHeight = textSize * 1.3f, fontWeight = theme.activeFontWeight,
                        // The app's font has no bold for other scripts; the system's fonts do.
                        fontFamily = if (vocal.text.any { it in '\u0590'..'\u1DFF' || it >= '\u2E80' }) FontFamily.Default else theme.fontFamily ?: type.headlineSmall.fontFamily,
                        textAlign = align, textDirection = if (vocal.isRtl) TextDirection.Rtl else TextDirection.Ltr, textMotion = TextMotion.Animated,
                    ),
                    ink = color.onSurface, rest = { rest.value }, lit = { lit.value }, positionMs = { position.longValue + offsetMs },
                )
            }
            @Composable
            fun sub(text: String?, style: TextStyle) {
                if (!text.isNullOrBlank()) Text(
                    text,
                    Modifier.fillMaxWidth().graphicsLayer {
                        alpha = 0.8f * (rest.value + (1f - rest.value) * lit.value)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                    color = color.onSurface, style = style.copy(textAlign = align, textDirection = TextDirection.Content),
                )
            }
            sub(subLine, if (large) type.titleLarge.copy(fontSize = 26.sp * fontScale, lineHeight = 34.sp * fontScale) else type.titleMedium)
            sub(secondarySubLine, if (large) type.titleLarge.copy(fontSize = 23.sp * fontScale, lineHeight = 30.sp * fontScale) else type.bodyLarge)
        }
    }
}

/** Three dots that fill up until the singing starts again. Their place is always kept, so the lines never jump. */
@Composable
private fun TvLyricDots(gap: LyricsItem, active: Boolean, progress: StateFlow<PlaybackProgressState>, offsetMs: Long, large: Boolean, align: TextAlign) {
    val ink = MaterialTheme.colorScheme.onSurface
    val tick = progress.collectAsStateWithLifecycle()
    val lit = animateFloatAsState(if (active) 1f else 0f, tween(400), label = "tvLyricDots")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(if (large) 72.dp else 44.dp)
            .then(if (active) Modifier.semantics { contentDescription = "Instrumental" } else Modifier)
            .drawBehind {
                if (lit.value == 0f) return@drawBehind
                val radius = (if (large) 7.dp else 5.dp).toPx()
                val step = radius * 4f
                val start = radius + (size.width - 2f * step - 2f * radius) * align.side
                val done = (tick.value.positionMs + offsetMs - gap.startMs).toFloat() / (gap.endMs - gap.startMs) * 3f
                repeat(3) { dot ->
                    val full = (done - dot).coerceIn(0f, 1f)
                    drawCircle(ink.copy(alpha = lit.value * (0.25f + 0.65f * full)), radius * (0.8f + 0.2f * full), Offset(start + dot * step, size.height / 2f))
                }
            },
    )
}
