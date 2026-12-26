package com.lastwave.app.ui.skin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.RomanizedSyllables
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinLyrics
import com.lastwave.app.data.skin.SkinSound
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricWordSweep
import com.lastwave.app.ui.player.LyricWordSweepText
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.rememberLyricsPosition
import com.lastwave.app.ui.player.rememberPlayerWindowActive
import kotlinx.coroutines.flow.StateFlow

/**
 * The lyrics page of a skin that asks for it as plain text: every line a row of a
 * text file, the sung line at the prompt. Tapping a synced line seeks to it.
 */
@Composable
internal fun SkinTerminalLyrics(
    skin: Skin,
    spec: SkinLyrics,
    lyrics: SkinLyricsSource,
    progressState: StateFlow<PlaybackProgressState>,
    state: MusicPlayerState,
    player: MusicPlayer,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val lyricsState = lyrics.state
    val tools = state.current?.let { rememberSkinLyricsTools(skin, SkinSubLine.NONE, lyrics, it, progressState) }
    val colors = MaterialTheme.colorScheme
    SkinBarIcons(colors.onBackground)
    val family = rememberSkinFont(skin, skin.theme.font) ?: FontFamily.Monospace
    val text = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 22.sp, color = colors.onBackground)
    val scale = tools?.ui?.fontScale ?: lyrics.fontScale
    val lineText = text.copy(fontSize = text.fontSize * scale, lineHeight = text.lineHeight * scale)
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(spec.header, style = text.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(vertical = 12.dp))
            TerminalButton("[x]", stringResource(R.string.skin_cd_collapse), text, onClose)
        }
        HorizontalDivider(color = colors.outline)
        Column(Modifier.weight(1f).lyricsOptionsOnHold(tools)) {
            when (lyricsState) {
                is LyricsUiState.Success -> when {
                    lyricsState.isInstrumental -> TerminalNote(stringResource(R.string.skin_term_instrumental), spec, text)
                    lyricsState.lines.isNotEmpty() -> TerminalLines(
                        lines = lyricsState.lines,
                        synced = lyricsState.isSynced,
                        spec = spec,
                        text = lineText,
                        progressState = progressState,
                        lyricsOffsetMs = lyrics.offsetMs,
                        romanized = tools?.ui?.subLines,
                        translated = tools?.ui?.secondarySubLines,
                        active = state.isPlaying && !state.isBuffering && rememberPlayerWindowActive(),
                        speed = state.speed,
                        // The inverse of the highlight's shift: the player wants audio time.
                        onSeek = { player.seekTo((it - lyrics.offsetMs).coerceAtLeast(0L)) },
                    )
                    else -> TerminalPlain(lyricsState.plainLyrics.orEmpty(), lineText)
                }
                LyricsUiState.Loading, LyricsUiState.Idle -> TerminalNote(stringResource(R.string.skin_term_loading), spec, text)
                else -> TerminalNote(stringResource(R.string.skin_term_none), spec, text)
            }
        }
        if (tools != null && spec.tools) {
            HorizontalDivider(color = colors.outline)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (tools.ui.lines != null) {
                    TerminalSwitch("tr", stringResource(R.string.ly_translate_cd), tools.ui.displayMode.showsTranslation, text) {
                        tools.toggle(LyricsDisplayMode.Translated)
                    }
                    TerminalSwitch("abc", stringResource(R.string.ly_romanize_cd), tools.ui.displayMode.showsRomanization, text) {
                        tools.toggle(LyricsDisplayMode.Romanized)
                    }
                }
                if (lyrics.shareable) {
                    TerminalButton("[share]", stringResource(R.string.lyshare_title), text) { tools.open = SkinLyricsDialog.SHARE }
                }
                TerminalButton("[...]", stringResource(R.string.player_lyrics_options), text) { tools.open = SkinLyricsDialog.OPTIONS }
            }
        }
        if (spec.transport) {
            HorizontalDivider(color = colors.outline)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TerminalButton("[|<]", stringResource(R.string.desc_previous), text, player::previous)
                if (state.isPlaying) {
                    TerminalButton("[||]", stringResource(R.string.skin_cd_pause), text, player::togglePlayPause)
                } else {
                    TerminalButton("[>]", stringResource(R.string.skin_cd_play), text, player::togglePlayPause)
                }
                TerminalButton("[>|]", stringResource(R.string.desc_next), text, player::next)
            }
        }
    }
}

