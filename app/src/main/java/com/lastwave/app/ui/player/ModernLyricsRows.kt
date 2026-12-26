package com.lastwave.app.ui.player

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.LyricsTranslation
import com.lastwave.app.data.lyrics.RomanizedSyllables
import com.lastwave.app.data.lyrics.VocalRole
import kotlinx.coroutines.flow.collectLatest

/** Rows and auto-follow share one playback-derived focus; karaoke timing stays unchanged. */
@Composable
internal fun ModernSyncedLyricsList(
    stage: LyricsStage,
    sourceLines: List<LyricLine>,
    isOverallRtl: Boolean,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    currentPositionMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Aligned sub-line per source row index ([LyricsTranslation] output), or null. */
    subLines: List<String?>? = null,
    /** Optional second sub-line (translation) rendered below romanization when both are on. */
    secondarySubLines: List<String?>? = null,
    /** Shared 0..1 reveal for every sub-line; read per frame, not recomposed. */
    subReveal: () -> Float = { 0f },
    secondarySubReveal: () -> Float = subReveal,
    subLineStyle: TextStyle? = null,
    displayMode: LyricsDisplayMode = LyricsDisplayMode.Original,
    lyricsStyle: LyricsStyle = LocalLyricsStyleState.current.style,
    onLongClickLine: ((Int) -> Unit)? = null,
) {
    val items = stage.items
    val listState = rememberLazyListState()
    var userScrolledTime by remember { mutableLongStateOf(0L) }
    val currentPositionMsState by rememberUpdatedState(currentPositionMs)

    val activeState = remember(stage) {
        derivedStateOf { stage.activeIndex(currentPositionMsState()) }
    }
    val themeSpec = remember(lyricsStyle) { lyricsStyle.toThemeSpec() }
    val focusState = remember(stage) {
        derivedStateOf(structuralEqualityPolicy()) { lyricsTransitionFocus(stage.starts, currentPositionMsState()) }
    }
    val focusValue: () -> Float = remember(focusState) { { focusState.value } }
    val blurCache = remember(themeSpec, lyricsStyle) {
        LyricsRowBlurCache(maxOf(9.5f, themeSpec.blurRadiusPx, themeSpec.futureBlurFalloffPx.maxOrNull() ?: 0f))
    }
    val isDraggedState = listState.interactionSource.collectIsDraggedAsState()
    val waveBrowsingReveal = if (lyricsStyle == LyricsStyle.WAVE) {
        animateFloatAsState(
            targetValue = if (isDraggedState.value) 1f else 0f,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "waveLyricsBrowsing",
        )
    } else null
    val userScrollActive = remember { BooleanArray(1) }
    LaunchedEffect(listState) {
        snapshotFlow { isDraggedState.value to listState.isScrollInProgress }
            .collect { (dragged, scrolling) ->
                if (dragged) userScrollActive[0] = true
                if (userScrollActive[0]) userScrolledTime = android.os.SystemClock.uptimeMillis()
                if (!dragged && !scrolling) userScrollActive[0] = false
            }
    }
    val latestOnSeek by rememberUpdatedState(onSeek)
    val seek: (Long) -> Unit = remember(listState) {
        { timeMs ->
            userScrollActive[0] = false
            userScrolledTime = 0L
            latestOnSeek(timeMs)
        }
    }

    LaunchedEffect(stage, themeSpec, isPlaying, normalStyle, accompanimentStyle, subLineStyle, subLines != null) {
        val autoFollowState = LyricsAutoFollowState()
        var lastUserScroll = 0L
        snapshotFlow { Triple(focusValue(), userScrolledTime, listState.layoutInfo.viewportSize.height) }
            .collectLatest { (_, userScroll, _) ->
                if (userScroll != lastUserScroll) autoFollowState.recovering = userScroll > 0L
                lastUserScroll = userScroll
                val graceMs = if (isPlaying) 600L else 5000L
                val remaining = graceMs - (android.os.SystemClock.uptimeMillis() - userScroll)
                if (userScroll > 0L && remaining > 0L) delay(remaining)
                if (userScrollActive[0] || isDraggedState.value || items.isEmpty()) return@collectLatest
                try {
                    runLyricsAutoFollowPass(
                        state = autoFollowState,
                        awaitFrameNanos = { withFrameNanos { it } },
                    ) { dt, currentlyRecovering ->
                        val focus = focusValue().coerceIn(0f, items.lastIndex.toFloat())
                        val lower = focus.toInt()
                        val fraction = focus - lower
                        val info = listState.layoutInfo
                        if (info.viewportSize.height <= 0) return@runLyricsAutoFollowPass LyricsAutoFollowStep.STOP
                        val anchor = info.viewportSize.height *
                            (themeSpec.scrollAnchorFraction ?: LYRIC_ANCHOR_FRACTION)
                        val first = info.visibleItemsInfo.find { it.index == lower }
                        if (first == null) {
                            // A seek can cross a whole verse; do not animate through unrelated lyrics.
                            listState.scrollToItem(lower, -anchor.roundToInt())
                            return@runLyricsAutoFollowPass LyricsAutoFollowStep.JUMPED
                        }
                        val nextOffset = info.visibleItemsInfo.find { it.index == lower + 1 }?.offset
                            ?: (first.offset + first.size)
                        val delta = first.offset + (nextOffset - first.offset) * fraction - anchor
                        if (kotlin.math.abs(delta) < 0.5f) {
                            return@runLyricsAutoFollowPass LyricsAutoFollowStep.SETTLED
                        }
                        val gain = if (currentlyRecovering) 1f - kotlin.math.exp(-dt / 100f) else 1f
                        val consumed = listState.scrollBy(delta * gain)
                        if (kotlin.math.abs(consumed) < 0.01f) LyricsAutoFollowStep.STOP else LyricsAutoFollowStep.CONTINUE
                    }
                } catch (_: kotlinx.coroutines.CancellationException) {
                    // A drag may cancel the scroll mutation, but never swallow host cancellation.
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.lyricsFadingEdge(topFadeDp = 36.dp, bottomFadeDp = 110.dp),
        contentPadding = PaddingValues(top = 40.dp, bottom = 140.dp, start = 20.dp, end = 20.dp),
    ) {
        itemsIndexed(
            items,
            key = { index, item ->
                val kind = when (item) {
                    is LyricIntro -> "i"
                    is LyricInterlude -> "b"
                    is LyricLineGroup -> "g"
                }
                "$kind$index:${item.startMs}"
            },
            contentType = { _, item ->
                when (item) {
                    is LyricIntro -> "intro"
                    is LyricInterlude -> "interlude"
                    is LyricLineGroup -> if (item.isWordSynced) "word" else "line"
                }
            },
        ) { index, item ->
            when (item) {
                is LyricIntro -> {
                    if (lyricsStyle == LyricsStyle.WAVE) {
                        LyricIntroRow(
                            item = item,
                            index = index,
                            activeState = activeState,
                            currentPositionMs = currentPositionMs,
                        )
                    } else if (item.endMs >= 3000L) {
                        LyricInterludeRow(
                            item = LyricInterlude(startMs = 0L, endMs = item.endMs, role = VocalRole.LEAD_LEFT),
                            index = index,
                            activeState = activeState,
                            focus = focusValue,
                            blurCache = blurCache,
                            isOverallRtl = isOverallRtl,
                            currentPositionMs = currentPositionMs,
                            isPlaying = isPlaying,
                            lyricsStyle = lyricsStyle,
                            themeSpec = themeSpec,
                            onSeek = seek,
                            browsing = isDraggedState,
                        )
                    }
                }
                is LyricInterlude -> LyricInterludeRow(
                    item = item,
                    index = index,
                    activeState = activeState,
                    focus = focusValue,
                    blurCache = blurCache,
                    isOverallRtl = isOverallRtl,
                    currentPositionMs = currentPositionMs,
                    isPlaying = isPlaying,
                    lyricsStyle = lyricsStyle,
                    themeSpec = themeSpec,
                    onSeek = seek,
                    browsing = isDraggedState,
                )
                is LyricLineGroup -> {
                    val sourceLine = sourceLines.getOrNull(item.subLineIndex)
                    val subLine = subLines?.getOrNull(item.subLineIndex)
                        ?: if (displayMode.showsRomanization) {
                            sourceLine?.transliteration
                        } else null
                    val secondarySubLine = secondarySubLines?.getOrNull(item.subLineIndex)
                    val subLineUnits = remember(subLine, sourceLine, item.startMs, item.endMs, item.endKnown) {
                        RomanizedSyllables.forLine(
                            line = sourceLine,
                            text = subLine,
                            fallbackStartMs = item.startMs,
                            fallbackEndMs = item.endMs.takeIf { item.endKnown },
                        )
                    }
                    val waveEnds = remember(stage, sourceLines, index, lyricsStyle) {
                        val wave = lyricsStyle == LyricsStyle.WAVE
                        listOf(item.lead?.takeIf { wave || !it.isWordSynced }
                            ?.let { waveLyricsEndMs(stage, sourceLines, index, it, false) }) +
                            item.backgrounds.map {
                                if (wave || !it.isWordSynced) waveLyricsEndMs(stage, sourceLines, index, it, true) else null
                            }
                    }
                    val overlapEndMs = if (lyricsStyle == LyricsStyle.WAVE) {
                        minOf(item.endMs, waveEnds.filterNotNull().maxOrNull() ?: item.endMs)
                    } else item.endMs
                    LyricGroupRow(
                        group = item,
                        waveEndMs = waveEnds,
                        overlapEndMs = overlapEndMs,
                        overlapsNext = item.endKnown && items.getOrNull(index + 1)?.let { it.startMs < overlapEndMs } == true,
                        index = index,
                        isStaged = stage.isStaged,
                        isOverallRtl = isOverallRtl,
                        activeState = activeState,
                        focus = focusValue,
                        blurCache = blurCache,
                        browsing = isDraggedState,
                        waveBrowsingReveal = waveBrowsingReveal,
                        currentPositionMs = currentPositionMs,
                        normalStyle = normalStyle,
                        accompanimentStyle = accompanimentStyle,
                        subLine = subLine,
                        secondarySubLine = secondarySubLine,
                        subLineUnits = subLineUnits,
                        subLineStyle = subLineStyle,
                        subReveal = subReveal,
                        secondarySubReveal = secondarySubReveal,
                        onSeek = seek,
                        onLongClick = onLongClickLine?.let { callback -> { callback(item.subLineIndex) } },
                        lyricsStyle = lyricsStyle,
                        themeSpec = themeSpec,
                    )
                }
            }
        }
    }
}


internal class LyricsAutoFollowState(
    var recovering: Boolean = false,
    var lastFrameNanos: Long = 0L,
)

internal enum class LyricsAutoFollowStep {
    CONTINUE,
    JUMPED,
    SETTLED,
    STOP,
}

/**
 * Runs one auto-follow pass for the current snapshot emission.
 * Always awaits a frame before scrolling: scrollBy mutates layoutInfo, which
 * re-emits into snapshotFlow and restarts collectLatest, so running the first
 * step synchronously would spin on the main thread until ANR.
 *
 * Updates [state] after each step so a pass canceled while awaiting the next
 * frame never discards jump recovery or frame timing progress.
 */
internal suspend fun runLyricsAutoFollowPass(
    state: LyricsAutoFollowState,
    awaitFrameNanos: suspend () -> Long,
    step: suspend (dtMs: Float, recovering: Boolean) -> LyricsAutoFollowStep,
) {
    do {
        val now = awaitFrameNanos()
        val dt = if (state.lastFrameNanos == 0L) 16f else
            ((now - state.lastFrameNanos) / 1_000_000f).coerceIn(0f, 50f)
        state.lastFrameNanos = now
        when (step(dt, state.recovering)) {
            LyricsAutoFollowStep.JUMPED -> state.recovering = true
            LyricsAutoFollowStep.SETTLED -> {
                state.recovering = false
                break
            }
            LyricsAutoFollowStep.STOP -> break
            LyricsAutoFollowStep.CONTINUE -> Unit
        }
    } while (state.recovering)
}

internal class LyricsRowBlurCache(private val maximum: Float) {
    private val effects = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && maximum > 0f) {
        Array(129) { step ->
            if (step == 0) null else BlurEffect(maximum * step / 128f, maximum * step / 128f)
        }
    } else null

    fun effect(radius: Float): BlurEffect? =
        if (maximum <= 0f) null else effects?.get((radius / maximum * 128f).roundToInt().coerceIn(0, 128))

    fun fallbackAlpha(radius: Float): Float =
        if (effects == null) 1f - (radius / 40f).coerceIn(0f, 0.4f) else 1f
}

@Composable
internal fun LyricGroupRow(
    group: LyricLineGroup,
    waveEndMs: List<Long?>,
    overlapEndMs: Long,
    overlapsNext: Boolean,
    index: Int,
    isStaged: Boolean,
    isOverallRtl: Boolean,
    activeState: androidx.compose.runtime.State<Int>,
    focus: () -> Float,
    blurCache: LyricsRowBlurCache,
    browsing: androidx.compose.runtime.State<Boolean>,
    waveBrowsingReveal: androidx.compose.runtime.State<Float>?,
    currentPositionMs: () -> Long,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    subLine: String?,
    secondarySubLine: String? = null,
    subLineUnits: List<LyricSyllable> = emptyList(),
    subLineStyle: TextStyle?,
    subReveal: () -> Float,
    secondarySubReveal: () -> Float = subReveal,
    onSeek: (Long) -> Unit,
    onLongClick: (() -> Unit)? = null,
    lyricsStyle: LyricsStyle = LyricsStyle.WAVE,
    themeSpec: LyricsThemeSpec = remember(lyricsStyle) { lyricsStyle.toThemeSpec() },
) {
    // Lit = the focused row, or a duet row still being sung while the other
    // voice has already started. Flips only at those moments, so the row
    // recomposes twice per line instead of on every progress tick.
    val positionState by rememberUpdatedState(currentPositionMs)
    val lit by remember(group, index) {
        derivedStateOf {
            activeState.value == index || (
                group.endKnown && positionState().let { it >= group.startMs && it < group.endMs }
                )
        }
    }
    val centered = LocalLyricsAlignment.current.centered
    val side = if (centered) LyricSide.Center else if (!isStaged) LyricSide.Start else when (group.role) {
        VocalRole.DUET_RIGHT -> LyricSide.End
        VocalRole.UNISON_CENTER -> LyricSide.Center
        else -> LyricSide.Start
    }
    val horizontal = when (side) {
        LyricSide.Start -> Alignment.Start
        LyricSide.End -> Alignment.End
        LyricSide.Center -> Alignment.CenterHorizontally
    }
    val widthFraction = when {
        !isStaged || centered -> 1f
        side == LyricSide.Center -> LYRIC_UNISON_WIDTH
        else -> LYRIC_DUET_WIDTH
    }
    // A solo song keeps each row in its own script direction; a staged duet
    // pins rows to absolute sides so a mixed-script row stays on its singer's
    // side.
    val textAlign = when {
        side == LyricSide.Center -> TextAlign.Center
        !isStaged -> TextAlign.Start
        (side == LyricSide.Start) != isOverallRtl -> TextAlign.Left
        else -> TextAlign.Right
    }
    val leadRtl = group.lead?.isRtl ?: group.backgrounds.firstOrNull()?.isRtl ?: isOverallRtl
    val pivotX = when (side) {
        LyricSide.Center -> 0.5f
        LyricSide.Start -> if ((if (isStaged) isOverallRtl else leadRtl)) 1f else 0f
        LyricSide.End -> if (isOverallRtl) 0f else 1f
    }
    val overlapState = remember(group, overlapsNext, overlapEndMs) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (overlapsNext && positionState() >= group.startMs) {
                val remaining = ((overlapEndMs - positionState()) / 160f).coerceIn(0f, 1f)
                remaining * remaining * (3f - 2f * remaining)
            } else 0f
        }
    }
    val activationState = remember(index, focus, overlapState) {
        derivedStateOf(structuralEqualityPolicy()) {
            maxOf(1f - kotlin.math.abs(index - focus()).coerceIn(0f, 1f), overlapState.value)
        }
    }
    val activation: () -> Float = remember(activationState) { { activationState.value } }
    val rowTheme = themeSpec.takeUnless { lyricsStyle == LyricsStyle.WAVE }
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (group.stanzaGapAfter) LYRIC_STANZA_GAP else LYRIC_LINE_GAP)
            .graphicsLayer {
                val currentFocus = focus()
                val overlap = overlapState.value
                val rowAlpha = run {
                    lyricRowTransitionValue(index, currentFocus) { relative ->
                        when {
                            relative == 0 -> themeSpec.activeLineAlpha
                            relative < 0 -> themeSpec.previousLineAlpha
                            else -> themeSpec.futureAlphaFalloff.getOrElse(relative - 1) {
                                themeSpec.futureAlphaFalloff.lastOrNull() ?: themeSpec.futureLineAlpha
                            }
                        }
                    }
                }
                val scale = run {
                    lyricRowTransitionValue(index, currentFocus) { relative ->
                        if (relative == 0) themeSpec.activeLineScale else {
                            themeSpec.inactiveScaleFalloff.getOrElse(kotlin.math.abs(relative) - 1) {
                                themeSpec.inactiveScaleFalloff.lastOrNull() ?: 1f
                            }
                        }
                    }
                }
                val browseReveal = waveBrowsingReveal?.value ?: if (browsing.value) 1f else 0f
                val blur = lyricRowTransitionValue(index, currentFocus) { relative ->
                    when {
                        relative < 0 && themeSpec.blurPreviousLines -> themeSpec.blurRadiusPx
                        relative > 0 && themeSpec.blurFutureLines ->
                            themeSpec.futureBlurFalloffPx.getOrElse(relative - 1) {
                                themeSpec.futureBlurFalloffPx.lastOrNull() ?: themeSpec.blurRadiusPx
                            }
                        else -> 0f
                    }
                } * (1f - browseReveal)
                val effectiveAlpha = rowAlpha + (themeSpec.activeLineAlpha - rowAlpha) * overlap
                alpha = effectiveAlpha + (maxOf(effectiveAlpha, 0.72f) - effectiveAlpha) * browseReveal
                val effectiveBlur = blur * (1f - overlap)
                alpha *= blurCache.fallbackAlpha(effectiveBlur)
                renderEffect = blurCache.effect(effectiveBlur)
                val effectiveScale = scale + (themeSpec.activeLineScale - scale) * overlap
                scaleX = effectiveScale
                scaleY = effectiveScale
                transformOrigin = TransformOrigin(pivotX, 0.5f)
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onSeek(group.seekMs) },
                onLongClick = onLongClick?.let { callback ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        callback()
                    }
                },
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = horizontal,
    ) {
        group.lead?.let { vocal ->
            KaraokeVocal(
                vocal = vocal,
                lit = lit,
                activation = activation,
                currentPositionMs = currentPositionMs,
                style = normalStyle,
                textAlign = textAlign,
                emphasis = 1f,
                glow = true,
                modifier = Modifier.fillMaxWidth(widthFraction),
                themeSpec = rowTheme,
                completionMs = waveEndMs.firstOrNull(),
            )
        }
        group.backgrounds.forEachIndexed { i, vocal ->
            KaraokeVocal(
                vocal = vocal,
                lit = lit,
                activation = activation,
                currentPositionMs = currentPositionMs,
                style = accompanimentStyle,
                textAlign = textAlign,
                emphasis = LYRIC_BACKING_EMPHASIS,
                glow = false,
                modifier = Modifier
                    .fillMaxWidth(widthFraction)
                    .padding(top = if (group.lead != null || i > 0) LYRIC_BACKING_SHIFT else 0.dp),
                themeSpec = rowTheme,
                completionMs = waveEndMs.getOrNull(i + 1),
            )
        }
        if ((!subLine.isNullOrBlank() || !secondarySubLine.isNullOrBlank()) && subLineStyle != null) {
            Column(Modifier.fillMaxWidth(widthFraction)) {
                if (!subLine.isNullOrBlank()) {
                    LyricSubLine(
                        text = subLine,
                        style = subLineStyle,
                        isActive = lit,
                        activation = activation,
                        reveal = subReveal,
                        textAlign = textAlign,
                        themeSpec = rowTheme,
                        parentStyle = normalStyle,
                        units = subLineUnits,
                        endMs = group.endMs.takeIf { group.endKnown },
                        currentPositionMs = currentPositionMs,
                    )
                }
                if (!secondarySubLine.isNullOrBlank()) {
                    LyricSubLine(
                        text = secondarySubLine,
                        style = subLineStyle,
                        isActive = lit,
                        activation = activation,
                        reveal = secondarySubReveal,
                        textAlign = textAlign,
                        themeSpec = rowTheme,
                        parentStyle = normalStyle,
                        compactProgress = if (!subLine.isNullOrBlank()) subReveal else { { 0f } },
                    )
                }
            }
        }
    }
}

