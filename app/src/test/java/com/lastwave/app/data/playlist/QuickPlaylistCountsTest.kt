package com.lastwave.app.data.playlist

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuickPlaylistCountsTest {

    @Test
    fun `the third add to one playlist promotes it, and only that add`() {
        var counts = emptyMap<Long, Int>()
        val promotions = (1..5).map {
            val (next, promoted) = QuickPlaylistCounts.record(counts, 7L)
            counts = next
            promoted
        }
        assertThat(promotions).containsExactly(false, false, true, false, false).inOrder()
    }

    @Test
    fun `adds to different playlists are counted separately`() {
        var counts = emptyMap<Long, Int>()
        listOf(1L, 2L, 1L, 2L).forEach { counts = QuickPlaylistCounts.record(counts, it).first }
        assertThat(QuickPlaylistCounts.record(counts, 1L).second).isTrue()
    }

    @Test
    fun `counts survive a round trip, including YouTube Music ids which are negative`() {
        val counts = mapOf(12L to 2, -987654321L to 1)
        assertThat(QuickPlaylistCounts.decode(QuickPlaylistCounts.encode(counts))).isEqualTo(counts)
    }

    @Test
    fun `missing or corrupt storage decodes to nothing`() {
        assertThat(QuickPlaylistCounts.decode(null)).isEmpty()
        assertThat(QuickPlaylistCounts.decode("garbage,1:x,:2")).isEmpty()
    }
}
