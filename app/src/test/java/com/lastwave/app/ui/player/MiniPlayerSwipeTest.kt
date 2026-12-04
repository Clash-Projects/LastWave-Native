package com.lastwave.app.ui.player

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class MiniPlayerSwipeTest {
    private val density = Density(density = 2.75f) // 440 dpi
    private val thresholds = miniPlayerSwipeThresholds(density)

    private fun px(dp: Float): Float = dp * density.density

    @Test
    fun shortDeliberateDownwardSwipeDismissesMiniPlayer() {
        // 42 dp total swipe minus MainShellActivity's 12 dp touch slop = 30 dp post-slop drag.
        val action = resolveMiniPlayerSwipe(
            axis = MiniPlayerDragAxis.VERTICAL,
            dragX = 0f,
            dragY = px(30f),
            velocityY = px(140f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.DISMISS, action)
    }

    @Test
    fun fastShortDownwardFlingDismissesMiniPlayer() {
        val action = resolveMiniPlayerSwipe(
            axis = MiniPlayerDragAxis.VERTICAL,
            dragX = 0f,
            dragY = px(16f),
            velocityY = px(400f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.DISMISS, action)
    }

    @Test
    fun smallDownwardNudgeDoesNotDismiss() {
        val action = resolveMiniPlayerSwipe(
            axis = MiniPlayerDragAxis.VERTICAL,
            dragX = 0f,
            dragY = px(12f),
            velocityY = px(80f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.NONE, action)
    }

    @Test
    fun fastJitterBelowMinimumFlingDistanceDoesNotDismiss() {
        val action = resolveMiniPlayerSwipe(
            axis = MiniPlayerDragAxis.VERTICAL,
            dragX = 0f,
            dragY = px(10f),
            velocityY = px(600f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.NONE, action)
    }

    @Test
    fun upwardReversalFlickCancelsDismiss() {
        val action = resolveMiniPlayerSwipe(
            axis = MiniPlayerDragAxis.VERTICAL,
            dragX = 0f,
            dragY = px(28f),
            velocityY = -px(300f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.NONE, action)
    }

    @Test
    fun cancelledOrUnstartedGestureTriggersNothing() {
        val action = resolveMiniPlayerSwipe(
            axis = null,
            dragX = px(100f),
            dragY = px(100f),
            velocityY = px(500f),
            thresholds = thresholds,
        )
        assertEquals(MiniPlayerSwipeAction.NONE, action)
    }

    @Test
    fun upwardSwipePreservesExpandThreshold() {
        assertEquals(
            MiniPlayerSwipeAction.NONE,
            resolveMiniPlayerSwipe(
                axis = MiniPlayerDragAxis.VERTICAL,
                dragX = 0f,
                dragY = -px(40f),
                velocityY = -px(200f),
                thresholds = thresholds,
            ),
        )
        assertEquals(
            MiniPlayerSwipeAction.EXPAND,
            resolveMiniPlayerSwipe(
                axis = MiniPlayerDragAxis.VERTICAL,
                dragX = 0f,
                dragY = -px(75f),
                velocityY = -px(200f),
                thresholds = thresholds,
            ),
        )
    }

    @Test
    fun horizontalSwipesPreserveNextAndPreviousAndNeverDismiss() {
        assertEquals(
            MiniPlayerSwipeAction.NEXT,
            resolveMiniPlayerSwipe(
                axis = MiniPlayerDragAxis.HORIZONTAL,
                dragX = -px(75f),
                dragY = px(40f),
                velocityY = px(500f),
                thresholds = thresholds,
            ),
        )
        assertEquals(
            MiniPlayerSwipeAction.PREVIOUS,
            resolveMiniPlayerSwipe(
                axis = MiniPlayerDragAxis.HORIZONTAL,
                dragX = px(75f),
                dragY = px(40f),
                velocityY = px(500f),
                thresholds = thresholds,
            ),
        )
        assertEquals(
            MiniPlayerSwipeAction.NONE,
            resolveMiniPlayerSwipe(
                axis = MiniPlayerDragAxis.HORIZONTAL,
                dragX = px(40f),
                dragY = px(40f),
                velocityY = 0f,
                thresholds = thresholds,
            ),
        )
    }

    @Test
    fun axisLockChoosesDominantDirection() {
        assertEquals(MiniPlayerDragAxis.VERTICAL, miniPlayerDragAxis(dx = 8f, dy = 24f))
        assertEquals(MiniPlayerDragAxis.VERTICAL, miniPlayerDragAxis(dx = -10f, dy = 10f))
        assertEquals(MiniPlayerDragAxis.HORIZONTAL, miniPlayerDragAxis(dx = -24f, dy = 8f))
    }
}
