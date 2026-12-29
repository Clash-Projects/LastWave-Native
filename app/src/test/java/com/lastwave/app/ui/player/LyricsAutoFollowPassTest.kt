package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LyricsAutoFollowPassTest {

    @Test
    fun firstStepAlwaysAwaitsFrameBeforeScrolling() = runTest {
        val state = LyricsAutoFollowState()
        val events = mutableListOf<String>()
        runLyricsAutoFollowPass(
            state = state,
            awaitFrameNanos = {
                events += "awaitFrame"
                1_000_000_000L
            },
        ) { dt, recovering ->
            events += "step"
            assertThat(dt).isEqualTo(16f)
            assertThat(recovering).isFalse()
            LyricsAutoFollowStep.CONTINUE
        }

        assertThat(events).containsExactly("awaitFrame", "step").inOrder()
        assertThat(state.recovering).isFalse()
        assertThat(state.lastFrameNanos).isEqualTo(1_000_000_000L)
    }

    @Test
    fun layoutInfoReEmissionWaitsForNextFrameAndPreservesRecoveryState() = runTest {
        val state = LyricsAutoFollowState()
        val layoutInfo = MutableStateFlow(0)
        var frameGate = CompletableDeferred<Long>()
        var scrollCalls = 0
        var activeAwaits = 0
        val observed = mutableListOf<Pair<Float, Boolean>>()

        val collector = launch {
            layoutInfo.collectLatest {
                runLyricsAutoFollowPass(
                    state = state,
                    awaitFrameNanos = {
                        activeAwaits++
                        try {
                            frameGate.await()
                        } finally {
                            activeAwaits--
                        }
                    },
                ) { dt, recovering ->
                    scrollCalls++
                    observed += dt to recovering
                    // Mirror listState.scrollBy / scrollToItem mutating layoutInfo.
                    layoutInfo.value += 1
                    if (scrollCalls == 1) {
                        LyricsAutoFollowStep.JUMPED
                    } else {
                        LyricsAutoFollowStep.CONTINUE
                    }
                }
            }
        }

        testScheduler.runCurrent()
        assertThat(activeAwaits).isEqualTo(1)
        assertThat(scrollCalls).isEqualTo(0)

        // Frame 1 runs the first step (JUMPED), mutates layoutInfo, and the
        // restarted pass must wait for frame 2 instead of spinning synchronously.
        val firstGate = frameGate
        frameGate = CompletableDeferred()
        firstGate.complete(1_000_000_000L)
        testScheduler.runCurrent()

        assertThat(scrollCalls).isEqualTo(1)
        assertThat(activeAwaits).isEqualTo(1)
        assertThat(state.recovering).isTrue()
        assertThat(state.lastFrameNanos).isEqualTo(1_000_000_000L)

        // Frame 2 sees the preserved recovery state and timestamp delta from the canceled pass.
        val secondGate = frameGate
        frameGate = CompletableDeferred()
        secondGate.complete(1_020_000_000L)
        testScheduler.runCurrent()

        assertThat(scrollCalls).isEqualTo(2)
        assertThat(activeAwaits).isEqualTo(1)
        assertThat(observed).containsExactly(
            16f to false,
            20f to true,
        ).inOrder()
        assertThat(state.recovering).isTrue()
        assertThat(state.lastFrameNanos).isEqualTo(1_020_000_000L)

        collector.cancel()
    }

    @Test
    fun jumpedSetsRecoveringAndContinuesUntilSettled() = runTest {
        val state = LyricsAutoFollowState()
        val frames = ArrayDeque(listOf(100_000_000L, 116_000_000L, 136_000_000L))
        val observed = mutableListOf<Pair<Float, Boolean>>()
        val steps = ArrayDeque(
            listOf(
                LyricsAutoFollowStep.JUMPED,
                LyricsAutoFollowStep.CONTINUE,
                LyricsAutoFollowStep.SETTLED,
            ),
        )

        runLyricsAutoFollowPass(
            state = state,
            awaitFrameNanos = { frames.removeFirst() },
        ) { dt, recovering ->
            observed += dt to recovering
            steps.removeFirst()
        }

        assertThat(observed).containsExactly(
            16f to false,
            16f to true,
            20f to true,
        ).inOrder()
        assertThat(state.recovering).isFalse()
        assertThat(state.lastFrameNanos).isEqualTo(136_000_000L)
    }

    @Test
    fun stopEndsRecoveryLoopAndPreservesRecoveringFlag() = runTest {
        val state = LyricsAutoFollowState(recovering = true, lastFrameNanos = 1_000_000L)
        var calls = 0
        runLyricsAutoFollowPass(
            state = state,
            awaitFrameNanos = { 200_000_000L },
        ) { dt, recovering ->
            calls++
            assertThat(dt).isEqualTo(50f)
            assertThat(recovering).isTrue()
            LyricsAutoFollowStep.STOP
        }

        assertThat(calls).isEqualTo(1)
        assertThat(state.recovering).isTrue()
        assertThat(state.lastFrameNanos).isEqualTo(200_000_000L)
    }
}
