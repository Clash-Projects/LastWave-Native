package com.lastwave.app.ui.common

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import com.lastwave.app.ui.player.rememberPlayerReduceMotion
import com.lastwave.app.ui.theme.LocalRenderingPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// Diminishing travel under a sustained pull. A viewport-long gesture moves
// the group roughly one third of its height without stretching individual rows.
internal fun resistedPull(distance: Float, height: Float): Float =
    if (height <= 0f) 0f else distance / (1.55f + 1.55f * abs(distance) / height)

internal class ElasticEdges(private val scope: CoroutineScope, private val refresh: Boolean) : NestedScrollConnection {
    var height = 0f
    private var pull = 0f
    var offset by mutableFloatStateOf(0f)
        private set
    private var rebound: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        rebound?.cancel()
        rebound = null
        if (pull * available.y >= 0f) return Offset.Zero
        // Reverse the stretch first, passing the remainder back to ordinary scrolling.
        val used = available.y.coerceIn(minOf(-pull, 0f), maxOf(-pull, 0f))
        pull += used
        offset = resistedPull(pull, height)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || abs(available.y) < 0.5f ||
            height <= 0f || (refresh && available.y > 0f)) return Offset.Zero
        pull += available.y
        offset = resistedPull(pull, height)
        return Offset(0f, available.y)
    }

    private fun release(velocity: Float) {
        rebound?.cancel()
        val limit = height * 3f
        rebound = scope.launch {
            animate(
                initialValue = pull, targetValue = 0f,
                initialVelocity = velocity.coerceIn(-limit, limit),
                animationSpec = spring(dampingRatio = 1f, stiffness = 245f),
            ) { distance, _ ->
                pull = distance
                offset = resistedPull(distance, height)
            }
            pull = 0f
            offset = 0f
        }
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull == 0f) return Velocity.Zero
        release(available.y)
        return Velocity(0f, available.y)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (abs(available.y) < 1f || (refresh && available.y > 0f)) return Velocity.Zero
        release(available.y)
        return Velocity(0f, available.y)
    }
}

/** Attach to the list only. Its fixed toolbar, pull-to-refresh and horizontal
 * children stay independent. Disable the list's platform stretch at the call site.
 */
@Composable
internal fun Modifier.elasticEdges(refresh: Boolean = false): Modifier {
    if (!LocalRenderingPolicy.current.decorativeMotion || rememberPlayerReduceMotion()) return this
    val scope = rememberCoroutineScope()
    val edge = remember(scope, refresh) { ElasticEdges(scope, refresh) }
    return onSizeChanged { edge.height = it.height.toFloat() }
        .nestedScroll(edge)
        .clipToBounds()
        .offset { IntOffset(0, edge.offset.roundToInt()) }
}
