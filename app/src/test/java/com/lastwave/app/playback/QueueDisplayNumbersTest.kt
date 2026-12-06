package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QueueDisplayNumbersTest {
    @Test fun shuffledSongsKeepTheirOriginalNumbers() {
        val original = (1..30).map { "song$it" }
        val shuffled = listOf(original[14], original[0], original[29])
        assertThat(queueDisplayNumbers(shuffled, original)).containsExactly(15, 1, 30).inOrder()
    }

    @Test fun duplicatesAndNewSongsHaveSeparateNumbers() {
        assertThat(queueDisplayNumbers(listOf("b", "a", "a", "new"), listOf("a", "b", "a")))
            .containsExactly(2, 1, 3, 4).inOrder()
    }

    @Test fun normalQueueUsesCurrentPositions() {
        assertThat(queueDisplayNumbers(listOf("b", "a"), null)).containsExactly(1, 2).inOrder()
    }
}
