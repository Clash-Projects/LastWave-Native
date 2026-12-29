package com.lastwave.app.ui.playlist

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.PlayableTrack
import kotlin.random.Random
import org.junit.Test

class LibraryShuffleTest {
    @Test fun fullLibraryFavorsReadableLocalCopiesAndResamplesWithoutRepeats() {
        val song = PlayableTrack("One", "Artist", videoId = "1")
        val local = song.copy(videoId = null, playbackUrl = "/one.mp3")
        val songs = listOf(song, song, local, PlayableTrack("Two", "Artist"), PlayableTrack("Three", "Artist"),
            PlayableTrack("Gone", "Artist", playbackUrl = "/gone"))
        val queue = libraryCandidates(songs, true) { it != "/gone" }
        assertThat(queue).hasSize(3)
        assertThat(libraryCandidates(songs, false) { it != "/gone" }).containsExactly(local)
        val random = Random(12)
        val starts = List(30) { libraryStartIndex(queue, song, random) }
        assertThat(starts.toSet()).containsExactly(1, 2)
        assertThat(libraryStartIndex(emptyList(), null)).isEqualTo(-1)
        assertThat(libraryStartIndex(listOf(local), song)).isEqualTo(0)
    }
}
