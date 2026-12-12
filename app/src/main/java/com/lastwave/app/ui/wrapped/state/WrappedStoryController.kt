package com.lastwave.app.ui.wrapped.state

import androidx.compose.runtime.Immutable

object WrappedStoryTiming {
    const val INTRO_INDEX = -1

    /** Per-card display durations (ms), inclusive of each card's entrance reveal. */
    val defaultDurationsMs: List<Long> = listOf(
        8_000L, // 01 — Opening
        8_000L, // 02 — Listening Time
        8_000L, // 03 — Most Played Song
        8_000L, // 04 — Top Five Songs
        8_000L, // 05 — Top Artist
        8_000L, // 06 — Top Five Artists
        8_000L, // 07 — Listening Habits
        9_000L, // 08 — Listening Archetype
        9_000L, // 09 — Glass Archive
        9_000L, // 10 — The Final Verdict
    )

    const val HOLD_THRESHOLD_MS = 220L
}

enum class PauseReason {
    HOLD,
    LIFECYCLE,
    OVERLAY,
}

@Immutable
data class WrappedStoryState(
    val slideIndex: Int = 0,
    val slideCount: Int = WrappedStoryTiming.defaultDurationsMs.size,
    val durationsMs: List<Long> = WrappedStoryTiming.defaultDurationsMs,
    val elapsedActiveMs: Long = 0L,
    val ambientElapsedMs: Long = 0L,
    val direction: Int = 1,
    val generationId: Long = 1L,
    val pauseReasons: Set<PauseReason> = emptySet(),
    val isCompleted: Boolean = false,
) {
    val currentDurationMs: Long
        get() = durationsMs.getOrElse(slideIndex) { 8_000L }.coerceAtLeast(1L)

    val isPaused: Boolean
        get() = pauseReasons.isNotEmpty()

    val currentProgress: Float
        get() = (elapsedActiveMs.toFloat() / currentDurationMs.toFloat()).coerceIn(0f, 1f)

    fun progressForSegment(index: Int): Float = when {
        index < slideIndex -> 1f
        index == slideIndex -> if (isCompleted) 1f else currentProgress
        else -> 0f
    }
}

/**
 * Centralized deterministic state machine managing Stories progression, timed segments,
 * pause-reason gating, tap/swipe/segment navigation, replay, and stale-event rejection.
 */
class WrappedStoryStateMachine(
    initialSlide: Int = 0,
    private val durationsMs: List<Long> = WrappedStoryTiming.defaultDurationsMs,
) {
    private val slideCount = durationsMs.size.coerceAtLeast(1)

    var state: WrappedStoryState = WrappedStoryState(
        slideIndex = initialSlide.coerceIn(WrappedStoryTiming.INTRO_INDEX, slideCount - 1),
        slideCount = slideCount,
        durationsMs = durationsMs,
    )
        private set

    fun setPauseReason(reason: PauseReason, active: Boolean) {
        val next = if (active) state.pauseReasons + reason else state.pauseReasons - reason
        if (next != state.pauseReasons) {
            state = state.copy(pauseReasons = next)
        }
    }

    /**
     * Advances active playback & continuous visual elapsed time by [deltaMs].
     * Paused intervals are excluded cleanly; stale generation IDs are ignored.
     */
    fun tick(deltaMs: Long, expectedGenerationId: Long = state.generationId) {
        if (expectedGenerationId != state.generationId) return
        if (state.isPaused || deltaMs <= 0L) return

        val nextAmbient = state.ambientElapsedMs + deltaMs
        if (state.isCompleted || state.slideIndex == WrappedStoryTiming.INTRO_INDEX) {
            state = state.copy(ambientElapsedMs = nextAmbient)
            return
        }

        val duration = state.currentDurationMs
        val nextElapsed = state.elapsedActiveMs + deltaMs
        if (nextElapsed >= duration) {
            if (state.slideIndex < slideCount - 1) {
                state = state.copy(
                    slideIndex = state.slideIndex + 1,
                    elapsedActiveMs = 0L,
                    ambientElapsedMs = nextAmbient,
                    direction = 1,
                    generationId = state.generationId + 1L,
                    isCompleted = false,
                )
            } else {
                state = state.copy(
                    elapsedActiveMs = duration,
                    ambientElapsedMs = nextAmbient,
                    isCompleted = true,
                )
            }
        } else {
            state = state.copy(
                elapsedActiveMs = nextElapsed,
                ambientElapsedMs = nextAmbient,
            )
        }
    }

    fun tapRight() {
        clearHoldPause()
        if (state.slideIndex < slideCount - 1) {
            navigateTo(state.slideIndex + 1, directionOverride = 1)
        }
    }

    fun tapLeft() {
        clearHoldPause()
        if (state.slideIndex == 0) {
            // Restart opening card smoothly instead of closing Wrapped
            navigateTo(0, directionOverride = -1)
        } else {
            navigateTo(state.slideIndex - 1, directionOverride = -1)
        }
    }

    fun swipeNext() {
        clearHoldPause()
        if (state.slideIndex < slideCount - 1) {
            navigateTo(state.slideIndex + 1, directionOverride = 1)
        }
    }

    fun swipePrev() {
        clearHoldPause()
        if (state.slideIndex > 0) {
            navigateTo(state.slideIndex - 1, directionOverride = -1)
        }
    }

    fun selectSegment(index: Int) {
        clearHoldPause()
        val clamped = index.coerceIn(0, slideCount - 1)
        val dir = if (clamped >= state.slideIndex) 1 else -1
        navigateTo(clamped, directionOverride = dir)
    }

    fun navigateTo(
        targetIndex: Int,
        directionOverride: Int? = null,
        expectedGenerationId: Long? = null,
    ) {
        if (expectedGenerationId != null && expectedGenerationId != state.generationId) return
        val clamped = targetIndex.coerceIn(0, slideCount - 1)
        val dir = directionOverride ?: if (clamped >= state.slideIndex) 1 else -1
        state = state.copy(
            slideIndex = clamped,
            elapsedActiveMs = 0L,
            direction = dir,
            generationId = state.generationId + 1L,
            pauseReasons = state.pauseReasons - PauseReason.HOLD,
            isCompleted = false,
        )
    }

    fun replay() {
        state = state.copy(
            slideIndex = 0,
            elapsedActiveMs = 0L,
            direction = -1,
            generationId = state.generationId + 1L,
            pauseReasons = state.pauseReasons - PauseReason.HOLD,
            isCompleted = false,
        )
    }

    private fun clearHoldPause() {
        if (PauseReason.HOLD in state.pauseReasons) {
            state = state.copy(pauseReasons = state.pauseReasons - PauseReason.HOLD)
        }
    }
}
