package com.lastwave.app.ui.player

import kotlin.math.abs
import kotlin.math.exp

/** A bounded playhead predictor; sample receipt and frame times use the same monotonic clock. */
internal class LyricsPlaybackClock(initialPositionMs: Long, initialNanos: Long) {
    private var sampleMs = initialPositionMs.toDouble()
    private var sampleNanos = initialNanos
    private var displayMs = sampleMs
    private var frameNanos = initialNanos
    private var playing = false
    private var speed = 1.0
    private var pendingSeekUntilNanos = 0L
    private var pendingSeekToleranceMs = 120.0

    fun observe(positionMs: Long, receivedNanos: Long) {
        // The last queued player tick can arrive after a tap has already moved the lyrics.
        if (pendingSeekUntilNanos > 0L) {
            if (receivedNanos < pendingSeekUntilNanos &&
                abs(positionMs - target(receivedNanos)) > pendingSeekToleranceMs
            ) return
            pendingSeekUntilNanos = 0L
        }
        // A duration-only emission must not make a stalled playhead look alive.
        if (positionMs.toDouble() == sampleMs) return
        val discontinuity = abs(positionMs - target(receivedNanos)) > 300.0 || positionMs < sampleMs - 50.0
        sampleMs = positionMs.toDouble()
        sampleNanos = receivedNanos
        if (!playing || discontinuity) {
            // A final coarse pause sample may trail the frame we just froze by a few ms.
            displayMs = if (discontinuity) sampleMs else maxOf(displayMs, sampleMs)
            frameNanos = receivedNanos
        }
    }

    fun setPlayback(isPlaying: Boolean, playbackSpeed: Float, nowNanos: Long) {
        val rate = playbackSpeed.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: 1.0
        if (playing == isPlaying && speed == rate) return
        if (playing) frame(nowNanos)
        if (isPlaying && !playing) {
            // Rebase after pause/background time instead of extrapolating through it.
            displayMs = maxOf(displayMs, sampleMs)
            sampleNanos = nowNanos
        } else if (playing && isPlaying) {
            sampleMs = target(nowNanos)
            sampleNanos = nowNanos
        }
        playing = isPlaying
        speed = rate
        frameNanos = nowNanos
    }

    fun seek(positionMs: Long, nowNanos: Long) {
        pendingSeekToleranceMs = (abs(positionMs - sampleMs) * 0.4).coerceIn(8.0, 120.0)
        pendingSeekUntilNanos = nowNanos + 250_000_000L
        sampleMs = positionMs.toDouble()
        displayMs = sampleMs
        sampleNanos = nowNanos
        frameNanos = nowNanos
    }

    fun frame(nowNanos: Long): Long {
        if (!playing) return displayMs.toLong()
        val now = maxOf(nowNanos, frameNanos)
        val dtMs = (now - frameNanos) / 1_000_000.0
        frameNanos = now
        val predicted = displayMs + dtMs * speed
        val correction = 1.0 - exp(-dtMs / 120.0)
        val corrected = predicted + (target(now) - predicted) * correction
        // The old predictor capped only its target, so display kept creeping ahead during stalls.
        displayMs = maxOf(displayMs, minOf(sampleMs + 250.0 * speed, corrected))
        return displayMs.toLong()
    }

    private fun target(nowNanos: Long): Double = sampleMs +
        if (playing) ((nowNanos - sampleNanos) / 1_000_000.0).coerceIn(0.0, 250.0) * speed else 0.0
}
