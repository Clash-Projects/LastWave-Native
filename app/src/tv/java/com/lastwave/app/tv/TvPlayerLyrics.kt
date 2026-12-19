package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.player.LyricsThemeSpec
import com.lastwave.app.ui.player.toThemeSpec
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import com.lastwave.app.ui.player.lyricsshare.LyricsSnapshot
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvPlayerLyrics(viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val trackFlow = remember(viewModel) { viewModel.chromeState.map { it.current }.distinctUntilChanged() }
    val track by trackFlow.collectAsStateWithLifecycle(initialValue = viewModel.chromeState.value.current)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    val trackKey = track?.let { it.videoId ?: it.playbackUrl ?: "${it.artist}|${it.title}" }.orEmpty()
    val ui = rememberPlayerLyricsUiState(trackKey, lyrics, settings.translationLanguage, settings.lyricsFontScale)
    var options by remember { mutableStateOf(false) }
    var sources by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<LyricsSnapshot?>(null) }
    val theme = remember(settings.lyricsStyle) { settings.lyricsStyle.toThemeSpec() }
    var follow by rememberSaveable(trackKey) { mutableStateOf(true) }
    val list = rememberLazyListState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton("Lyrics options", { options = true })
            TvButton(if (follow) "Following lyrics" else "Follow current line", { follow = true })
            (lyrics as? LyricsUiState.Success)?.source?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
        when (val target = lyrics) {
            LyricsUiState.Idle -> TvMessage("Play a song to see its lyrics.")
            LyricsUiState.Loading -> TvMessage("Finding lyrics…")
            LyricsUiState.Empty -> TvMessage("No lyrics found.", viewModel::retryLyrics)
            is LyricsUiState.Error -> TvMessage(target.message, viewModel::retryLyrics)
            is LyricsUiState.Success -> {
                if (target.isInstrumental) {
                    TvMessage("Instrumental", viewModel::retryLyrics)
                } else {
                    val lines = remember(target) {
                        target.lines.ifEmpty {
                            target.plainLyrics.orEmpty().lineSequence().map { LyricLine(0L, text = it) }.toList()
                        }
                    }
                    val activeFlow = remember(lines, offset, target.isSynced) {
                        viewModel.progressState.map {
                            if (target.isSynced) activeLineIndex(lines, it.positionMs + offset) else -1
                        }.distinctUntilChanged()
                    }
                    val active by activeFlow.collectAsStateWithLifecycle(initialValue = -1)
                    LaunchedEffect(active, follow, lines) {
                        if (follow && active in lines.indices && !list.isScrollInProgress) {
                            list.animateScrollToItem((active - 1).coerceAtLeast(0))
                        }
                    }
                    LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                            TvLyricLine(
                                line = line,
                                active = index == active,
                                synced = target.isSynced,
                                player = viewModel.player,
                                offsetMs = offset,
                                fontScale = settings.lyricsFontScale,
                                centered = settings.lyricsCentered,
                                subLine = ui.subLines?.getOrNull(index),
                                secondarySubLine = ui.secondarySubLines?.getOrNull(index),
                                theme = theme,
                                onFocus = { follow = false },
                            )
                        }
                    }
                }
            }
        }
    }
    if (options) TvPlayerDialog("Lyrics options", { options = false }) {
        val sharingTrack = track
        if (sharingTrack != null && lyrics is LyricsUiState.Success) item {
            TvButton("Share lyrics", {
                val lines = (lyrics as? LyricsUiState.Success)?.lines.orEmpty()
                share = buildLyricsSnapshot(lyrics, TrackInfo(sharingTrack.title, sharingTrack.artist, sharingTrack.artworkUrl), activeLineIndex(lines, viewModel.progressState.value.positionMs + offset))
            }, Modifier.fillMaxWidth())
        }
        LyricsStyle.entries.forEach { style -> item {
            TvButton("Lyrics style: ${style.displayName}", { viewModel.setLyricsStyle(style) }, Modifier.fillMaxWidth())
        } }
        item { TvButton("Try another source", { viewModel.tryAnotherLyricsSource(); options = false }, Modifier.fillMaxWidth()) }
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
                options = false
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TvLyricLine(
    line: LyricLine,
    active: Boolean,
    synced: Boolean,
    player: MusicPlayer,
    offsetMs: Long,
    fontScale: Float,
    centered: Boolean,
    subLine: String?,
    secondarySubLine: String? = null,
    theme: LyricsThemeSpec,
    onFocus: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme
    val alignment = when {
        centered || line.role == VocalRole.UNISON_CENTER -> TextAlign.Center
        line.role == VocalRole.DUET_RIGHT -> TextAlign.End
        else -> TextAlign.Start
    }
    Surface(
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable { if (synced) player.seekTo((line.timeMs - offsetMs).coerceAtLeast(0L)) }
            .semantics { contentDescription = if (synced) "Seek to lyric: ${line.text}" else line.text },
        shape = RoundedCornerShape(16.dp),
        color = if (focused) color.primaryContainer else Color.Transparent,
        border = if (focused) BorderStroke(2.dp, color.primary) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val style = MaterialTheme.typography.headlineSmall.let {
                it.copy(fontSize = it.fontSize * (fontScale * theme.fontSizeMultiplier), fontFamily = theme.fontFamily ?: it.fontFamily,
                    fontWeight = if (active) theme.activeFontWeight else theme.inactiveFontWeight)
            }
            if (active && line.hasSyllables) {
                TvWordSyncedLine(line, player, offsetMs, alignment, fontScale, theme)
            } else {
                Text(line.text, modifier = Modifier.fillMaxWidth(), style = style, textAlign = alignment,
                    color = if (active) color.primary else color.onSurface)
            }
            if (!subLine.isNullOrBlank()) Text(subLine, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = alignment)
            if (!secondarySubLine.isNullOrBlank()) {
                Text(
                    secondarySubLine,
                    Modifier.fillMaxWidth(),
                    style = if (!subLine.isNullOrBlank()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                    textAlign = alignment,
                )
            }
        }
    }
}

@Composable
private fun TvWordSyncedLine(line: LyricLine, player: MusicPlayer, offsetMs: Long, alignment: TextAlign, fontScale: Float, theme: LyricsThemeSpec) {
    val positionFlow = remember(player) { player.progressState.map { it.positionMs / 100L * 100L }.distinctUntilChanged() }
    val position by positionFlow.collectAsStateWithLifecycle(initialValue = player.progressState.value.positionMs)
    val color = MaterialTheme.colorScheme
    val text = buildAnnotatedString {
        line.syllables.forEachIndexed { index, syllable ->
            if (index > 0 && !syllable.appendToPrevious) append(' ')
            withStyle(SpanStyle(color = if (position + offsetMs >= syllable.timeMs) color.primary else color.onSurfaceVariant)) {
                append(syllable.text)
            }
        }
    }
    Text(text, Modifier.fillMaxWidth(), textAlign = alignment,
        style = MaterialTheme.typography.headlineSmall.let {
            it.copy(fontSize = it.fontSize * (fontScale * theme.fontSizeMultiplier), fontWeight = theme.activeFontWeight, fontFamily = theme.fontFamily ?: it.fontFamily)
        })
}