/**
 * Instrumental break: three dots that fill one after another across the
 * break, breathe while waiting and fade out right as the next line arrives.

 * Keep its slot measured while the dots fade so the next line's anchor does not move.
 */
@Composable
internal fun LyricInterludeRow(
    item: LyricInterlude,
    index: Int,
    activeState: androidx.compose.runtime.State<Int>,
    focus: () -> Float,
    blurCache: LyricsRowBlurCache,
    isOverallRtl: Boolean,
    currentPositionMs: () -> Long,
    isPlaying: Boolean,
    lyricsStyle: LyricsStyle = LyricsStyle.WAVE,
    themeSpec: LyricsThemeSpec = remember(lyricsStyle) { lyricsStyle.toThemeSpec() },
    onSeek: ((Long) -> Unit)? = null,
    browsing: androidx.compose.runtime.State<Boolean>? = null,
) {
    val playerForeground = LocalPlayerForeground.current
    if (lyricsStyle == LyricsStyle.WAVE) {
        val reveal = remember(index, focus) {
            derivedStateOf(structuralEqualityPolicy()) {
                1f - kotlin.math.abs(index - focus()).coerceIn(0f, 1f)
            }
        }
        val side = if (LocalLyricsAlignment.current.centered) LyricSide.Center else when (item.role) {
            VocalRole.DUET_RIGHT -> LyricSide.End
            VocalRole.UNISON_CENTER -> LyricSide.Center
            else -> LyricSide.Start
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LYRIC_INTERLUDE_HEIGHT)
                    .drawBehind {
                        val open = reveal.value
                        if (open <= 0.01f) return@drawBehind
                        val pos = currentPositionMs()
                        val span = (item.endMs - item.startMs).coerceAtLeast(1L).toFloat()
                        val progress = ((pos - item.startMs) / span).coerceIn(0f, 1f)
                        val seconds = pos / 1000.0
                        val breathe = 1f + 0.07f * kotlin.math.sin(seconds * 2.0 * Math.PI / 1.8).toFloat()
                        val radius = 4.5.dp.toPx()
                        val step = 17.dp.toPx()
                        val inset = 6.dp.toPx() + radius
                        val firstX = when (side) {
                            LyricSide.Center -> size.width / 2f - step
                            LyricSide.Start -> if (isOverallRtl) size.width - inset - 2 * step else inset
                            LyricSide.End -> if (isOverallRtl) inset else size.width - inset - 2 * step
                        }
                        val cy = size.height / 2f - 4.dp.toPx()
                        for (i in 0 until 3) {
                            // Fill in reading order.
                            val order = if (isOverallRtl) 2 - i else i
                            val f = (progress * 3f - order).coerceIn(0f, 1f)
                            val e = f * f * (3f - 2f * f)
                            val scale = (0.78f + 0.34f * e) * breathe * open
                            val alpha = ((0.30f + 0.70f * e) * open).coerceIn(0f, 1f)
                            drawCircle(
                                color = playerForeground.copy(alpha = alpha),
                                radius = radius * scale,
                                center = Offset(firstX + step * i, cy),
                            )
                        }
                    },
            )
        }
    } else {
        val active by remember(index) { derivedStateOf { activeState.value == index } }
        val centered = LocalLyricsAlignment.current.centered
        val side = if (centered) LyricSide.Center else when (item.role) {
            VocalRole.DUET_RIGHT -> LyricSide.End
            VocalRole.UNISON_CENTER -> LyricSide.Center
            else -> LyricSide.Start
        }
        val boxAlignment = when (side) {
            LyricSide.Center -> Alignment.Center
            LyricSide.Start -> Alignment.CenterStart
            LyricSide.End -> Alignment.CenterEnd
        }

        val inactiveAlpha = if (themeSpec.previousLineAlpha < 0.1f) 0.3f else themeSpec.previousLineAlpha
        val noteColor = themeSpec.themeAccentColor ?: playerForeground

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .graphicsLayer {
                    val currentFocus = focus()
                    val blur = if (browsing?.value == true) 0f else {
                        lyricRowTransitionValue(index, currentFocus) { relative ->
                            when (val distance = kotlin.math.abs(relative)) {
                                0 -> 0f
                                else -> (0.5f + distance * 1.5f).coerceAtMost(9.5f)
                            }
                        }
                    }
                    val scale = lyricRowTransitionValue(index, currentFocus) { if (it == 0) 1f else 0.95f }
                    scaleX = scale
                    scaleY = scale
                    alpha = lyricRowTransitionValue(index, currentFocus) { relative ->
                        when (kotlin.math.abs(relative)) {
                            0 -> 1f
                            1 -> 0.52f
                            2 -> 0.30f
                            3 -> 0.18f
                            else -> themeSpec.previousLineAlpha
                        }
                    } * blurCache.fallbackAlpha(blur)
                    renderEffect = blurCache.effect(blur)
                }
                .then(
                    if (onSeek != null && item.startMs >= 0) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSeek(item.startMs) }
                    } else Modifier
                ),
            contentAlignment = boxAlignment,
        ) {
            InstrumentalBreakItem(
                durationMs = (item.endMs - item.startMs).coerceAtLeast(0L),
                currentPositionMs = currentPositionMs,
                startTimeMs = item.startMs,
                textColor = noteColor,
                inactiveAlpha = inactiveAlpha,
                drawOutline = themeSpec.loaderDrawOutline,
                useBreathingPulse = themeSpec.loaderUseBreathingPulse,
                isActive = active,
                isPlaying = isPlaying,
            )
        }
    }
}

