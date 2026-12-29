package com.lastwave.app.ui.common

import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import android.widget.Toast
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val TriggerFraction = 0.22f
private const val MaxFraction = 0.4f

/**
 * Swipe a track row to the right to queue it after the current song; null turns the gesture off.
 * Only rightward drags are claimed, so leftward ones still reach a surrounding pager.
 */
@Composable
fun Modifier.swipeToQueue(track: (() -> PlayableTrack)?): Modifier {
    if (track == null) return this
    val player = LocalMusicPlayer.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestTrack by rememberUpdatedState(track)
    var offset by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val revealed by remember { derivedStateOf { offset > 0f } }
    val icon = when {
        !revealed -> null
        LocalIosTheme.current -> painterResource(R.drawable.ic_cupertino_play_skip_forward_outline)
        else -> rememberVectorPainter(Icons.Rounded.QueuePlayNext)
    }
    val colors = MaterialTheme.colorScheme

    return this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    val moved = change.position - down.position
                    if (overSlop > 0f && moved.x > abs(moved.y)) change.consume()
                } ?: return@awaitEachGesture

                settling?.cancel()
                val trigger = size.width * TriggerFraction
                var armed = false
                val released = horizontalDrag(start.id) { change ->
                    offset = (offset + change.positionChange().x).coerceIn(0f, size.width * MaxFraction)
                    change.consume()
                    val nowArmed = offset >= trigger
                    if (nowArmed && !armed) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    armed = nowArmed
                }
                if (released && armed) {
                    player.queueAfterCurrent(latestTrack())
                    Toast.makeText(context, context.getString(R.string.feed_added_to_queue_toast, 1), Toast.LENGTH_SHORT).show()
                }
                settling = scope.launch { animate(offset, 0f) { value, _ -> offset = value.coerceAtLeast(0f) } }
            }
        }
        .drawWithContent {
            val x = offset
            if (x <= 0f) {
                drawContent()
                return@drawWithContent
            }
            val armed = x >= size.width * TriggerFraction
            val iconSize = 24.dp.toPx()
            clipRect {
                drawRect(if (armed) colors.primary else colors.primaryContainer, size = Size(x, size.height))
                icon?.let { painter ->
                    clipRect(right = x) {
                        translate(left = 20.dp.toPx(), top = (size.height - iconSize) / 2f) {
                            with(painter) {
                                draw(
                                    size = Size(iconSize, iconSize),
                                    colorFilter = ColorFilter.tint(if (armed) colors.onPrimary else colors.onPrimaryContainer),
                                )
                            }
                        }
                    }
                }
                translate(left = x) { this@drawWithContent.drawContent() }
            }
        }
}


// One recognizer arbitrates taps, long presses and doubles. A null source keeps collection
// and selection clicks immediate and omits the accessibility action entirely.
@Composable
internal fun Modifier.trackClicks(
    track: (() -> PlayableTrack)?,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = LocalIndication.current,
    role: Role? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val playNext: (() -> Unit)? = if (track == null) null else {
        val player = LocalMusicPlayer.current
        val context = LocalContext.current
        val current by rememberUpdatedState(track)
        remember(player, context) {
            {
                player.playNext(current())
                Toast.makeText(context, context.getString(R.string.pl_value_queued_next, "1"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    val anchor = if (playNext != null) com.lastwave.app.ui.feed.LocalSongTipAnchor.current else null
    return then(anchor?.invoke() ?: Modifier).trackGestures(playNext, interactionSource, indication, role, onLongClick, onClick)
}

@Composable
internal fun Modifier.trackGestures(
    playNext: (() -> Unit)?,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = LocalIndication.current,
    role: Role? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val action = if (playNext == null) Modifier else {
        val label = stringResource(R.string.menu_quick_play_next)
        Modifier.semantics { customActions = listOf(CustomAccessibilityAction(label) { playNext(); true }) }
    }
    return then(action).combinedClickable(
        interactionSource = interactionSource,
        indication = indication,
        role = role,
        onLongClick = onLongClick,
        onDoubleClick = playNext,
        onClick = onClick,
    )
}
