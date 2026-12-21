package com.lastwave.app.ui.skin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsStage
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerLyricsUiState
import com.lastwave.app.ui.player.StagedVocal
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.buildLyricsStage
import com.lastwave.app.ui.player.lyricsshare.ShareLyricsDialog
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/** The song's lyrics as the app loaded them, with the user's own settings for them. */
@Immutable
internal data class SkinLyricsSource(
    val state: LyricsUiState,
    val offsetMs: Long,
    /** Language to translate into; blank follows the app. */
    val language: String,
)

/** The lines a skin draws, harmonies nested under their lead. */
internal class SkinLyricRows(val rows: List<LyricLineGroup>, val synced: Boolean) {
    val wordTimed = synced && rows.any { it.isWordSynced }
    private val stage = LyricsStage(rows, LongArray(rows.size) { rows[it].startMs }, isStaged = false)

    /** The line being sung, -1 before the first one and for lyrics without times. */
    fun at(positionMs: Long): Int = if (synced) stage.activeIndex(positionMs) else -1

    /** Inside a line with words, not in a gap between lines; a line without an end lasts until the next. */
    fun singing(positionMs: Long): Boolean =
        rows.getOrNull(at(positionMs))?.let { (!it.endKnown || positionMs < it.endMs) && it.main.text.isNotBlank() } == true

    /** What the lyric tokens of a text stand for at [positionMs]; [subLines] are the translated lines. */
    fun tokens(positionMs: Long, withWord: Boolean, subLines: List<String?>? = null): Map<String, String> {
        if (!synced) return BlankTokens
        val now = at(positionMs)
        fun text(index: Int) = rows.getOrNull(index)?.main?.text.orEmpty()
        return mapOf(
            "line" to text(now),
            "nextline" to text(now + 1),
            "prevline" to text(now - 1),
            "word" to if (withWord) rows.getOrNull(now)?.main?.wordAt(positionMs).orEmpty() else "",
            "translation" to rows.getOrNull(now)?.let { subLines?.getOrNull(it.subLineIndex) }.orEmpty(),
        )
    }
}

internal val LyricLineGroup.main: StagedVocal get() = lead ?: backgrounds.first()

/** The whole word at [positionMs]: syllables that continue it are joined. */
internal fun StagedVocal.wordAt(positionMs: Long): String {
    var first = units.indexOfLast { it.timeMs <= positionMs }
    if (first < 0) return ""
    var last = first
    while (first > 0 && units[first].appendToPrevious) first--
    while (last < units.lastIndex && units[last + 1].appendToPrevious) last++
    return parts.subList(first, last + 1).joinToString("").trim()
}

/** Null when there are no words to show. */
internal fun lyricRows(state: LyricsUiState): SkinLyricRows? {
    val lyrics = (state as? LyricsUiState.Success)?.takeIf { !it.isInstrumental } ?: return null
    val lines = lyrics.lines.ifEmpty { lyrics.plainLyrics.orEmpty().lines().map { LyricLine(timeMs = 0L, text = it) } }
    val rows = buildLyricsStage(lines).items.filterIsInstance<LyricLineGroup>()
    return if (rows.isEmpty()) null else SkinLyricRows(rows, synced = lyrics.isSynced && lyrics.lines.isNotEmpty())
}

/** -1 sung, 0 being sung, 1 still to come, for word [index] while word [current] is the latest one started. */
internal fun wordStage(index: Int, current: Int, progress: Float): Int = when {
    index < current -> -1
    index > current -> 1
    progress >= 1f -> -1
    else -> 0
}

/** Which lines show when only [lines] may, spread around [current] the way [anchor] splits the page. */
internal fun lyricWindow(current: Int, lines: Int, anchor: Float): IntRange {
    val first = current.coerceAtLeast(0) - ((lines - 1) * anchor).roundToInt()
    return first until first + lines
}

private val LyricTokens = listOf("line", "nextline", "prevline", "word", "translation")
private val BlankTokens = LyricTokens.associateWith { "" }

