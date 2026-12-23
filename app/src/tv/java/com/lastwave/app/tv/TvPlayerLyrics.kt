package com.lastwave.app.tv

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.player.LyricsThemeSpec
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerLyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.lyricsshare.LyricsSnapshot
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import com.lastwave.app.ui.player.toThemeSpec
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun TvPlayerLyrics(viewModel: PlayerViewModel, ui: PlayerLyricsUiState) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val view = LocalView.current
    val awake = settings.keepLyricsScreenAwake
    DisposableEffect(view, awake) {
        view.keepScreenOn = awake
        onDispose { view.keepScreenOn = false }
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

/** The sung line stays near the top third. Moving through the lines stops that until the focus leaves. */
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
    onSeek: (Long) -> Unit,
) {
    val lines = remember(lyrics) {
        lyrics.lines.ifEmpty { lyrics.plainLyrics.orEmpty().lineSequence().map { LyricLine(0L, text = it) }.toList() }
    }
    val activeFlow = remember(lines, offsetMs, lyrics.isSynced) {
        progress.map { if (lyrics.isSynced) activeLineIndex(lines, it.positionMs + offsetMs) else -1 }.distinctUntilChanged()
    }
    val active by activeFlow.collectAsStateWithLifecycle(initialValue = -1)
    var browsing by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(active, browsing, lines) {
        if (!browsing && active in lines.indices) list.animateScrollToItem(active, -list.layoutInfo.viewportSize.height / 3)
    }
    LazyColumn(
        Modifier.fillMaxSize().onFocusChanged { browsing = it.hasFocus }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
        state = list,
        contentPadding = PaddingValues(vertical = 40.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
            TvLyricLine(
                line = line,
                active = index == active || !lyrics.isSynced,
                synced = lyrics.isSynced,
                progress = progress,
                offsetMs = offsetMs,
                fontScale = fontScale,
                centered = centered,
                subLine = subLines?.getOrNull(index),
                secondarySubLine = secondarySubLines?.getOrNull(index),
                theme = theme,
                onSeek = onSeek,
            )
        }
    }
}