/**
 * Song intro: the signature card holds the pre-lyrics zone until the first
 * line, then folds away like the break dots so the line lands on a clear
 * stage. It only opens while enough intro is left to read it.
 */
@Composable
internal fun LyricIntroRow(
    item: LyricIntro,
    index: Int,
    activeState: androidx.compose.runtime.State<Int>,
    currentPositionMs: () -> Long,
) {
    val active by remember(index) { derivedStateOf { activeState.value == index } }
    // Decided in the first composition, not in an effect: the card has to be
    // there on the first frame to catch the loading card's shared glide.
    var shown by remember { mutableStateOf(active && shouldShowSignatureIntro(item.endMs, currentPositionMs())) }
    LaunchedEffect(active) {
        if (!active) {
            shown = false
            return@LaunchedEffect
        }
        // Opens on entering the intro or on a seek back into it, but never
        // reopens in its last moments.
        snapshotFlow { shouldShowSignatureIntro(item.endMs, currentPositionMs()) }
            .collect { if (it) shown = true }
    }
    val reveal = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(shown) {
        reveal.animateTo(
            targetValue = if (shown) 1f else 0f,
            animationSpec = if (shown) {
                tween(LYRIC_INTRO_OPEN_MS, easing = LYRIC_EASE)
            } else {
                tween(LYRIC_INTRO_CLOSE_MS, easing = FastOutSlowInEasing)
            },
        )
    }
    val composed by remember { derivedStateOf { shown || reveal.value > 0f } }
    // Once shown, the row keeps its height after the card fades: collapsing it
    // while the follow scroll runs pulled the first line up to the very top
    // instead of the usual focus anchor.
    val heldHeight = remember { intArrayOf(0) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                heldHeight[0] = maxOf(heldHeight[0], placeable.height)
                layout(placeable.width, heldHeight[0]) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val r = reveal.value
                alpha = r * r
                scaleX = 0.94f + 0.06f * r
                scaleY = scaleX
                translationY = -(1f - r) * 16.dp.toPx()
                transformOrigin = TransformOrigin(0.5f, 0f)
            },
    ) {
        // Padding rides with the card, so a skipped intro takes no room at all.
        if (composed) LyricsSignatureCard(mode = SignatureMode.Intro, modifier = Modifier.padding(bottom = 28.dp))
    }
}

