package com.lastwave.app.ui.feed

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

// Only the cards translate. Keep the viewport, heading and other shelves stationary.
@Composable
internal fun Modifier.shelfMotion(state: LazyListState): Modifier {
    val scope = rememberCoroutineScope()
    val edge = remember(state, scope) { ShelfEdge(state, scope) }
    return nestedScroll(edge).clipToBounds().graphicsLayer { translationX = edge.offset }
}

private class ShelfEdge(
    private val list: LazyListState,
    private val scope: CoroutineScope,
) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set
    private var rebound: Job? = null
    private val limit get() = list.layoutInfo.viewportSize.width * 0.64f
    private val scrollable get() = list.canScrollForward || list.canScrollBackward

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.x == 0f) return Offset.Zero
        rebound?.cancel()
        rebound = null
        if (offset * available.x >= 0f) return Offset.Zero
        // Undo the visible pull first. Any remaining drag scrolls the list normally.
        val dx = available.x.coerceIn(minOf(-offset, 0f), maxOf(-offset, 0f))
        offset += dx
        return Offset(dx, 0f)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val dx = available.x
        if (source != NestedScrollSource.UserInput || abs(dx) < 0.5f || !scrollable) return Offset.Zero
        val bound = limit
        if (bound <= 0f) return Offset.Zero
        // Exponential resistance is independent of how the device batches touch events.
        offset += sign(dx) * (bound - abs(offset)) * (1f - exp(-abs(dx) / bound))
        return Offset(dx, 0f)
    }

    private fun release(velocity: Float): Velocity {
        rebound?.cancel()
        // Critical damping with a ~200 ms half-return from the peak. Limit outward
        // energy by the remaining room and inward speed so it never crosses the edge.
        val start = offset
        val direction = sign(if (start == 0f) velocity else start)
        val room = (limit - abs(start)).coerceAtLeast(0f)
        val speed = (direction * velocity).coerceIn(-8f * abs(start), 22f * room)
        rebound = scope.launch {
            animate(
                initialValue = start, targetValue = 0f, initialVelocity = direction * speed,
                animationSpec = spring(dampingRatio = 1f, stiffness = 69f),
            ) { value, _ -> offset = value }
            offset = 0f
        }
        return Velocity(velocity, 0f)
    }

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (offset != 0f) release(available.x) else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (scrollable && abs(available.x) > 1f) release(available.x) else Velocity.Zero
}
