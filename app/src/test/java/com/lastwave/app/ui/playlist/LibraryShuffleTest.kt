package com.lastwave.app.ui.playlist

import com.lastwave.app.playback.ListPlaybackState
import com.lastwave.app.playback.PersistedPlaybackSession
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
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

    @Test fun provenanceFollowsChosenEntryAcrossDedupPlaybackAndRestore() {
        val first = PlayableTrack("Same", "Band", videoId = "video", libraryOrigin = "yt:17")
        val local = PlayableTrack("On disk", "Band", playbackUrl = "/songs/a", libraryOrigin = "saved:15")
        val download = local.copy(playbackUrl = "/download/a", libraryOrigin = DOWNLOAD_ORIGIN)
        val candidates = listOf(first, first.copy(libraryOrigin = "yt:32"), local, download,
            local.copy(title = "Folder", playbackUrl = "/songs/b", libraryOrigin = "offline:4"),
            local.copy(title = "Other", playbackUrl = "/songs/c"),
            first.copy(title = "New", videoId = null, libraryOrigin = "spotify:5"))
        val pool = LibraryPool().apply { add(candidates.size, candidates::get) }
        repeat(8) { seed ->
            val selected = libraryCandidates(pool, true, Random(seed)) { true }
            assertThat(selected).containsExactly(first, download, candidates[4], candidates[5], candidates[6])
            val session = PersistedPlaybackSession(queue = selected, currentIndex = 0, positionMs = 1,
                sourceLabel = "Shuffle library", shuffleEnabled = true)
            val restored = Json.decodeFromString<PersistedPlaybackSession>(Json.encodeToString(session))
            for (song in restored.queue) {
                val playing = ListPlaybackState(song, restored.sourceLabel, true)
                val marked = candidates.mapNotNull { it.libraryOrigin }.distinct().filter {
                    playing.playingFrom(it, "Same title", "Shuffle library")
                }
                assertThat(marked).isEqualTo(listOf(song.libraryOrigin))
                assertThat(playing.copy(isPlaying = false).playingFrom("yt:17", "Same title", "Shuffle library")).isFalse()
                assertThat(playing.copy(sourceLabel = "Elsewhere").playingFrom("yt:17", "Same title", "Shuffle library")).isFalse()
                assertThat(playing.copy(sourceLabel = "Same title").playingFrom("saved:7", "Same title", "Shuffle library")).isTrue()
            }
        }
        val old = Json.decodeFromString<PlayableTrack>("""{"title":"Old","artist":"Band"}""")
        assertThat(ListPlaybackState(old, "Shuffle library", true).playingFrom("yt:17", "Old", "Shuffle library")).isFalse()
        assertThat(libraryCandidates(pool, false) { !it.startsWith("/download") })
            .containsExactly(local, candidates[4], candidates[5])
    }
}
