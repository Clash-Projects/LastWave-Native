package com.lastwave.app.ui.playlist

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import com.lastwave.app.data.generate.isLocalAudioPath
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.util.normalizedDiscoveryKey
import kotlin.random.Random

private fun PlayableTrack.songKey() = normalizedDiscoveryKey(title, artist)

// Random access into the unfiltered library without converting every song to a player item.
internal class LibraryPool {
    private val ends = mutableListOf<Int>()
    private val sources = mutableListOf<(Int) -> PlayableTrack>()
    val size get() = ends.lastOrNull() ?: 0

    fun add(count: Int, at: (Int) -> PlayableTrack) {
        if (count == 0) return
        ends.add(size + count)
        sources.add(at)
    }

    operator fun get(index: Int): PlayableTrack {
        val result = ends.binarySearch(index + 1)
        val source = if (result < 0) result.inv() else result
        return sources[source](index - if (source == 0) 0 else ends[source - 1])
    }
}

// Sparse Fisher-Yates: only resolve and probe rows as they are drawn, without replacement.
internal fun libraryCandidates(
    tracks: LibraryPool,
    online: Boolean,
    random: Random = Random.Default,
    readable: (String) -> Boolean,
): List<PlayableTrack> {
    val swaps = mutableMapOf<Int, Int>()
    val songs = linkedMapOf<String, PlayableTrack>()
    val videos = hashSetOf<String>()
    val paths = hashSetOf<String>()
    var remaining = tracks.size
    while (remaining > 0 && songs.size < 50) {
        val slot = random.nextInt(remaining)
        val index = swaps.remove(slot) ?: slot
        remaining--
        if (slot != remaining) swaps[slot] = swaps.remove(remaining) ?: remaining
        val track = tracks[index]
        if (track.title.isBlank()) continue
        val url = track.playbackUrl
        if (isLocalAudioPath(url)) {
            if (paths.add(url!!) && readable(url)) songs[track.songKey()] = track
        } else if (online && (track.videoId.isNullOrBlank() || videos.add(track.videoId))) {
            songs.putIfAbsent(track.songKey(), track)
        }
    }
    return songs.values.toList()
}

internal class LibraryShuffle(private val scope: CoroutineScope) {
    private var job: Job? = null

    fun start(load: suspend () -> List<PlayableTrack>, play: (List<PlayableTrack>) -> Unit) {
        job?.cancel()
        job = scope.launch {
            val tracks = load()
            ensureActive()
            play(tracks)
        }
    }
}

internal fun libraryStartIndex(tracks: List<PlayableTrack>, current: PlayableTrack?, random: Random = Random.Default): Int {
    if (tracks.isEmpty()) return -1
    val avoid = current?.songKey()
    val previous = if (avoid == null) -1 else tracks.indexOfFirst { it.songKey() == avoid }
    if (previous == -1 || tracks.size == 1) return random.nextInt(tracks.size)
    val next = random.nextInt(tracks.size - 1)
    return if (next < previous) next else next + 1
}
