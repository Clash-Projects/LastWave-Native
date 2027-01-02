package com.lastwave.app.ui.common

import androidx.activity.BackEventCompat
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PredictiveBackTransformTest {

    @Test
    fun leftEdgeSwipeShiftsRightLeavingOppositeMargin() {
        // 1080x2400 @ 3x density (360dp x 800dp), 8dp = 24px
        val transform = computePredictiveBackTransform(
            progress = 1f,
            swipeEdge = BackEventCompat.EDGE_LEFT,
            touchYFraction = 0.5f,
            widthPx = 1080f,
            heightPx = 2400f,
            edgeMarginPx = 24f,
        )
        assertThat(transform.scale).isEqualTo(1f)
        // 0.85 * 1080 = +918px (full horizontal slide away from left edge)
        assertThat(transform.translationX).isWithin(0.01f).of(918f)
        assertThat(transform.translationY).isWithin(0.01f).of(0f)
        assertThat(transform.cornerRadius).isEqualTo(28.dp)
    }

    @Test
    fun rightEdgeSwipeAlsoSlidesRightLikeLeftEdgeSwipe() {
        val transform = computePredictiveBackTransform(
            progress = 1f,
            swipeEdge = BackEventCompat.EDGE_RIGHT,
            touchYFraction = 0.5f,
            widthPx = 1080f,
            heightPx = 2400f,
            edgeMarginPx = 24f,
        )
        assertThat(transform.scale).isEqualTo(1f)
        // Always slides left-to-right (+0.85 * 1080 = +918px) regardless of swipe edge.
        assertThat(transform.translationX).isWithin(0.01f).of(918f)
        assertThat(transform.translationY).isWithin(0.01f).of(0f)
        assertThat(transform.cornerRadius).isEqualTo(28.dp)
    }

    @Test
    fun zeroProgressLeavesIdentityTransform() {
        val transform = computePredictiveBackTransform(
            progress = 0f,
            swipeEdge = BackEventCompat.EDGE_LEFT,
            touchYFraction = 0.2f,
            widthPx = 1080f,
            heightPx = 2400f,
            edgeMarginPx = 24f,
        )
        assertThat(transform.scale).isEqualTo(1f)
        assertThat(transform.translationX).isEqualTo(0f)
        assertThat(transform.translationY).isEqualTo(0f)
        assertThat(transform.cornerRadius).isEqualTo(0.dp)
    }

    @Test
    fun verticalSlideStaysFullWidthAndSlidesDownWithRoundedTopCorners() {
        val rest = computeVerticalSlidePredictiveBackTransform(progress = 0f, heightPx = 2400f)
        assertThat(rest.scale).isEqualTo(1f)
        assertThat(rest.translationX).isEqualTo(0f)
        assertThat(rest.translationY).isEqualTo(0f)
        assertThat(rest.cornerRadius).isEqualTo(0.dp)

        val mid = computeVerticalSlidePredictiveBackTransform(progress = 0.5f, heightPx = 2400f)
        assertThat(mid.scale).isEqualTo(1f)
        assertThat(mid.translationX).isEqualTo(0f)
        // 0.28 * 2400 * 0.5 = 336px (14% down from top edge)
        assertThat(mid.translationY).isWithin(0.01f).of(336f)
        assertThat(mid.cornerRadius).isEqualTo(28.dp)

        val full = computeVerticalSlidePredictiveBackTransform(progress = 1f, heightPx = 2400f)
        assertThat(full.scale).isEqualTo(1f)
        assertThat(full.translationX).isEqualTo(0f)
        assertThat(full.translationY).isWithin(0.01f).of(672f)
        assertThat(full.cornerRadius).isEqualTo(28.dp)
    }
}
