package com.lastwave.app.ui.skin

import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.lyrics.providerForSource
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LocalPlayerViewModel
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsOffsetDialog
import com.lastwave.app.ui.player.LyricsOptionsMenuDialog
import com.lastwave.app.ui.player.LyricsSourceDialog
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerLyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.lyricsshare.ShareLyricsDialog
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import kotlinx.coroutines.flow.StateFlow

internal enum class SkinLyricsDialog { OPTIONS, OFFSET, SOURCE, SHARE }

/**
 * The user's lyrics features on a page a skin draws: second lines, text size, timing, source and sharing.
 * A skin may leave their buttons out, but holding the lyrics always opens them.
 */
@Stable
internal class SkinLyricsTools(
    val ui: PlayerLyricsUiState,
    private var wanted: LyricsDisplayMode,
    chosen: Boolean,
    private val save: (LyricsDisplayMode) -> Unit,
) {
    var open by mutableStateOf<SkinLyricsDialog?>(null)

    /** The user picked the second lines themselves, so they show whatever the skin designed. */
    var chosen by mutableStateOf(chosen)
        private set

    fun toggle(target: LyricsDisplayMode) {
        if (ui.lines == null) return
        wanted = wanted.with(target, on = !ui.displayMode.has(target))
        chosen = true
        save(wanted)
        ui.toggle(target)
    }

    /** Brings a newly loaded song to the second lines wanted, without a word when it has none. */
    fun apply() = listOf(LyricsDisplayMode.Translated, LyricsDisplayMode.Romanized).forEach { mode ->
        if (wanted.has(mode) != ui.displayMode.has(mode)) ui.toggle(mode, quiet = true)
    }
}

internal fun LyricsDisplayMode.has(mode: LyricsDisplayMode): Boolean =
    if (mode == LyricsDisplayMode.Translated) showsTranslation else showsRomanization

internal fun LyricsDisplayMode.with(mode: LyricsDisplayMode, on: Boolean): LyricsDisplayMode =
    if (mode == LyricsDisplayMode.Translated) LyricsDisplayMode.of(showsRomanization, on) else LyricsDisplayMode.of(on, showsTranslation)

private val SkinSubLine.mode: LyricsDisplayMode
    get() = when (this) {
        SkinSubLine.NONE -> LyricsDisplayMode.Original
        SkinSubLine.TRANSLATED -> LyricsDisplayMode.Translated
        SkinSubLine.ROMANIZED -> LyricsDisplayMode.Romanized
        SkinSubLine.BOTH -> LyricsDisplayMode.Both
    }

/** [auto] also asks for each song's second lines as it loads; off, only the user's tap does. */
@Composable
internal fun rememberSkinLyricsTools(
    skin: Skin,
    designed: SkinSubLine,
    lyrics: SkinLyricsSource,
    track: PlayableTrack,
    progressState: StateFlow<PlaybackProgressState>,
    auto: Boolean = true,
): SkinLyricsTools {
    val context = LocalContext.current
    val ui = rememberPlayerLyricsUiState(track.lyricsKey(), lyrics.state, lyrics.language, lyrics.fontScale)
    val tools = remember(ui, skin.id, designed) {
        val store = skinDeps(context).skinStore()
        // Now, not when its effect runs: the first frame would show the skin's size.
        ui.fontScale = lyrics.fontScale
        val saved = LyricsDisplayMode.entries.firstOrNull { it.name == store.lyricsMode(skin.id) }
        SkinLyricsTools(ui, saved ?: designed.mode, saved != null) { store.setLyricsMode(skin.id, it.name) }
    }
    val lines = ui.lines
    LaunchedEffect(tools, track.lyricsKey(), lines, lyrics.language, auto) {
        if (auto && lines != null) tools.apply()
    }
    SkinLyricsDialogs(tools, lyrics, track, progressState)
    return tools
}

