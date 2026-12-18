package com.lastwave.app.diagnostics

import com.lastwave.app.diagnostics.core.LogLevel
import com.lastwave.app.diagnostics.core.LogQueue
import com.lastwave.app.diagnostics.core.LogRecord
import com.lastwave.app.diagnostics.core.LogStore
import com.lastwave.app.diagnostics.core.LogTail
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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
    fun `writing resumes once the directory is usable again`() {
        val dir = File(temp.root, "logs")
        val store = LogStore(dir)
        val queue = LogQueue(capacity = 16)
        val writer = LogWriter(store, queue, LogTail())

        queue.offer(record("first"))
        writer.flush()
        dir.deleteRecursively()
        queue.offer(record("second"))
        writer.flush()
        queue.offer(record("third"))
        writer.flush()

        assertTrue(store.files().any { it.readText().contains("third") })
    }
}
