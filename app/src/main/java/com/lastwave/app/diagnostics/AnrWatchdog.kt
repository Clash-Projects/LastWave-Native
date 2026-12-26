package com.lastwave.app.diagnostics

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Watches for the main thread stalling long enough to be an ANR.
 *
 * A handler post is a canary: if the main looper cannot run a trivial runnable
 * within [thresholdMillis], the thread is blocked. Android's own ANR machinery
 * then produces a system trace, but by then the evidence is gone and often the
 * user never sends anything. Capturing the main thread's stack *at the moment of
 * the stall* is what makes the report actionable.
 *
 * The watchdog deliberately does not kill the process — deciding that is
 * Android's job, not ours. It also re-arms only after the main thread responds,
 * so one stall yields one report rather than one per second.
 *
 * False positives are possible during genuinely heavy main-thread work. Each
 * report therefore records how long the stall lasted, so a reader can judge
 * whether it was a deadlock or simply slow work.
 */
class AnrWatchdog(
    private val thresholdMillis: Long = DEFAULT_THRESHOLD_MILLIS,
    private val pollMillis: Long = DEFAULT_POLL_MILLIS,
    private val onStall: (stalledMillis: Long, mainThreadStack: Array<StackTraceElement>) -> Unit,
) {

    companion object {
        /** Matches Android's input-dispatch ANR limit (10s) and [MainThreadStallReport.MIN_ACTIONABLE_STALL_MS]. */
        const val DEFAULT_THRESHOLD_MILLIS = 10_000L
        private const val DEFAULT_POLL_MILLIS = 1_000L
        private const val CHECK_GRANULARITY_MILLIS = 50L
        private const val MAX_COUNTED_SLEEP_MILLIS = 500L

        /**
         * How much of a [CHECK_GRANULARITY_MILLIS] sleep counts as waiting for the main thread.
         * A far longer one means Android had the whole process frozen in the background, which
         * used to be reported as a stall of the main thread.
         */
        internal fun countedWait(sleptMillis: Long): Long = sleptMillis.coerceAtMost(MAX_COUNTED_SLEEP_MILLIS)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var responded = true

    @Volatile
    private var running = false

    private var worker: Thread? = null

    fun start() {
        if (running) return
        running = true
        worker = Thread({ watch() }, "lastwave-anr-watchdog").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
    }

    private fun watch() {
        while (running) {
            responded = false
            mainHandler.post { responded = true }

            var waited = 0L
            while (running && !responded && waited < thresholdMillis) {
                val sleptFrom = SystemClock.uptimeMillis()
                try {
                    Thread.sleep(CHECK_GRANULARITY_MILLIS)
                } catch (_: InterruptedException) {
                    return
                }
                waited += countedWait(SystemClock.uptimeMillis() - sleptFrom)
            }

            if (running && !responded) {
                runCatching {
                    onStall(
                        waited,
                        Looper.getMainLooper().thread.stackTrace,
                    )
                }
                // One stall, one report: the canary posted above is still queued,
                // so wait for the main thread to run it before arming a new check.
                while (running && !responded) {
                    try {
                        Thread.sleep(CHECK_GRANULARITY_MILLIS)
                    } catch (_: InterruptedException) {
                        return
                    }
                }
            }

            try {
                Thread.sleep(pollMillis)
            } catch (_: InterruptedException) {
                return
            }
        }
    }
}