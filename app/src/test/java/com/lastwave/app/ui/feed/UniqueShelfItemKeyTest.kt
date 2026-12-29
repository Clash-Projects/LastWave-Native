package com.lastwave.app.ui.feed

import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UniqueShelfItemKeyTest {
    private fun track(id: String) = HomeShelfItem.Track(YouTubeMusicTrack(id, "T", "A"))

    @Test
    fun firstOccurrenceKeepsPlainKey() {
        val items = listOf(track("a"), track("b"))
        assertEquals("t_a", uniqueShelfItemKey(items, 0))
        assertEquals("t_b", uniqueShelfItemKey(items, 1))
    }

    @Test
    fun repeatedItemGetsDistinctKey() {
        val items = listOf(track("a"), track("b"), track("a"))
        assertEquals("t_a", uniqueShelfItemKey(items, 0))
        assertNotEquals(uniqueShelfItemKey(items, 0), uniqueShelfItemKey(items, 2))
    }
}
