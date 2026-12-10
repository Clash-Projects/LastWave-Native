package com.lastwave.app.diagnostics

import android.content.Context
import java.io.File
import java.io.Writer
import java.util.Locale

/**
 * Streams this process's logcat, every tag and level, into rotating files for the whole
 * life of the process.
 *
 * The system's logcat ring buffer is small and shared: one OnePlus diagnostics export
 * held only its last two minutes, so the lines that explained a mid-song reload had
 * already rotated out. Recording as it happens keeps them, and the files outlive the
 * process, so a crash or system kill still shows its lead-up after the restart.
 */
object LogcatRecorder {
    private const val DIRECTORY = "diagnostics/logcat"
    private const val MAX_FILE_BYTES = 1L shl 20

    /** A few hours of normal use at the ~40 KB a minute one real export showed. */
    private const val KEEP_FILES = 6

    /** A logcat that dies this often without output is refused on this ROM; stop retrying. */
    private const val MAX_EMPTY_RUNS = 3
    private const val RESTART_DELAY_MS = 5_000L

    @Volatile
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val dir = File(context.filesDir, DIRECTORY)
        Thread({ record(dir) }, "lastwave-logcat").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    /** Retained recordings, oldest first; earlier launches included. */
    fun files(context: Context): List<File> =
        File(context.filesDir, DIRECTORY).listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()

    private fun record(dir: File) {
        val pid = android.os.Process.myPid()
        var resumed = false
        var emptyRuns = 0
        while (emptyRuns < MAX_EMPTY_RUNS) {
            val lines = runCatching {
                dir.mkdirs()
                // A restart resumes from the newest line instead of replaying the whole buffer.
                val args = listOf("logcat", "-v", "threadtime", "--pid", "$pid") +
                    if (resumed) listOf("-T", "1") else emptyList()
                val process = ProcessBuilder(args).redirectErrorStream(true).start()
                try {
                    copy(process.inputStream.bufferedReader(), dir, pid)
                } finally {
                    process.destroy()
                }
            }.getOrDefault(0)
            resumed = true
            emptyRuns = if (lines == 0) emptyRuns + 1 else 0
            Thread.sleep(RESTART_DELAY_MS)
        }
        AppLog.w("LogcatRecorder", "logcat unavailable; continuous log recording stopped")
    }

    /** Copies until logcat exits; returns the number of lines written. */
    internal fun copy(reader: java.io.BufferedReader, dir: File, pid: Int): Int {
        var lines = 0
        var out: Writer? = null
        var bytes = 0L
        try {
            while (true) {
                val line = reader.readLine() ?: break
                if (out == null || bytes >= MAX_FILE_BYTES) {
                    out?.close()
                    out = newFile(dir, pid).bufferedWriter()
                    bytes = 0L
                }
                out.write(line)
                out.write('\n'.code)
                bytes += line.length + 1
                lines++
                // Flush whenever logcat goes quiet, so a crash loses at most the current burst.
                if (!reader.ready()) out.flush()
            }
        } finally {
            out?.close()
        }
        return lines
    }

    private fun newFile(dir: File, pid: Int): File {
        dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.name }
            ?.drop(KEEP_FILES - 1)?.forEach { it.delete() }
        // Zero-padded time first, so name order is time order; bumped past a same-millisecond rotation.
        var at = System.currentTimeMillis()
        while (true) {
            val file = File(dir, String.format(Locale.US, "logcat-%013d-pid%d.txt", at, pid))
            if (!file.exists()) return file
            at++
        }
    }
}