@Composable
private fun TerminalLines(
    lines: List<LyricLine>,
    synced: Boolean,
    spec: SkinLyrics,
    text: TextStyle,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
    romanized: List<String?>?,
    translated: List<String?>?,
    active: Boolean,
    speed: Float,
    onSeek: (Long) -> Unit,
) {
    val romanizedVisible = romanized?.any { !it.isNullOrBlank() } == true
    val position = rememberLyricsPosition(progressState, everyFrame = active && synced && romanizedVisible, speed)
    // Read only inside derivedStateOf, so the page recomposes when the line changes, not on every tick.
    val current by remember(lines, lyricsOffsetMs, synced, position) {
        derivedStateOf { if (synced) activeLineIndex(lines, position.longValue + lyricsOffsetMs) else -1 }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(current) {
        if (current >= 0) listState.animateScrollToItem((current - 3).coerceAtLeast(0))
    }
    val colors = MaterialTheme.colorScheme
    val blink = if (spec.cursor) rememberCursorBlink() else null
    val now: () -> Long = remember(position, lyricsOffsetMs) { { position.longValue + lyricsOffsetMs } }
    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 12.dp)) {
        itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
            val isCurrent = index == current
            val stamp = if (spec.timestamps && synced) "[${clock(line.timeMs)}] " else ""
            val lead = if (isCurrent) spec.prompt else " ".repeat(spec.prompt.length)
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (synced) Modifier.clickable(role = Role.Button) { onSeek(line.timeMs) } else Modifier)
                    .padding(vertical = 2.dp),
            ) {
                val style = when {
                    isCurrent -> text.copy(color = colors.primary, fontWeight = FontWeight.Bold)
                    current in 0 until index -> text.copy(color = colors.onSurfaceVariant)
                    else -> text.copy(color = colors.onSurfaceVariant.copy(alpha = 0.55f))
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(text = lead + stamp + line.text, style = style)
                    val prefix = " ".repeat(lead.length + stamp.length)
                    val romanizedText = romanized?.getOrNull(index)?.takeIf { it.isNotBlank() }
                    if (romanizedText != null) {
                        val units = remember(line, romanizedText) {
                            RomanizedSyllables.forLine(line, romanizedText)
                        }
                        TerminalSubLine(
                            prefix = prefix,
                            text = romanizedText,
                            units = units,
                            style = style,
                            isCurrent = isCurrent,
                            now = now,
                        )
                    }
                    val translatedText = translated?.getOrNull(index)?.takeIf { it.isNotBlank() }
                    if (translatedText != null) {
                        Text(prefix + translatedText, style = style.copy(fontWeight = FontWeight.Normal))
                    }
                }
                if (isCurrent && blink != null) {
                    Text("_", style = text.copy(color = colors.primary), modifier = Modifier.graphicsLayer { alpha = blink.value })
                }
            }
        }
    }
}

/**
 * A romanized line under the lyric it belongs to. The active line sweeps word
 * by word with the same timing the main lyrics use; other lines are plain.
 */
@Composable
private fun TerminalSubLine(
    prefix: String,
    text: String,
    units: List<LyricSyllable>,
    style: TextStyle,
    isCurrent: Boolean,
    now: () -> Long,
) {
    val subStyle = style.copy(fontWeight = FontWeight.Normal)
    val sweep = remember(text, units) {
        if (units.isEmpty()) null else LyricWordSweep(text, units)
    }
    if (!isCurrent || sweep == null || !sweep.hasTiming) {
        Text(prefix + text, style = subStyle)
        return
    }
    Row {
        if (prefix.isNotEmpty()) Text(prefix, style = subStyle)
        LyricWordSweepText(
            text = text,
            sweep = sweep,
            style = subStyle,
            color = subStyle.color,
            inactiveAlpha = 0.55f,
            activeAlpha = 1f,
            activation = { 1f },
            currentPositionMs = now,
        )
    }
}

@Composable
private fun TerminalPlain(lyrics: String, text: TextStyle) {
    LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
        itemsIndexed(lyrics.lines()) { _, line -> Text(line, style = text, modifier = Modifier.padding(vertical = 2.dp)) }
    }
}

@Composable
private fun TerminalNote(message: String, spec: SkinLyrics, text: TextStyle) {
    Text(spec.prompt + message, style = text.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
internal fun TerminalButton(label: String, description: String, text: TextStyle, onClick: () -> Unit) =
    TerminalKey(label, description, text, on = null, onClick)

@Composable
private fun TerminalSwitch(label: String, description: String, on: Boolean, text: TextStyle, onClick: () -> Unit) =
    TerminalKey(if (on) "[x] $label" else "[ ] $label", description, text, on, onClick)

@Composable
private fun TerminalKey(label: String, description: String, text: TextStyle, on: Boolean?, onClick: () -> Unit) {
    val sounds = LocalSkinSounds.current
    Text(
        text = label,
        style = text.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier
            .clickable(role = Role.Button, onClick = { sounds?.play(SkinSound.TAP); onClick() })
            .semantics {
                contentDescription = description
                if (on != null) selected = on
            }
            .padding(horizontal = 12.dp, vertical = 14.dp),
    )
}

/** On/off once a second, like a text cursor; read in a layer so nothing recomposes. */
@Composable
private fun rememberCursorBlink() = rememberInfiniteTransition(label = "cursor").animateFloat(
    initialValue = 1f,
    targetValue = 0f,
    animationSpec = infiniteRepeatable(tween(1000, easing = { if (it < 0.5f) 0f else 1f }), RepeatMode.Restart),
    label = "cursorBlink",
)

private fun clock(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d".format(s / 60, s % 60)
}
