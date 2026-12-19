package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LikeToggleFeedbackTest {
    @Test
    fun unlikeResultPlaysUnlikeAnimationEvenWhenPreTapStateWasStale() {
        val result = resolveLikeToggleAnimation(
            liked = false,
            sameTrack = true,
            unlikeOverlayActive = true,
        )
        assertThat(result).isEqualTo(LikeToggleAnimation.UNLIKE)
    }

    @Test
    fun likeResultPlaysLikeAnimation() {
        val result = resolveLikeToggleAnimation(
            liked = true,
            sameTrack = true,
            unlikeOverlayActive = true,
        )
        assertThat(result).isEqualTo(LikeToggleAnimation.LIKE)
        val withoutOverlay = resolveLikeToggleAnimation(
            liked = true,
            sameTrack = true,
            unlikeOverlayActive = false,
        )
        assertThat(withoutOverlay).isEqualTo(LikeToggleAnimation.LIKE)
    }

    @Test
    fun unlikeWithoutActiveOverlayDoesNotQueueStaleHeartbreak() {
        val result = resolveLikeToggleAnimation(
            liked = false,
            sameTrack = true,
            unlikeOverlayActive = false,
        )
        assertThat(result).isEqualTo(LikeToggleAnimation.NONE)
    }

    @Test
    fun ignoresResultAfterTrackChanged() {
        assertThat(
            resolveLikeToggleAnimation(liked = true, sameTrack = false, unlikeOverlayActive = true),
        ).isEqualTo(LikeToggleAnimation.IGNORE)
        assertThat(
            resolveLikeToggleAnimation(liked = false, sameTrack = false, unlikeOverlayActive = true),
        ).isEqualTo(LikeToggleAnimation.IGNORE)
    }
}
