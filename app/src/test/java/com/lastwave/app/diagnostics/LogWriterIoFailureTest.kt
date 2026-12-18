package com.lastwave.app.diagnostics

import com.lastwave.app.diagnostics.core.LogLevel
import com.lastwave.app.diagnostics.core.LogQueue
import com.lastwave.app.diagnostics.core.LogRecord
import com.lastwave.app.diagnostics.core.LogStore
import com.lastwave.app.diagnostics.core.LogTail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogWriterIoFailureTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun record(message: String) = LogRecord(1_790_951_465_123L, LogLevel.WARN, "Tag", "main", message)

    @Test
    fun `an unwritable log directory drops the batch instead of throwing`() {
        // A regular file where the directory should be: mkdirs and createNewFile both fail.
        val blocked = temp.newFile("logs")
        val queue = LogQueue(capacity = 16)
        val writer = LogWriter(LogStore(blocked), queue, LogTail())
        queue.offer(record("lost"))

        writer.flush()
    }

    @Test
    fun `an unwritable log directory also survives the dropped-records notice`() {
        val blocked = temp.newFile("logs")
        val queue = LogQueue(capacity = 1)
        val writer = LogWriter(LogStore(blocked), queue, LogTail())
        queue.offer(record("kept"))
        queue.offer(record("dropped"))

        writer.flush()
    }
}
