package com.lastwave.app.ui.wrapped

import androidx.compose.animation.core.LinearEasing
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.state.PauseReason
import com.lastwave.app.ui.wrapped.state.WrappedStoryStateMachine
import com.lastwave.app.ui.wrapped.state.WrappedStoryTiming
import org.junit.Test

class WrappedStoryControllerTest {

    @Test
    fun durationsMatchApprovedTenCardSchedule() {
        assertThat(WrappedStoryTiming.defaultDurationsMs).containsExactly(
            8_000L, 8_000L, 8_000L, 8_000L, 8_000L, 8_000L, 8_000L,
            9_000L, 9_000L, 9_000L,
        ).inOrder()
    }

    @Test
    fun progressAndSegmentStatesUpdateAndAutoAdvance() {
        val controller = WrappedStoryStateMachine()
        controller.tick(4_000L)
        assertThat(controller.state.slideIndex).isEqualTo(0)
        assertThat(controller.state.currentProgress).isWithin(0.001f).of(0.5f)
        assertThat(controller.state.progressForSegment(0)).isWithin(0.001f).of(0.5f)
        assertThat(controller.state.progressForSegment(1)).isEqualTo(0f)

        // Expiring Card 01 advances cleanly to Card 02 and resets elapsed active time
        controller.tick(4_000L)
        assertThat(controller.state.slideIndex).isEqualTo(1)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(0L)
        assertThat(controller.state.progressForSegment(0)).isEqualTo(1f)
        assertThat(controller.state.progressForSegment(1)).isEqualTo(0f)
    }

    @Test
    fun pauseReasonsExcludePausedTimeAndRequireAllReasonsCleared() {
        val controller = WrappedStoryStateMachine()
        controller.tick(2_000L)

        // Simultaneous hold + lifecycle pause
        controller.setPauseReason(PauseReason.HOLD, true)
        controller.setPauseReason(PauseReason.LIFECYCLE, true)
        controller.tick(15_000L)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(2_000L)
        assertThat(controller.state.ambientElapsedMs).isEqualTo(2_000L)
        assertThat(controller.state.slideIndex).isEqualTo(0)

        // Releasing hold while backgrounded stays paused
        controller.setPauseReason(PauseReason.HOLD, false)
        controller.tick(10_000L)
        assertThat(controller.state.isPaused).isTrue()
        assertThat(controller.state.elapsedActiveMs).isEqualTo(2_000L)

        // Clearing lifecycle resumes smoothly from exact 2,000 ms
        controller.setPauseReason(PauseReason.LIFECYCLE, false)
        assertThat(controller.state.isPaused).isFalse()
        controller.tick(1_000L)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(3_000L)
    }

    @Test
    fun tapRightLeftAndDirectSegmentSelectionResetUpcomingSegments() {
        val controller = WrappedStoryStateMachine(initialSlide = 4)
        controller.tick(3_000L)

        // Tap left from Card 05 (index 4) -> Card 04 (index 3)
        controller.tapLeft()
        assertThat(controller.state.slideIndex).isEqualTo(3)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(0L)
        assertThat(controller.state.progressForSegment(2)).isEqualTo(1f)
        assertThat(controller.state.progressForSegment(3)).isEqualTo(0f)
        assertThat(controller.state.progressForSegment(4)).isEqualTo(0f)

        // Direct segment jump + tap right
        controller.selectSegment(7)
        assertThat(controller.state.slideIndex).isEqualTo(7)
        controller.tapRight()
        assertThat(controller.state.slideIndex).isEqualTo(8)

        // Left tap on Card 01 stays on Card 01 and resets its timer
        controller.selectSegment(0)
        controller.tick(2_500L)
        controller.tapLeft()
        assertThat(controller.state.slideIndex).isEqualTo(0)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(0L)
    }

    @Test
    fun finalCardCompletesWithoutClosingOrRestartingAndReplayResetsEverything() {
        val controller = WrappedStoryStateMachine(initialSlide = 9)
        controller.tick(9_000L)

        assertThat(controller.state.slideIndex).isEqualTo(9)
        assertThat(controller.state.isCompleted).isTrue()
        assertThat(controller.state.currentProgress).isEqualTo(1f)

        // Right tap on completed Card 10 keeps user on Card 10
        controller.tapRight()
        assertThat(controller.state.slideIndex).isEqualTo(9)
        assertThat(controller.state.isCompleted).isTrue()

        // Explicit Replay resets index, timers, completion, and hold pause
        controller.setPauseReason(PauseReason.HOLD, true)
        controller.replay()
        assertThat(controller.state.slideIndex).isEqualTo(0)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(0L)
        assertThat(controller.state.isCompleted).isFalse()
        assertThat(PauseReason.HOLD in controller.state.pauseReasons).isFalse()
        assertThat(controller.state.progressForSegment(9)).isEqualTo(0f)
    }

    @Test
    fun staleGenerationEventsAreRejectedCleanly() {
        val controller = WrappedStoryStateMachine(initialSlide = 2)
        val staleGen = controller.state.generationId

        controller.tapRight() // advances to index 3, increments generationId
        val activeGen = controller.state.generationId
        assertThat(activeGen).isNotEqualTo(staleGen)

        // Late timer tick / navigation from previous card must be ignored
        controller.tick(5_000L, expectedGenerationId = staleGen)
        controller.navigateTo(4, expectedGenerationId = staleGen)
        assertThat(controller.state.slideIndex).isEqualTo(3)
        assertThat(controller.state.elapsedActiveMs).isEqualTo(0L)
    }

    @Test
    fun rotationSafeBoundingSideFormulaCovers15DegreeSquare() {
        val bounded = WrappedTimeMath.rotatedSquareBoundingSide(196f, -15f)
        // 196 * (cos 15° + sin 15°) = 196 * (0.9659 + 0.2588) ≈ 240.05f
        assertThat(bounded).isGreaterThan(240f)
        assertThat(WrappedTimeMath.finiteProgress(400L, 800L, LinearEasing)).isWithin(0.001f).of(0.5f)
    }
}
