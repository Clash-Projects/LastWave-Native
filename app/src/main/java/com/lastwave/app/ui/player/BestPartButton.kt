package com.lastwave.app.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.wrapped.bestPartJumpMs
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The button leaves this long before the best part plays by itself. */
private const val LEAVES_BEFORE_MS = 3_000L

/** Where the best part of [track] starts while playback is still ahead of it, else null. */
@Composable
internal fun rememberBestPartAhead(
    track: PlayableTrack,
    lyricsState: LyricsUiState,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
): Long? {
    // Only the values that matter: the position itself changes 16 times a second.
    val durationMs by remember(progressState) {
        progressState.map { it.durationMs }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(0L)
    val trackKey = lyricsTrackKey(track)
    val lines = eligibleSyncedLines(lyricsState, trackKey)
    // Lyrics can arrive over 10 s into a song: wait for them, so the target does not change under a tap.
    val lyricsPending = lyricsState is LyricsUiState.Loading ||
        (lyricsState as? LyricsUiState.Success)?.trackKey.let { it != null && it != trackKey }
    val bestPart = remember(lines, lyricsPending, durationMs, lyricsOffsetMs, track.mediaType) {
        if (lyricsPending || track.mediaType == MediaType.PODCAST_EPISODE) null
        else bestPartJumpMs(durationMs, lines.orEmpty(), lyricsOffsetMs)
    }
    val ahead by remember(progressState, bestPart) {
        progressState.map { bestPart != null && it.positionMs < bestPart - LEAVES_BEFORE_MS }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    return bestPart.takeIf { ahead }
}

/** Offers a jump to the best part of a song until playback gets there. */
@Composable
internal fun BestPartButton(
    track: PlayableTrack,
    lyricsState: LyricsUiState,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    overArtwork: Boolean = false,
) {
    val bestPart = rememberBestPartAhead(track, lyricsState, progressState, lyricsOffsetMs)
    AnimatedVisibility(
        visible = bestPart != null,
        modifier = modifier,
        enter = fadeIn(ExpressiveMotion.effectsDefault()),
        exit = fadeOut(ExpressiveMotion.effectsDefault()),
    ) {
        val foreground = if (overArtwork) Color.White else LocalPlayerForeground.current
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { bestPart?.let(onSeek) }
                .padding(vertical = 6.dp)
                .clip(CircleShape)
                .liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.FloatingControls)
                .background(if (overArtwork) Color.Black.copy(alpha = 0.62f) else liquidGlassContainerColor(foreground.copy(alpha = 0.14f)))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
            Text(
                stringResource(R.string.player_best_part),
                style = MaterialTheme.typography.labelLarge,
                color = foreground,
                maxLines = 1,
            )
        }
    }
}
