package com.lastwave.app.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Crossfades an overlap hot-swap from [live] to [standby] while keeping
 * [live] tracked as the outgoing deck so focus loss, pause, cancel, and
 * release all act on both decks immediately.
 */
@UnstableApi
internal class HotSwapFade(
    private val scope: CoroutineScope,
    private val standby: ExoPlayer,
    private val live: ExoPlayer,
    private val steps: Int,
    private val stepMs: Long,
    private val appVolume: () -> Float,
    private val isActiveDeck: (ExoPlayer) -> Boolean,
    private val getOutgoing: () -> ExoPlayer?,
    private val setOutgoing: (ExoPlayer?) -> Unit,
    private val setHotSwapActive: (Boolean) -> Unit,
    private val onComplete: (cancelled: Boolean) -> Unit = {},
) {
    private var job: Job? = null
    private var finished = false

    fun start() {
        if (job != null || finished) return
        setOutgoing(live)
        val fadeJob = scope.launch(start = CoroutineStart.LAZY) {
            val targetVolume = appVolume()
            var cancelled = false
            try {
                // Linear gains: both sides carry the same audio, so they sum to constant level.
                for (step in 1..steps) {
                    val progress = step.toFloat() / steps
                    standby.volume = targetVolume * progress
                    live.volume = targetVolume * (1f - progress)
                    delay(stepMs)
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                if (!finished) {
                    finished = true
                    job = null
                    if (getOutgoing() === live) {
                        setOutgoing(null)
                        runCatching { live.stop() }
                        runCatching { live.clearMediaItems() }
                    }
                    if (!cancelled && isActiveDeck(standby)) {
                        runCatching { standby.volume = appVolume() }
                        runCatching { standby.setSeekParameters(SeekParameters.EXACT) }
                    }
                    setHotSwapActive(false)
                    onComplete(cancelled)
                }
            }
        }
        job = fadeJob
        fadeJob.start()
    }

    fun cancel() {
        if (finished) return
        finished = true
        val toCancel = job
        job = null
        toCancel?.cancel()
        if (getOutgoing() === live) {
            setOutgoing(null)
            runCatching { live.stop() }
            runCatching { live.clearMediaItems() }
        }
        setHotSwapActive(false)
        onComplete(true)
    }
}