@Composable
internal fun TvLyricsOptions(viewModel: PlayerViewModel, ui: PlayerLyricsUiState, onDismiss: () -> Unit) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    val track = viewModel.chromeState.collectAsStateWithLifecycle().value.current
    var sources by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<LyricsSnapshot?>(null) }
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
        if (lyrics !is LyricsUiState.Success) item { TvButton("Search again", viewModel::retryLyrics, Modifier.fillMaxWidth()) }
        val sharingTrack = track
        if (sharingTrack != null && lyrics is LyricsUiState.Success) item {
            TvButton("Share lyrics", {
                val lines = (lyrics as? LyricsUiState.Success)?.lines.orEmpty()
                share = buildLyricsSnapshot(lyrics, TrackInfo(sharingTrack.title, sharingTrack.artist, sharingTrack.artworkUrl), activeLineIndex(lines, viewModel.progressState.value.positionMs + offset))
            }, Modifier.fillMaxWidth())
        }
        LyricsStyle.entries.forEach { style -> item {
            TvButton("Lyrics style: ${style.displayName}", { viewModel.setLyricsStyle(style) }, Modifier.fillMaxWidth(), selected = style == settings.lyricsStyle)
        } }
        item { TvButton("Try another source", { viewModel.tryAnotherLyricsSource(); onDismiss() }, Modifier.fillMaxWidth()) }
        item { TvButton("Choose provider", { sources = true; viewModel.probeLyricsProviders() }, Modifier.fillMaxWidth()) }
        item { TvButton(if (ui.displayMode.showsRomanization) "Original script" else "Romanize", { ui.toggle(LyricsDisplayMode.Romanized) }, Modifier.fillMaxWidth()) }
        item { TvButton(if (ui.displayMode.showsTranslation) "Original language" else "Translate", { ui.toggle(LyricsDisplayMode.Translated) }, Modifier.fillMaxWidth()) }
        item { Text("Timing offset: $offset ms", style = MaterialTheme.typography.titleMedium) }
        item { TvButton("Lyrics 100 ms earlier", { viewModel.setLyricsOffsetMs(offset + 100L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Lyrics 100 ms later", { viewModel.setLyricsOffsetMs(offset - 100L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Reset timing", { viewModel.setLyricsOffsetMs(0L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Larger lyrics", { viewModel.setLyricsFontScale(settings.lyricsFontScale + 0.1f) }, Modifier.fillMaxWidth()) }
        item { TvButton("Smaller lyrics", { viewModel.setLyricsFontScale(settings.lyricsFontScale - 0.1f) }, Modifier.fillMaxWidth()) }
        item { TvButton(if (settings.lyricsCentered) "Singer alignment" else "Center lyrics", { viewModel.setLyricsCentered(!settings.lyricsCentered) }, Modifier.fillMaxWidth()) }
    }
    share?.let { TvPlayerShareLyricsDialog(it, { share = null }) }
    if (sources) TvPlayerDialog("Lyrics provider", { sources = false }) {
        items(LyricsProvider.entries, key = { it.id }) { provider ->
            TvButton("${provider.title}${providerStatuses[provider]?.label?.let { " · $it" }.orEmpty()}", {
                viewModel.selectLyricsProvider(provider)
                sources = false
                onDismiss()
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TvLyricLine(
    line: LyricLine,
    active: Boolean,
    synced: Boolean,
    progress: StateFlow<PlaybackProgressState>,
    offsetMs: Long,
    fontScale: Float,
    centered: Boolean,
    subLine: String?,
    secondarySubLine: String?,
    theme: LyricsThemeSpec,
    onSeek: (Long) -> Unit,
) {
    val color = MaterialTheme.colorScheme
    val alignment = when {
        centered || line.role == VocalRole.UNISON_CENTER -> TextAlign.Center
        line.role == VocalRole.DUET_RIGHT -> TextAlign.End
        else -> TextAlign.Start
    }
    val base = MaterialTheme.typography.headlineSmall
    val style = base.copy(
        fontSize = base.fontSize * (fontScale * theme.fontSizeMultiplier * 1.12f),
        lineHeight = base.fontSize * (fontScale * theme.fontSizeMultiplier * 1.45f),
        fontFamily = theme.fontFamily ?: base.fontFamily,
        fontWeight = if (active) theme.activeFontWeight else theme.inactiveFontWeight,
        textAlign = alignment,
    )
    TvAction(
        "${line.timeMs}:${line.text}", { if (synced) onSeek((line.timeMs - offsetMs).coerceAtLeast(0L)) },
        Modifier.fillMaxWidth().semantics { contentDescription = if (synced) "Seek to lyric: ${line.text}" else line.text },
        focusScale = 1f, color = Color.Transparent, focusedColor = color.onSurface.copy(alpha = 0.12f),
        focusedContentColor = color.onSurface,
    ) { focused ->
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).graphicsLayer { alpha = if (active || focused) 1f else 0.42f },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (active && line.hasSyllables) TvWordSyncedLine(line, progress, offsetMs, style)
            else Text(line.text, Modifier.fillMaxWidth(), style = style)
            if (!subLine.isNullOrBlank()) Text(subLine, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = alignment)
            if (!secondarySubLine.isNullOrBlank()) Text(secondarySubLine, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, textAlign = alignment)
        }
    }
}

@Composable
private fun TvWordSyncedLine(line: LyricLine, progress: StateFlow<PlaybackProgressState>, offsetMs: Long, style: TextStyle) {
    val positionFlow = remember(progress) { progress.map { it.positionMs / 100L * 100L }.distinctUntilChanged() }
    val position by positionFlow.collectAsStateWithLifecycle(initialValue = progress.value.positionMs)
    val color = MaterialTheme.colorScheme
    val text = buildAnnotatedString {
        line.syllables.forEachIndexed { index, syllable ->
            if (index > 0 && !syllable.appendToPrevious) append(' ')
            withStyle(SpanStyle(color = color.onSurface.copy(alpha = if (position + offsetMs >= syllable.timeMs) 1f else 0.45f))) {
                append(syllable.text)
            }
        }
    }
    Text(text, Modifier.fillMaxWidth(), style = style)
}
