package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinTreeQueueTest {
    private fun folders(size: Int, current: Int) =
        QueueFolders(size, current).let { listOf(it.played.toList(), it.playing.toList(), it.next.toList()) }

    @Test fun everySongIsInExactlyOneFolder() {
        assertThat(folders(4, 1)).isEqualTo(listOf(listOf(0), listOf(1), listOf(2, 3)))
        assertThat(folders(2, 0)).isEqualTo(listOf(emptyList(), listOf(0), listOf(1)))
        assertThat(folders(2, 1)).isEqualTo(listOf(listOf(0), listOf(1), emptyList<Int>()))
    }

    @Test fun nothingPlayingPutsAllSongsNext() {
        assertThat(folders(2, -1)).isEqualTo(listOf(emptyList(), emptyList(), listOf(0, 1)))
        assertThat(folders(0, 0)).isEqualTo(listOf(emptyList<Int>(), emptyList(), emptyList()))
    }
}
