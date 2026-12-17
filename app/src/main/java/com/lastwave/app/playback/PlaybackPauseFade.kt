package com.lastwave.app.playback

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Audio fades must keep advancing when an OEM suspends background UI animation frames. */
internal class PlaybackPauseFade(
    private val scope: CoroutineScope,
    private val onGain: (Float) -> Unit,
    private val onEnd: (completed: Boolean) -> Unit,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var job: Job? = null
    private var started = false
    private var ended = false

    fun start() {
        if (started || ended) return
        started = true
        job = scope.launch(start = CoroutineStart.LAZY) {
            val startedAtMs = nowMs()
            while (isActive) {
                val remainingMs = (450L - (nowMs() - startedAtMs).coerceAtLeast(0L)).coerceAtLeast(0L)
                if (remainingMs == 0L) {
                    end()
                    return@launch
                }
                onGain(remainingMs / 450f)
                delay(minOf(16L, remainingMs))
            }
        }
        job?.start()
    }

    fun end() = finish(completed = true)

    fun cancel() = finish(completed = false)

    private fun finish(completed: Boolean) {
        if (ended) return
        ended = true
        job?.cancel()
        job = null
        if (completed) onGain(0f)
        onEnd(completed)
    }
}
