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
    fun secondSwipedSongPlaysAfterTheFirstWithShuffleEnabled() {
        // Current is 1, the first swiped song is 2; the new one goes behind it.
        val order = playOrderWithInsertedNext(listOf(3, 1, 2, 0), currentIndex = 2, insertionIndex = 3, count = 1)
        assertThat(order).containsExactly(4, 1, 2, 3, 0).inOrder()
    }
}