/** Values for the lyric tokens in [template]; without any, the lyrics are not even looked at. */
@Composable
internal fun rememberLyricTokens(template: String, page: SkinPage): Map<String, String> {
    if (LyricTokens.none { "{$it}" in template }) return emptyMap()
    val source = page.lyrics
    val rows = remember(source?.state) { source?.let { lyricRows(it.state) } }
    if (source == null || rows == null) return BlankTokens
    val progress = page.progressState.collectAsStateWithLifecycle()
    val offset by rememberUpdatedState(source.offsetMs)
    val withWord = "{word}" in template
    // Asks the translation service for the song, as the translate button does.
    val translated = if ("{translation}" in template) rememberSkinSubLines(SkinSubLine.TRANSLATED, source, page.track).subLines else null
    val tokens by remember(rows, withWord, translated, page.progressState) {
        derivedStateOf { rows.tokens(progress.value.positionMs + offset, withWord, translated) }
    }
    return tokens
}

private fun PlayableTrack.lyricsKey() = videoId ?: "$artist|$title"

/** The app's translate and romanize state, switched to [wanted] for each song without being asked. */
@Composable
internal fun rememberSkinSubLines(wanted: SkinSubLine, lyrics: SkinLyricsSource, track: PlayableTrack): PlayerLyricsUiState {
    val ui = rememberPlayerLyricsUiState(track.lyricsKey(), lyrics.state, lyrics.language, lyricsFontScale = 1f)
    // The lines the state is bound to, not the newest ones: toggling before it has them would be undone by the bind.
    val lines = ui.lines
    LaunchedEffect(lines, lyrics.language, wanted) {
        val mode = when (wanted) {
            SkinSubLine.NONE -> return@LaunchedEffect
            SkinSubLine.TRANSLATED -> LyricsDisplayMode.Translated
            SkinSubLine.ROMANIZED -> LyricsDisplayMode.Romanized
        }
        if (lines != null && ui.displayMode != mode) ui.toggle(mode, quiet = true)
    }
    return ui
}

/** Whether a lyric line is being sung, for the `singing` condition; null without synced lyrics. */
@Composable
internal fun rememberLyricsSinging(lyrics: SkinLyricsSource?, progressState: StateFlow<PlaybackProgressState>): State<Boolean>? {
    val rows = remember(lyrics?.state) { lyrics?.let { lyricRows(it.state) }?.takeIf { it.synced } } ?: return null
    val progress = progressState.collectAsStateWithLifecycle()
    val offset by rememberUpdatedState(lyrics?.offsetMs ?: 0L)
    // Only a change between singing and not reaches the page.
    return remember(rows, progressState) { derivedStateOf { rows.singing(progress.value.positionMs + offset) } }
}

/** Opens the app's own share sheet on the sung line; null when there is nothing to share. */
@Composable
internal fun rememberLyricsShare(
    lyrics: SkinLyricsSource,
    track: PlayableTrack,
    progressState: StateFlow<PlaybackProgressState>,
): (() -> Unit)? {
    var open by remember { mutableStateOf(false) }
    if (open) {
        // A share session keeps the song and line it opened with while playback moves on.
        val snapshot = remember {
            val success = lyrics.state as? LyricsUiState.Success
            val line = if (success?.isSynced == true) {
                activeLineIndex(success.lines, progressState.value.positionMs + lyrics.offsetMs)
            } else -1
            buildLyricsSnapshot(lyrics.state, TrackInfo(track.title, track.artist, track.artworkUrl), line)
        }
        if (snapshot != null) ShareLyricsDialog(snapshot, onDismiss = { open = false }) else LaunchedEffect(Unit) { open = false }
    }
    val state = lyrics.state as? LyricsUiState.Success
    val shareable = state != null && !state.isInstrumental &&
        (!state.plainLyrics.isNullOrBlank() || state.isSynced && state.lines.any { it.text.isNotBlank() })
    return if (shareable) ({ open = true }) else null
}
