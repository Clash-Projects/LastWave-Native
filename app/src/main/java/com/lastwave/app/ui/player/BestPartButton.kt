package com.lastwave.app.ui.player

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
import androidx.compose.material3.Icon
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
import com.lastwave.app.data.wrapped.bestPartMs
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

private const val OFFERED_UNTIL_MS = 10_000L

/** A chorus this close to the start is not worth a jump. */
private const val WORTH_A_JUMP_MS = 20_000L

/** Offers a jump to the chorus while a song is starting. Hidden when its synced lyrics do not show where that is. */
@Composable
internal fun BestPartButton(
    track: PlayableTrack,
    lyricsState: LyricsUiState,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Only the two values that matter: the position itself changes 16 times a second.
    val songStart = remember(progressState) {
        progressState.map { (it.positionMs < OFFERED_UNTIL_MS) to it.durationMs }.distinctUntilChanged()
    }
    val (starting, durationMs) = songStart.collectAsStateWithLifecycle(false to 0L).value
    val lines = eligibleSyncedLines(lyricsState, lyricsTrackKey(track))
    val bestPart = remember(lines, durationMs, lyricsOffsetMs) {
        lines?.let { bestPartMs(durationMs, it, signature = null) }
            ?.minus(lyricsOffsetMs)
            ?.takeIf { it in WORTH_A_JUMP_MS until durationMs }
    }
    AnimatedVisibility(
        visible = starting && bestPart != null,
        modifier = modifier,
        enter = fadeIn(ExpressiveMotion.effectsDefault()),
        exit = fadeOut(ExpressiveMotion.effectsDefault()),
    ) {
        val foreground = LocalPlayerForeground.current
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { bestPart?.let(onSeek) }
                .padding(vertical = 6.dp)
                .clip(CircleShape)
                .liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.FloatingControls)
                .background(liquidGlassContainerColor(foreground.copy(alpha = 0.14f)))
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
