package com.lastwave.app.playback

import android.os.Build
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q], manifest = Config.NONE)
class HotSwapFadeTest {

    private class FakeDeck {
        val volumes = mutableListOf<Float>()
        val seekParameters = mutableListOf<SeekParameters>()
        var pauseCalls = 0
        var stopCalls = 0
        var clearMediaItemsCalls = 0

        val player: ExoPlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "setVolume" -> {
                    volumes.add(args!![0] as Float)
                    Unit
                }
                "getVolume" -> volumes.lastOrNull() ?: 1f
                "pause" -> {
                    pauseCalls++
                    Unit
                }
                "stop" -> {
                    stopCalls++
                    Unit
                }
                "clearMediaItems" -> {
                    clearMediaItemsCalls++
                    Unit
                }
                "setSeekParameters" -> {
                    seekParameters.add(args!![0] as SeekParameters)
                    Unit
                }
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeDeck"
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    else -> null
                }
            }
        } as ExoPlayer
    }

    @Test
    fun `mid-fade focus loss pauses both outgoing live deck and incoming standby immediately`() = runTest {
        val live = FakeDeck()
        val standby = FakeDeck()
        var outgoing: ExoPlayer? = null
        val active: ExoPlayer = standby.player
        var hotSwapActive = true

        val fade = HotSwapFade(
            scope = this,
            standby = standby.player,
            live = live.player,
            steps = 4,
            stepMs = 12L,
            appVolume = { 0.8f },
            isActiveDeck = { active === it },
            getOutgoing = { outgoing },
            setOutgoing = { outgoing = it },
            setHotSwapActive = { hotSwapActive = it },
        )

        fade.start()
        assertThat(outgoing).isSameInstanceAs(live.player)

        advanceTimeBy(12L)
        runCurrent()
        assertThat(outgoing).isSameInstanceAs(live.player)

        // Mirrors pauseTransport(..., focusInitiated = true): pauses outgoingPlayer and active player.
        outgoing?.pause()
        active.pause()

        assertThat(live.pauseCalls).isEqualTo(1)
        assertThat(standby.pauseCalls).isEqualTo(1)
        assertThat(live.stopCalls).isEqualTo(0)

        advanceUntilIdle()
        assertThat(outgoing).isNull()
        assertThat(hotSwapActive).isFalse()
        assertThat(live.stopCalls).isEqualTo(1)
        assertThat(live.clearMediaItemsCalls).isEqualTo(1)
        assertThat(standby.seekParameters).containsExactly(SeekParameters.EXACT)
    }

    @Test
    fun `normal completion stops and clears live deck and restores standby volume`() = runTest {
        val live = FakeDeck()
        val standby = FakeDeck()
        var outgoing: ExoPlayer? = null
        var hotSwapActive = true
        var completedCancelled: Boolean? = null

        val fade = HotSwapFade(
            scope = this,
            standby = standby.player,
            live = live.player,
            steps = 4,
            stepMs = 10L,
            appVolume = { 0.9f },
            isActiveDeck = { it === standby.player },
            getOutgoing = { outgoing },
            setOutgoing = { outgoing = it },
            setHotSwapActive = { hotSwapActive = it },
            onComplete = { completedCancelled = it },
        )

        fade.start()
        advanceUntilIdle()

        assertThat(live.volumes.last()).isEqualTo(0f)
        assertThat(standby.volumes.last()).isEqualTo(0.9f)
        assertThat(outgoing).isNull()
        assertThat(hotSwapActive).isFalse()
        assertThat(completedCancelled).isFalse()
        assertThat(live.stopCalls).isEqualTo(1)
        assertThat(live.clearMediaItemsCalls).isEqualTo(1)
        assertThat(standby.seekParameters).containsExactly(SeekParameters.EXACT)
    }

    @Test
    fun `cancel mid-fade stops live once without overwriting standby volume or newer outgoing`() = runTest {
        val live = FakeDeck()
        val standby = FakeDeck()
        val newerOutgoing = FakeDeck()
        var outgoing: ExoPlayer? = null
        var hotSwapActive = true
        var completeCalls = 0
        var lastCancelled: Boolean? = null

        val fade = HotSwapFade(
            scope = this,
            standby = standby.player,
            live = live.player,
            steps = 4,
            stepMs = 10L,
            appVolume = { 0.8f },
            isActiveDeck = { it === standby.player },
            getOutgoing = { outgoing },
            setOutgoing = { outgoing = it },
            setHotSwapActive = { hotSwapActive = it },
            onComplete = {
                completeCalls++
                lastCancelled = it
            },
        )

        fade.start()
        runCurrent()
        val standbyVolumesBeforeCancel = standby.volumes.toList()

        fade.cancel()
        assertThat(outgoing).isNull()
        assertThat(hotSwapActive).isFalse()
        assertThat(completeCalls).isEqualTo(1)
        assertThat(lastCancelled).isTrue()
        assertThat(live.stopCalls).isEqualTo(1)
        assertThat(live.clearMediaItemsCalls).isEqualTo(1)

        // A later transition owns outgoing and hotSwapActive now; the cancelled fade must not disturb it.
        outgoing = newerOutgoing.player
        hotSwapActive = true
        advanceUntilIdle()

        assertThat(standby.volumes).isEqualTo(standbyVolumesBeforeCancel)
        assertThat(outgoing).isSameInstanceAs(newerOutgoing.player)
        assertThat(hotSwapActive).isTrue()
        assertThat(completeCalls).isEqualTo(1)
        assertThat(live.stopCalls).isEqualTo(1)
        assertThat(newerOutgoing.stopCalls).isEqualTo(0)
        assertThat(standby.seekParameters).isEmpty()
    }
}
