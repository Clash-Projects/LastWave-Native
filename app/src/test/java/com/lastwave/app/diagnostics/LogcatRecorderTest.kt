package com.lastwave.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogcatRecorderTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun logcat(lines: Int) =
        (1..lines).joinToString("\n") { "line $it ".padEnd(500, 'x') }.reader().buffered()

    @Test
    fun `every line is kept and files rotate at about a megabyte`() {
        val dir = temp.newFolder()
        assertEquals(5_000, LogcatRecorder.copy(logcat(5_000), dir, pid = 7))

        val files = dir.listFiles()!!.sortedBy { it.name }
        assertEquals(3, files.size) // ~2.5 MB of output
        val kept = files.flatMap { it.readLines() }
        assertEquals(5_000, kept.size)
        assertEquals("line 1 ", kept.first().take(7))
        assertEquals("line 5000 ", kept.last().take(10))
    }

    @Test
    fun `only the newest recordings are retained`() {
        val dir = temp.newFolder()
        // ~10 MB: far more than the retention, so the oldest files are pruned.
        LogcatRecorder.copy(logcat(20_000), dir, pid = 7)

        val files = dir.listFiles()!!.sortedBy { it.name }
        assertEquals(6, files.size)
        assertEquals("line 20000 ", files.last().readLines().last().take(11))
    }
}
