package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlendHistoryTest {
    @Test
    fun localAndScrobblerHistoryTakeTurnsAndTheLocalCopyWins() {
        val playable = GeneratedTrack("B", "Artist", url = "https://music.youtube.com/watch?v=abcdefghijk")
        val blended = blendHistory(
            local = listOf(GeneratedTrack("A", "Artist"), GeneratedTrack("X", "Artist"), playable),
            scrobblers = listOf(listOf(GeneratedTrack("B", "Artist"), GeneratedTrack("C", "Artist")), emptyList()),
        )
        assertThat(blended.map { it.name }).containsExactly("A", "B", "X", "C").inOrder()
        assertThat(blended[1]).isEqualTo(playable)
    }
}