@Composable
private fun SkinLyricsDialogs(tools: SkinLyricsTools, lyrics: SkinLyricsSource, track: PlayableTrack, progressState: StateFlow<PlaybackProgressState>) {
    val viewModel = LocalPlayerViewModel.current
    val close = { tools.open = null }
    when (tools.open) {
        null -> Unit
        SkinLyricsDialog.OPTIONS -> LyricsOptionsMenuDialog(
            onDismiss = close,
            onOpenLyricsSource = if (viewModel == null) null else ({ tools.open = SkinLyricsDialog.SOURCE }),
            canShareLyrics = lyrics.shareable,
            onShareLyrics = { tools.open = SkinLyricsDialog.SHARE },
            lyricsFontScale = tools.ui.fontScale,
            onLyricsFontScaleChange = {
                tools.ui.fontScale = it
                viewModel?.setLyricsFontScale(it)
            },
            onLyricsFontScalePreview = { tools.ui.fontScale = it },
            displayMode = tools.ui.displayMode,
            translationAvailable = tools.ui.lines != null,
            onToggleTranslation = { tools.toggle(LyricsDisplayMode.Translated) },
            onToggleRomanization = { tools.toggle(LyricsDisplayMode.Romanized) },
            lyricsOffsetMs = lyrics.offsetMs,
            onOpenLyricsOffset = if (viewModel == null) null else ({ tools.open = SkinLyricsDialog.OFFSET }),
            // The skin draws these lyrics, so the app's styles would change nothing here.
            showStyle = false,
        )
        SkinLyricsDialog.OFFSET -> viewModel?.let { SkinLyricsOffset(it, close) }
        SkinLyricsDialog.SOURCE -> viewModel?.let { SkinLyricsSourcePicker(it, close) }
        SkinLyricsDialog.SHARE -> {
            // A share session keeps the song and line it opened with while playback moves on.
            val snapshot = remember {
                val success = lyrics.state as? LyricsUiState.Success
                val line = if (success?.isSynced == true) {
                    activeLineIndex(success.lines, progressState.value.positionMs + lyrics.offsetMs)
                } else -1
                buildLyricsSnapshot(lyrics.state, TrackInfo(track.title, track.artist, track.artworkUrl, track = track, lyricsOffsetMs = lyrics.offsetMs), line)
            }
            if (snapshot != null) ShareLyricsDialog(snapshot, onDismiss = close) else LaunchedEffect(Unit) { close() }
        }
    }
}

@Composable
internal fun SkinLyricsOffset(viewModel: PlayerViewModel, done: () -> Unit) {
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    LyricsOffsetDialog(offset, viewModel::setLyricsOffsetMs, done)
}

@Composable
internal fun SkinLyricsSourcePicker(viewModel: PlayerViewModel, done: () -> Unit) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val statuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    val source = (lyrics as? LyricsUiState.Success)?.source
    LaunchedEffect(Unit) { viewModel.probeLyricsProviders() }
    LyricsSourceDialog(
        currentSource = source,
        currentProvider = remember(source) { providerForSource(source) },
        providerStatuses = statuses,
        onSelectProvider = {
            done()
            viewModel.selectLyricsProvider(it)
        },
        onTryAnotherSource = {
            done()
            viewModel.tryAnotherLyricsSource()
        },
        onDismiss = done,
    )
}

/** Holding anywhere on the lyrics opens their options; taps and drags still go where they went. Says so once. */
@Composable
internal fun Modifier.lyricsOptionsOnHold(tools: SkinLyricsTools?): Modifier {
    if (tools == null) return this
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hint = stringResource(R.string.skin_lyrics_hold_hint)
    val label = stringResource(R.string.player_lyrics_options)
    val ready = tools.ui.lines != null
    LaunchedEffect(tools, ready) {
        if (ready && skinDeps(context).skinStore().takeLyricsHint()) Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
    }
    return this
        .semantics {
            onLongClick(label) {
                tools.open = SkinLyricsDialog.OPTIONS
                true
            }
        }
        .pointerInput(tools) {
            awaitEachGesture {
                // A line takes the press for its own tap, which a hold still overrules.
                awaitFirstDown(requireUnconsumed = false)
                try {
                    withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                } catch (_: PointerEventTimeoutCancellationException) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    tools.open = SkinLyricsDialog.OPTIONS
                    // Before the lines see it: letting go must not also seek.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }
}
