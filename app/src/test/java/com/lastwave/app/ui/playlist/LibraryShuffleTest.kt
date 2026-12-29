package com.lastwave.app.ui.playlist

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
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
        val pool = LibraryPool().apply { add(songs.size, songs::get) }
        val queue = libraryCandidates(pool, true) { it != "/gone" }
        assertThat(queue).hasSize(3)
        assertThat(libraryCandidates(pool, false) { it != "/gone" }).containsExactly(local)
        val random = Random(12)
        val starts = List(30) { libraryStartIndex(queue, song, random) }
        assertThat(starts.map { queue[it].title }.toSet()).containsExactly("Two", "Three")
        assertThat(libraryStartIndex(emptyList(), null)).isEqualTo(-1)
        assertThat(libraryStartIndex(listOf(local), song)).isEqualTo(0)
    }

    @Test fun largeLibraryOnlyResolvesFiftyRandomRowsAcrossSources() {
        var reads = 0
        val pool = LibraryPool().apply {
            for (source in 1..8) add(5000) { reads++; PlayableTrack("Track $it", "Band $source") }
        }
        val first = libraryCandidates(pool, true, Random(17)) { true }
        assertThat(first.distinct()).hasSize(50)
        assertThat(first.map { it.artist }.distinct().size).isGreaterThan(4)
        assertThat(reads).isEqualTo(50)
        assertThat(libraryCandidates(pool, true, Random(34)) { true }).isNotEqualTo(first)
    }

    @Test fun rapidTapsOnlyPlayNewestSample() = runTest {
        val shuffle = LibraryShuffle(this)
        val played = mutableListOf<String>()
        repeat(3) { tap ->
            shuffle.start({ delay(100); listOf(PlayableTrack("$tap", "Band")) }) { played.add(it.single().title) }
            yield()
        }
        delay(200)
        assertThat(played).containsExactly("2")
    }
}
