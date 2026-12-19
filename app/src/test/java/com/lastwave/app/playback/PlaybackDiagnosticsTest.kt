package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test

class PlaybackDiagnosticsTest {
    @Before
    fun setUp() {
        PlaybackDiagnostics.clear()
        PlaybackDiagnostics.streamOpens.set(0)
        PlaybackDiagnostics.streamRestarts.set(0)
        PlaybackDiagnostics.routeRebuilds.set(0)
        PlaybackDiagnostics.nativeFallbacks.set(0)
        PlaybackDiagnostics.underrunFallbacks.set(0)
        PlaybackDiagnostics.gaplessReuses.set(0)
    }

    @After
    fun tearDown() {
        PlaybackDiagnostics.clear()
    }

    @Test
    fun `ring buffer retains newest 1200 events in chronological order`() {
        repeat(1_250) { i ->
            PlaybackDiagnostics.event("Test", "ev=$i")
        }

        val lines = PlaybackDiagnostics.snapshot()
        assertThat(lines).hasSize(1_200)
        assertThat(lines.first()).endsWith("[Test] ev=50")
        assertThat(lines.last()).endsWith("[Test] ev=1249")
    }

    @Test
    fun `long messages are truncated at 320 chars with ellipsis`() {
        val longMessage = "x".repeat(400)
        PlaybackDiagnostics.event("Controls", longMessage)

        val line = PlaybackDiagnostics.snapshot().single()
        val payload = line.substringAfter("[Controls] ")
        assertThat(payload).isEqualTo("x".repeat(320) + "…")
    }

    @Test
    fun `countersSummary reports current diagnostic counters`() {
        PlaybackDiagnostics.counter(PlaybackDiagnostics.streamOpens, "Audio", "open")
        PlaybackDiagnostics.counter(PlaybackDiagnostics.routeRebuilds, "Audio", "rebuild")
        PlaybackDiagnostics.counter(PlaybackDiagnostics.routeRebuilds, "Audio", "rebuild2")

        assertThat(PlaybackDiagnostics.countersSummary()).isEqualTo(
            "streamOpens=1 streamRestarts=0 routeRebuilds=2 nativeFallbacks=0 underrunFallbacks=0 gaplessReuses=0",
        )
    }
}