private const val LYRIC_INTRO_OPEN_MS = 520
private const val LYRIC_INTRO_CLOSE_MS = 420

/**
 * Translated or romanized copy of a line, drawn underneath it. Height grows
 * from zero with the panel's shared reveal so the list reflows softly as
 * sub-lines arrive, while the text itself rides a slightly shorter tuck and

 * an alpha ramp (alpha = reveal², so the tail of the motion is a fade rather
 * than a bare height snap). Reads [reveal] per frame in layout and draw
 * phases; the panel animates one value for the whole list.
 */
@Composable
internal fun LyricSubLine(
    text: String,
    style: TextStyle,
    isActive: Boolean,
    reveal: () -> Float,
    textAlign: TextAlign = TextAlign.Start,
    themeSpec: LyricsThemeSpec? = null,
    parentStyle: TextStyle? = null,
    activation: () -> Float = { if (isActive) 1f else 0f },
    compactProgress: () -> Float = { 0f },
    units: List<LyricSyllable> = emptyList(),
    endMs: Long? = null,
    currentPositionMs: () -> Long = { 0L },
) {
    val playerForeground = LocalPlayerForeground.current
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val pivotX = when (textAlign) {
        TextAlign.Center -> 0.5f
        TextAlign.Right -> 1f
        TextAlign.Left -> 0f
        TextAlign.End -> if (isRtl) 0f else 1f
        else -> if (isRtl) 1f else 0f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val scale = 1f - 0.12f * compactProgress().coerceIn(0f, 1f)
                val height = (placeable.height * reveal() * scale).roundToInt().coerceIn(0, placeable.height)
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
    ) {
        val inactiveAlpha = themeSpec?.romanizedTextAlpha ?: 0.45f
        val activeAlpha = if (themeSpec != null && themeSpec.romanizedTextAlpha <= 0.25f) {
            themeSpec.romanizedTextAlpha
        } else 0.82f
        val baseStyle = if (themeSpec?.romanizedFontStyle != null) {
            style.copy(fontStyle = themeSpec.romanizedFontStyle)
        } else style
        val resolvedStyle = when {
            themeSpec?.subLineScaleMultiplier != null && parentStyle?.fontSize?.isSpecified == true -> {
                val size = parentStyle.fontSize * themeSpec.subLineScaleMultiplier
                baseStyle.copy(
                    fontSize = size,
                    lineHeight = size * themeSpec.lineHeightMultiplier,
                )
            }
            themeSpec?.smallerTranslatedSize == true && style.fontSize.isSpecified -> {
                baseStyle.copy(fontSize = style.fontSize * 0.9f)
            }
            else -> baseStyle
        }
        val sweep = remember(text, units, endMs) {
            if (units.isEmpty()) null else LyricWordSweep(text, units, endMs)
        }
        if (sweep != null && sweep.hasTiming) {
            LyricWordSweepText(
                text = text,
                sweep = sweep,
                style = resolvedStyle,
                color = playerForeground,
                inactiveAlpha = inactiveAlpha,
                activeAlpha = activeAlpha,
                activation = activation,
                currentPositionMs = currentPositionMs,
                textAlign = textAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .graphicsLayer {
                        val open = reveal()
                        val scale = 1f - 0.12f * compactProgress().coerceIn(0f, 1f)
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(pivotX, 0f)
                        alpha = open * open
                        translationY = -size.height * scale * (1f - open) * 0.5f
                    },
            )
        } else {
            Text(
                text = text,
                style = resolvedStyle,
                color = playerForeground,
                textAlign = textAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .graphicsLayer {
                        val open = reveal()
                        val scale = 1f - 0.12f * compactProgress().coerceIn(0f, 1f)
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(pivotX, 0f)
                        alpha = open * open * (inactiveAlpha + (activeAlpha - inactiveAlpha) * activation())
                        translationY = -size.height * scale * (1f - open) * 0.5f
                    },
            )
        }
    }
}
