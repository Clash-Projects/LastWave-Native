package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.PlayableTrack
import org.junit.Test

class SkinQueueViewTest {
    private fun song(id: String) = PlayableTrack(title = id, artist = "x", videoId = id)

    @Test fun repeatedSongsGetTheirOwnKeys() {
        assertThat(queueKeys(listOf(song("a"), song("b"), song("a")))).containsExactly("a#0", "b#0", "a#1").inOrder()
    }

    @Test fun aLimitStartsAtThePlayingSong() {
        assertThat(queueWindow(10, 4, 0)).isEqualTo(0..9)
        assertThat(queueWindow(10, 4, 3)).isEqualTo(4..6)
        assertThat(queueWindow(10, 9, 3)).isEqualTo(9..9)
        assertThat(queueWindow(3, -1, 2)).isEqualTo(0..1)
        assertThat(queueWindow(0, -1, 2).toList()).isEmpty()
    }

    @Test fun aSongMovesOnlyPastTheMiddleOfAnother() {
        val rows = listOf(QueueSlot(3, 0, 100), QueueSlot(4, 100, 100), QueueSlot(5, 200, 100))
        assertThat(dropTarget(4, 150f, rows)).isNull()
        assertThat(dropTarget(4, 240f, rows)).isNull()
        assertThat(dropTarget(4, 260f, rows)).isEqualTo(5)
        assertThat(dropTarget(4, 60f, rows)).isNull()
        assertThat(dropTarget(4, 40f, rows)).isEqualTo(3)
    }
}
