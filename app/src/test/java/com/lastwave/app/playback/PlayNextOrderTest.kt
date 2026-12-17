package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayNextOrderTest {
    @Test
    fun insertedSectionPlaysAfterCurrentInOrderWithShuffleEnabled() {
        val order = playOrderWithInsertedNext(listOf(3, 1, 4, 0, 2), currentIndex = 1, insertionIndex = 2, count = 3)
        assertThat(order).containsExactly(6, 1, 2, 3, 4, 7, 0, 5).inOrder()
    }

    @Test
    fun firstSectionInEmptyQueueKeepsItsOrder() {
        assertThat(playOrderWithInsertedNext(emptyList(), -1, 0, 3)).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun successiveAddsPlayInOrderBeforeAlbumResumes() {
        val queue = mutableListOf("album 1", "album 2", "album 3")
        fun add(current: Int, title: String, playNext: Boolean = false) {
            val anchor = manualQueueAnchor(current, queue.indices.toList(), playNext) {
                queue[it].startsWith("pick")
            }
            queue.add(anchor + 1, title)
        }
        add(0, "pick A")
        add(0, "pick B")
        add(0, "pick urgent", playNext = true)
        add(2, "pick C") // Pick A is playing.
        assertThat(queue).containsExactly(
            "album 1", "pick urgent", "pick A", "pick B", "pick C", "album 2", "album 3",
        ).inOrder()
    }

    @Test
    fun shuffledInsertFollowsPendingPicksInPlaybackOrder() {
        val order = listOf(3, 4, 1, 0, 2)
        val anchor = manualQueueAnchor(4, order, playNext = false) { it == 1 }
        assertThat(anchor).isEqualTo(1)
        assertThat(playOrderWithInsertedNext(order, anchor, anchor + 1, 2))
            .containsExactly(5, 6, 1, 2, 3, 0, 4).inOrder()
    }
}
