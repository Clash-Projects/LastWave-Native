package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackPauseFadeTest {
    @Test
    fun `pause completes after 450ms without UI animation frames`() = runTest {
        val gains = mutableListOf<Float>()
        val endings = mutableListOf<Boolean>()
        val fade = PlaybackPauseFade(this, gains::add, endings::add) { testScheduler.currentTime }

        fade.start()
        fade.start()
        runCurrent()
        assertThat(gains).containsExactly(1f)

        advanceTimeBy(449)
        runCurrent()
        assertThat(endings).isEmpty()
        assertThat(gains.last()).isGreaterThan(0f)
        assertThat(gains.last()).isLessThan(1f)

        advanceTimeBy(1)
        runCurrent()
        assertThat(endings).containsExactly(true)
        assertThat(gains.last()).isEqualTo(0f)
        assertThat(gains.zipWithNext().all { (before, after) -> after <= before }).isTrue()
    }

    @Test
    fun `cancel restores through onEnd without a late pause`() = runTest {
        val gains = mutableListOf<Float>()
        val endings = mutableListOf<Boolean>()
        val fade = PlaybackPauseFade(this, gains::add, endings::add) { testScheduler.currentTime }
        fade.start()
        advanceTimeBy(160)
        runCurrent()

        fade.cancel()
        fade.cancel()
        fade.end()
        fade.start()
        val gainsAtCancel = gains.toList()
        advanceTimeBy(2_000)
        advanceUntilIdle()

        assertThat(endings).containsExactly(false)
        assertThat(gains).containsExactlyElementsIn(gainsAtCancel).inOrder()
        assertThat(gains.last()).isGreaterThan(0f)
    }

    @Test
    fun `end completes immediately exactly once`() = runTest {
        val gains = mutableListOf<Float>()
        val endings = mutableListOf<Boolean>()
        val fade = PlaybackPauseFade(this, gains::add, endings::add) { testScheduler.currentTime }
        fade.start()
        advanceTimeBy(100)
        runCurrent()

        fade.end()
        assertThat(gains.last()).isEqualTo(0f)
        assertThat(endings).containsExactly(true)
        fade.end()
        fade.cancel()
        advanceUntilIdle()
        assertThat(endings).containsExactly(true)
        assertThat(gains.count { it == 0f }).isEqualTo(1)
    }

    @Test
    fun `delayed tick uses elapsed time instead of extending the fade`() = runTest {
        var clockJumpMs = 0L
        val endings = mutableListOf<Boolean>()
        val fade = PlaybackPauseFade(this, {}, endings::add) { testScheduler.currentTime + clockJumpMs }
        fade.start()
        runCurrent()

        clockJumpMs = 1_000L
        advanceTimeBy(16)
        runCurrent()

        assertThat(testScheduler.currentTime).isEqualTo(16L)
        assertThat(endings).containsExactly(true)
        advanceUntilIdle()
        assertThat(endings).containsExactly(true)
    }
}
