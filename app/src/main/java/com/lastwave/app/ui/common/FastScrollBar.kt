package com.lastwave.app.ui.common

import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

const val FastScrollBarTestTag = "fast_scroll_bar"

/** The drag target is at least 48dp wide to meet the touch target minimum in DESIGN.md. */
private val TouchTargetWidth = 48.dp
private val MinThumbHeight = 40.dp
private val ThumbWidth = 4.dp
private val DraggingThumbWidth = 7.dp
private val BubbleRoom = 96.dp

/**
 * Maps a drag fraction to the list item that should be requested at the top.
 * Fraction 1 requests the final item so the list can clamp to its true end,
 * no matter how many rows are only partly visible or how much padding the
 * list carries.
 */
internal fun fastScrollTargetIndex(fraction: Float, totalItems: Int): Int {
    if (totalItems <= 1) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped >= 1f) return totalItems - 1
    return (clamped * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)
}

/** Scroll position as a 0..1 fraction, based on the first visible row. */
internal fun fastScrollProgress(firstVisibleIndex: Int, totalItems: Int, visibleCount: Int): Float {
    val maxFirst = totalItems - visibleCount
    if (totalItems <= 1 || visibleCount <= 0 || maxFirst <= 0) return 0f
    return (firstVisibleIndex.toFloat() / maxFirst).coerceIn(0f, 1f)
}

/**
 * Draggable scrollbar for a [LazyListState]. The thumb tracks the first visible
 * item; dragging anywhere on the 48dp touch target moves the list to that
 * fraction of its scroll range, which is the only practical way through a
 * library of thousands of local songs.
 */
@Composable
fun FastScrollBar(
    state: LazyListState,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    // A bar on a list that already fits would be a dead control.
    val scrollable by remember {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > info.visibleItemsInfo.size
        }
    }
    if (!scrollable) return

    val density = LocalDensity.current
    val minThumbPx = with(density) { MinThumbHeight.toPx() }
    val bubbleGapPx = with(density) { 14.dp.toPx() }
    val thumbColor = MaterialTheme.colorScheme.onSurfaceVariant

    var trackHeight by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var indicatorVisible by remember { mutableStateOf(false) }
    var thumbTop by remember { mutableFloatStateOf(0f) }
    var positionLabel by remember { mutableStateOf<String?>(null) }

    // Float in on scroll or drag and fade away when idle, without reserving a track gutter.
    LaunchedEffect(state.isScrollInProgress, dragging) {
        if (state.isScrollInProgress || dragging) {
            indicatorVisible = true
        } else {
            delay(1200)
            indicatorVisible = false
        }
    }
    val thumbAlpha by animateFloatAsState(
        targetValue = when {
            dragging -> 0.9f
            indicatorVisible -> 0.5f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (indicatorVisible || dragging) 120 else 300),
        label = "fastScrollThumbAlpha",
    )

    val scrollProgress by remember {
        derivedStateOf {
            val info = state.layoutInfo
            fastScrollProgress(
                info.visibleItemsInfo.firstOrNull()?.index ?: 0,
                info.totalItemsCount,
                info.visibleItemsInfo.size,
            )
        }
    }

    fun thumbHeight(total: Int, visible: Int): Float =
        max(minThumbPx, trackHeight * visible / total.toFloat()).coerceAtMost(trackHeight.toFloat())

    fun scrollToFraction(rawFraction: Float, showLabel: Boolean) {
        val info = state.layoutInfo
        val total = info.totalItemsCount
        val visible = info.visibleItemsInfo.size
        if (trackHeight <= 0 || total <= 0) return
        val fraction = rawFraction.coerceIn(0f, 1f)
        val height = thumbHeight(total, visible)
        val travel = trackHeight - height
        val index = fastScrollTargetIndex(fraction, total)
        thumbTop = fraction * travel
        if (showLabel) {
            positionLabel = "${index + 1} / $total"
        }
        state.requestScrollToItem(index)
    }

    fun scrollTo(y: Float) {
        val info = state.layoutInfo
        val total = info.totalItemsCount
        val visible = info.visibleItemsInfo.size
        if (trackHeight <= 0 || total <= 0) return
        val height = thumbHeight(total, visible)
        val travel = trackHeight - height
        if (travel <= 0f) return
        scrollToFraction(((y - height / 2f) / travel).coerceIn(0f, 1f), showLabel = true)
    }

    Box(modifier.width(TouchTargetWidth + BubbleRoom)) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(TouchTargetWidth)
                .semantics {
                    this.contentDescription = contentDescription
                    progressBarRangeInfo = ProgressBarRangeInfo(scrollProgress, 0f..1f)
                    setProgress { value ->
                        scrollToFraction(value, showLabel = false)
                        true
                    }
                }
                .testTag(FastScrollBarTestTag)
                .onSizeChanged { trackHeight = it.height }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            scrollTo(offset.y)
                        },
                        onDragEnd = {
                            dragging = false
                            positionLabel = null
                        },
                        onDragCancel = {
                            dragging = false
                            positionLabel = null
                        },
                    ) { change, _ ->
                        change.consume()
                        scrollTo(change.position.y)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val info = state.layoutInfo
                val total = info.totalItemsCount
                val visible = info.visibleItemsInfo.size
                if (total <= 0 || visible <= 0 || visible >= total) return@Canvas
                val height = thumbHeight(total, visible)
                val travel = size.height - height
                val top = if (dragging) {
                    thumbTop
                } else {
                    scrollProgress * travel
                }
                val alpha = thumbAlpha
                if (alpha <= 0.01f) return@Canvas
                val thumbWidth = (if (dragging) DraggingThumbWidth else ThumbWidth).toPx()
                drawRoundRect(
                    color = thumbColor.copy(alpha = alpha),
                    topLeft = Offset(size.width - thumbWidth - 4.dp.toPx(), top),
                    size = Size(thumbWidth, height),
                    cornerRadius = CornerRadius(thumbWidth / 2f),
                )
            }
        }

        positionLabel?.let { label ->
            Surface(
                shape = SkinCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = DraggingThumbWidth + 14.dp)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = (thumbTop - bubbleGapPx).roundToInt()
                                .coerceIn(0, (trackHeight - with(density) { 28.dp.toPx() }).roundToInt().coerceAtLeast(0)),
                        )
                    },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}
