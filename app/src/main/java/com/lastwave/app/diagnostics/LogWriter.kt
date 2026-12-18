package com.lastwave.app.diagnostics

import com.lastwave.app.diagnostics.core.LogFormatter
import com.lastwave.app.diagnostics.core.LogQueue
import com.lastwave.app.diagnostics.core.LogRecord
import com.lastwave.app.diagnostics.core.LogStore
import com.lastwave.app.diagnostics.core.LogTail
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

/**
 * The single thread that touches the log files.
 *
 * Everything funnels through one queue and one writer thread so that no caller
 * — least of all an audio callback — ever waits on disk. Records are written in
 * batches to keep the number of write syscalls down, and the flushed text is
 * mirrored into [tail] so a crash can report the lines that led up to it.
 *
 * When the queue overflows, the writer reports the loss as a warning rather
 * than letting a truncated log look complete.
 */
class LogWriter(
    private val store: LogStore,
    private val queue: LogQueue,
    private val tail: LogTail,
    private val formatter: LogFormatter = LogFormatter(),
) {

    companion object {
        /** Records per batch — enough to amortise the write without adding latency. */
        private const val BATCH_SIZE = 64

        /** How long a burst may collect after the first record, so it lands as one write. */
        private const val BATCH_WINDOW_MILLIS = 200L

        /** Upper bound on batches drained in a single flush so a log storm cannot spin forever. */
        private const val MAX_DRAIN_BATCHES = 64
    }

    @Volatile
    private var running = false

    private var worker: Thread? = null
    private val flushRequested = AtomicBoolean(false)
    private val wakeLock = ReentrantLock()
    private val wakeCondition = wakeLock.newCondition()

    fun start() {
        if (running) return
        running = true
        worker = Thread({ loop() }, "lastwave-log-writer").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
    }

    /**
     * Drains and writes everything queued right now, on the calling thread.
     *
     * Reserved for the crash path immediately before process termination.
     */
    fun flush() {
        synchronized(this) {
            drainAll()
            flushQuietly()
        }
    }

    private fun flushQuietly() {
        try {
            store.flush()
        } catch (_: IOException) {
            store.abandon()
        }
    }

    /**
     * Wakes the writer thread to drain queued records on its own thread without
     * blocking the caller. Used on lifecycle transitions so slow storage never
     * stalls the main thread.
     */
    fun requestFlush() {
        flushRequested.set(true)
        queue.wake()
        wakeLock.lock()
        try {
            wakeCondition.signalAll()
        } finally {
            wakeLock.unlock()
        }
    }

    // Parks while nothing is queued: a 200 ms poll-and-flush woke the CPU five
    // times a second for the life of the process.
    private fun loop() {
        try {
            while (running) {
                queue.awaitRecords { flushRequested.get() }
                if (!flushRequested.get()) {
                    wakeLock.lock()
                    try {
                        if (running && !flushRequested.get()) {
                            wakeCondition.await(BATCH_WINDOW_MILLIS, TimeUnit.MILLISECONDS)
                        }
                    } finally {
                        wakeLock.unlock()
                    }
                }
                val drainingAll = flushRequested.getAndSet(false)
                synchronized(this) {
                    if (drainingAll) {
                        drainAll()
                    } else {
                        writeAvailable()
                    }
                    flushQuietly()
                }
            }
        } catch (_: InterruptedException) {
        }
    }

    /** Drains all queued batches up to [MAX_DRAIN_BATCHES]. Caller must hold the monitor. */
    private fun drainAll() {
        var batches = 0
        while (batches < MAX_DRAIN_BATCHES && writeAvailable()) {
            batches++
        }
    }

    /** Writes up to one batch of queued records. Caller must hold the monitor. */
    private fun writeAvailable(): Boolean {
        val batch = queue.drain(BATCH_SIZE)
        if (batch.isEmpty()) {
            reportDropsIfAny()
            return false
        }
        // One append per batch: formatting each record once and flushing once,
        // instead of a separate formatted copy and flush for every record.
        // A full disk or a vanished log directory must cost this batch, not the process:
        // an IOException here used to kill the writer thread and crash the app.
        appendQuietly(batch) { lines -> tail.add(lines.first()) }
        reportDropsIfAny()
        return batch.size == BATCH_SIZE
    }

    /**
     * Surfaces a burst of dropped records once, rather than logging a warning
     * for every drop while already overloaded.
     */
    private fun reportDropsIfAny() {
        val dropped = queue.takeDroppedCount()
        if (dropped <= 0) return
        val notice = LogRecord(
            epochMillis = System.currentTimeMillis(),
            level = com.lastwave.app.diagnostics.core.LogLevel.WARN,
            tag = "LogWriter",
            threadName = Thread.currentThread().name,
            message = "Dropped $dropped log record(s) under load; the log is incomplete",
        )
        formatter.lines(notice).first().let { tail.add(it) }
        appendQuietly(listOf(notice))
    }

    /** A failed write costs these records, never the writer thread. */
    private fun appendQuietly(records: List<LogRecord>, onLines: (List<String>) -> Unit = {}) {
        try {
            store.append(records, onLines)
        } catch (_: IOException) {
            store.abandon()
        }
    }
}