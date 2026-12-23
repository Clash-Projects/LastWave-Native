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
        assertThat(transform.scale).isWithin(0.001f).of(0.92f)
        // 0.16 * 1080 - 24 = 172.8 - 24 = +148.8px (shifts right, away from left edge)
        assertThat(transform.translationX).isWithin(0.01f).of(148.8f)
        assertThat(transform.translationY).isWithin(0.01f).of(0f)
        assertThat(transform.cornerRadius).isEqualTo(28.dp)
    }

    @Test
    fun rightEdgeSwipeShiftsLeftLeavingOppositeMargin() {
        val transform = computePredictiveBackTransform(
            progress = 1f,
            swipeEdge = BackEventCompat.EDGE_RIGHT,
            touchYFraction = 0.5f,
            widthPx = 1080f,
            heightPx = 2400f,
            edgeMarginPx = 24f,
        )
        assertThat(transform.scale).isWithin(0.001f).of(0.92f)
        // -(0.16 * 1080 - 24) = -148.8px (shifts left, away from right edge)
        assertThat(transform.translationX).isWithin(0.01f).of(-148.8f)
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
}
