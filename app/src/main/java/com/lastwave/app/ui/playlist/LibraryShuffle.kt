package com.lastwave.app.ui.playlist

import com.lastwave.app.data.generate.isLocalAudioPath
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.util.normalizedDiscoveryKey
import kotlin.random.Random

private fun PlayableTrack.songKey() = normalizedDiscoveryKey(title, artist)

// Prefer a playable on-device copy to a second entry for the same song online.
internal fun libraryCandidates(
    tracks: List<PlayableTrack>,
    online: Boolean,
    readable: (String) -> Boolean,
): List<PlayableTrack> {
    val songs = linkedMapOf<String, PlayableTrack>()
    val videos = hashSetOf<String>()
    for (track in tracks) {
        if (track.title.isBlank()) continue
        val url = track.playbackUrl
        val local = isLocalAudioPath(url)
        if (local && !readable(url!!)) continue
        if (!local && !online) continue
        val key = track.songKey()
        if (local) songs[key] = track
        else if (track.videoId.isNullOrBlank() || videos.add(track.videoId)) songs.putIfAbsent(key, track)
    }
    return songs.values.toList()
}

internal fun libraryStartIndex(tracks: List<PlayableTrack>, current: PlayableTrack?, random: Random = Random.Default): Int {
    if (tracks.isEmpty()) return -1
    val avoid = current?.songKey()
    val previous = if (avoid == null) -1 else tracks.indexOfFirst { it.songKey() == avoid }
    if (previous == -1 || tracks.size == 1) return random.nextInt(tracks.size)
    val next = random.nextInt(tracks.size - 1)
    return if (next < previous) next else next + 1
}
