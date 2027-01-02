package com.lastwave.app.ui.skin

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.lastwave.app.R
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.mediaIdKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A key per song that stays with it when the queue is reordered; repeats of a song are numbered. */
internal fun queueKeys(queue: List<PlayableTrack>): List<String> {
    val seen = HashMap<String, Int>()
    return queue.map { track ->
        val id = track.mediaIdKey()
        val repeat = seen.getOrDefault(id, 0)
        seen[id] = repeat + 1
        "$id#$repeat"
    }
}

internal class QueueSlot(val index: Int, val top: Int, val size: Int)

/** Where the song dragged from [from] lands once its [middle] is past the middle of another row, else null. */
internal fun dropTarget(from: Int, middle: Float, rows: List<QueueSlot>): Int? = rows.firstOrNull { row ->
    val half = row.top + row.size / 2f
    row.index != from && middle >= row.top && middle <= row.top + row.size &&
        if (row.index > from) middle > half else middle < half
}?.index

/**
 * Drag to reorder for a lazy list of queue songs, keyed by [queueKeys]. Songs move in the
 * player while the finger is down, so the held row always exists in the list.
 */
@Stable
internal class QueueReorder(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val player: MusicPlayer,
) {
    var held by mutableStateOf<String?>(null)
        private set

    /** Where the held row's top is drawn, in the list's own pixels. */
    private var top by mutableFloatStateOf(0f)
    private var places = emptyMap<String, Int>()
    private var ranges = emptyList<IntRange>()

    /** The held song's index once the player and the list have caught up with the last move. */
    private var expected = -1
    private var scrolling: Job? = null
    private var settling: Job? = null

    /** A song stays inside its own one of [ranges]. */
    fun bind(keys: List<String>, ranges: List<IntRange>) {
        places = keys.withIndex().associate { (index, key) -> key to index }
        this.ranges = ranges
        val key = held ?: return
        // Also puts a refused move right.
        expected = places[key] ?: return drop(key)
    }

    /** How far from its place the row is drawn. Read it in a layer. */
    fun shift(key: String): Float = if (key != held) 0f else row(key)?.let { top - it.offset } ?: 0f

    fun grab(key: String) {
        val row = row(key) ?: return
        settling?.cancel()
        top = row.offset + shift(key)
        expected = places[key] ?: return
        held = key
    }

    fun drag(by: Float) {
        if (held == null) return
        top += by
        step()
        scrollAtEdge()
    }

    /** Lets the row glide from the finger to its place. */
    fun settle() {
        scrolling?.cancel()
        val key = held ?: return
        val from = top
        settling = scope.launch {
            // Aims at the place as it is each frame: the last move may not be laid out yet.
            animate(1f, 0f, animationSpec = tween(GLIDE_MS)) { left, _ ->
                row(key)?.let { top = it.offset + (from - it.offset) * left }
            }
            held = null
        }
    }

    fun drop(key: String) {
        if (held != key) return
        scrolling?.cancel()
        settling?.cancel()
        held = null
    }

    /** One place up or down, for screen readers. */
    fun nudge(key: String, by: Int): Boolean {
        val from = places[key] ?: return false
        if (from + by !in rangeOf(from)) return false
        player.moveQueueItem(from, from + by)
        return true
    }

    private fun row(key: String) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private fun rangeOf(index: Int) = ranges.firstOrNull { index in it } ?: IntRange.EMPTY

    private fun step() {
        val key = held ?: return
        val from = places[key] ?: return
        val row = row(key) ?: return
        if (from != expected) return
        val range = rangeOf(from)
        val rows = list.layoutInfo.visibleItemsInfo.mapNotNull { info ->
            places[info.key as? String]?.takeIf { it in range }?.let { QueueSlot(it, info.offset, info.size) }
        }
        val to = dropTarget(from, top + row.size / 2f, rows) ?: return
        // The list follows its first visible song; pin it, or moving that one would scroll the page.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        expected = to
        player.moveQueueItem(from, to)
    }

    private fun scrollAtEdge() {
        val key = held ?: return
        val row = row(key) ?: return
        val view = list.layoutInfo
        val direction = when {
            top < view.viewportStartOffset + row.size / 2f -> -1
            top + row.size > view.viewportEndOffset - row.size / 2f -> 1
            else -> 0
        }
        if (direction == 0) {
            scrolling?.cancel()
            return
        }
        if (scrolling?.isActive == true) return
        scrolling = scope.launch {
            while (true) {
                withFrameNanos { }
                val at = places[key] ?: break
                val range = rangeOf(at)
                // Past its last place the row would scroll away under the finger.
                if (at == (if (direction < 0) range.first else range.last)) break
                if (list.scrollBy(direction * row.size / 12f) == 0f) break
                step()
            }
        }
    }

    private companion object {
        const val GLIDE_MS = 160
    }
}

@Composable
internal fun rememberQueueReorder(
    list: LazyListState,
    player: MusicPlayer,
    keys: List<String>,
    ranges: List<IntRange>,
): QueueReorder {
    val scope = rememberCoroutineScope()
    val reorder = remember(list, player) { QueueReorder(list, scope, player) }
    LaunchedEffect(reorder, keys, ranges) { reorder.bind(keys, ranges) }
    return reorder
}

/** A queue row that can be lifted by its [queueHandle]. */
internal fun Modifier.queueRow(item: LazyItemScope, reorder: QueueReorder, key: String): Modifier = with(item) {
    val held = reorder.held
    zIndex(if (held == key) 1f else 0f)
        .animateItem(
            fadeInSpec = null,
            placementSpec = if (held == null || held == key) null else tween(160),
            fadeOutSpec = null,
        )
        .graphicsLayer { translationY = reorder.shift(key) }
}

/** The part of a queue row that drags it. */
@Composable
internal fun Modifier.queueHandle(reorder: QueueReorder, key: String, title: String): Modifier {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.queue_drag_hint)
    val up = stringResource(R.string.skin_queue_move_up)
    val down = stringResource(R.string.skin_queue_move_down)
    // A row that leaves the list takes its gesture with it, without an end or a cancel.
    DisposableEffect(reorder, key) { onDispose { reorder.drop(key) } }
    return pointerInput(reorder, key) {
        detectDragGestures(
            onDragStart = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                reorder.grab(key)
            },
            onDragEnd = { reorder.settle() },
            onDragCancel = { reorder.settle() },
        ) { change, by ->
            change.consume()
            reorder.drag(by.y)
        }
    }.semantics {
        contentDescription = "$label: $title"
        customActions = listOf(
            CustomAccessibilityAction(up) { reorder.nudge(key, -1) },
            CustomAccessibilityAction(down) { reorder.nudge(key, 1) },
        )
    }
}
