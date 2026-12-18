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
        val events = mutableListOf<String>()
        val result = runLyricsAutoFollowPass(
            isRecovering = false,
            lastFrameNanos = 0L,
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
        assertThat(result).isEqualTo(false to 1_000_000_000L)
    }

    @Test
    fun layoutInfoReEmissionCancelsAtFrameBoundaryWithoutSynchronousSpin() = runTest {
        val layoutInfo = MutableStateFlow(0)
        val frameGate = CompletableDeferred<Long>()
        var scrollCalls = 0
        var awaitCalls = 0

        val collector = launch {
            layoutInfo.collectLatest {
                runLyricsAutoFollowPass(
                    isRecovering = false,
                    lastFrameNanos = 0L,
                    awaitFrameNanos = {
                        awaitCalls++
                        frameGate.await()
                    },
                ) { _, _ ->
                    scrollCalls++
                    // Mirror listState.scrollBy(...) mutating layoutInfo.
                    layoutInfo.value += 1
                    LyricsAutoFollowStep.CONTINUE
                }
            }
        }

        testScheduler.runCurrent()
        assertThat(awaitCalls).isEqualTo(1)
        assertThat(scrollCalls).isEqualTo(0)

        // Simulate a burst of layoutInfo re-emissions before the next frame.
        repeat(5) {
            layoutInfo.value += 1
            testScheduler.runCurrent()
        }
        assertThat(scrollCalls).isEqualTo(0)

        collector.cancel()
    }

    @Test
    fun jumpedSetsRecoveringAndContinuesUntilSettled() = runTest {
        val frames = ArrayDeque(listOf(100_000_000L, 116_000_000L, 136_000_000L))
        val observed = mutableListOf<Pair<Float, Boolean>>()
        val steps = ArrayDeque(
            listOf(
                LyricsAutoFollowStep.JUMPED,
                LyricsAutoFollowStep.CONTINUE,
                LyricsAutoFollowStep.SETTLED,
            ),
        )

        val result = runLyricsAutoFollowPass(
            isRecovering = false,
            lastFrameNanos = 0L,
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
        assertThat(result).isEqualTo(false to 136_000_000L)
    }

    @Test
    fun stopEndsRecoveryLoopAndPreservesRecoveringFlag() = runTest {
        var calls = 0
        val result = runLyricsAutoFollowPass(
            isRecovering = true,
            lastFrameNanos = 1_000_000L,
            awaitFrameNanos = { 200_000_000L },
        ) { dt, recovering ->
            calls++
            assertThat(dt).isEqualTo(50f)
            assertThat(recovering).isTrue()
            LyricsAutoFollowStep.STOP
        }

        assertThat(calls).isEqualTo(1)
        assertThat(result).isEqualTo(true to 200_000_000L)
    }
}
