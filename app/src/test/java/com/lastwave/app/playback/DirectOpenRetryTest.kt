package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DirectOpenRetryTest {
    private val waits = mutableListOf<Long>()
    private val retry = DirectOpenRetry(sleep = { waits += it })

    private fun openOnce(results: List<String?>, key: String = FLAC): Pair<String?, Int> {
        var tries = 0
        val opened = retry.open(key, stillWanted = { true }) { results.getOrNull(tries++) }
        return opened to tries
    }

    @Test
    fun `a slot still busy from the previous song is retried after a wait`() {
        assertThat(openOnce(listOf(null, "direct"))).isEqualTo("direct" to 2)
        assertThat(waits).containsExactly(100L)
        assertThat(retry.anyRefused("WIRED|")).isFalse()
    }

    @Test
    fun `a free slot opens without waiting`() {
        assertThat(openOnce(listOf("direct"))).isEqualTo("direct" to 1)
        assertThat(waits).isEmpty()
    }

    @Test
    fun `one refused song does not block the next one`() {
        assertThat(openOnce(emptyList()).first).isNull()
        assertThat(retry.isBlocked(FLAC)).isFalse()
        assertThat(openOnce(listOf("direct")).first).isEqualTo("direct")
    }

    @Test
    fun `a format refused on every song is blocked until cleared`() {
        repeat(DirectOpenRetry.MAX_REFUSALS) { openOnce(emptyList()) }
        assertThat(retry.isBlocked(FLAC)).isTrue()
        assertThat(retry.isBlocked(OPUS)).isFalse()

        retry.clear()
        assertThat(retry.isBlocked(FLAC)).isFalse()
    }

    @Test
    fun `a success forgets earlier refusals`() {
        repeat(DirectOpenRetry.MAX_REFUSALS - 1) { openOnce(emptyList()) }
        openOnce(listOf("direct"))
        openOnce(emptyList())
        assertThat(retry.isBlocked(FLAC)).isFalse()
    }

    @Test
    fun `refusals around an accepted MMAP open do not add up`() {
        repeat(DirectOpenRetry.MAX_REFUSALS - 1) { assertThat(retry.refuse(MMAP)).isFalse() }
        retry.accept(MMAP)
        assertThat(retry.refuse(MMAP)).isFalse()
    }

    @Test
    fun `turning the feature off stops the retries and is not a refusal`() {
        var wanted = true
        val opened = retry.open<String>(FLAC, stillWanted = { wanted }) {
            wanted = false
            null
        }
        assertThat(opened).isNull()
        assertThat(waits).hasSize(1)
        assertThat(retry.anyRefused("WIRED|")).isFalse()
    }

    private companion object {
        const val FLAC = "WIRED|44100|2"
        const val OPUS = "WIRED|48000|2"
        const val MMAP = "mmap|44100/2"
    }
}
