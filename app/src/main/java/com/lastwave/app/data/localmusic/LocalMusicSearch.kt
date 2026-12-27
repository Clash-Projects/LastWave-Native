package com.lastwave.app.data.localmusic

import com.lastwave.app.data.generate.GeneratedTrack

internal class LocalMusicSearch(query: String) {
    private val term = query.trim()
    val isEmpty: Boolean get() = term.isEmpty()

    fun matches(track: GeneratedTrack): Boolean = matches(track.name, track.artist, track.album)

    fun matches(first: String, second: String? = null, third: String? = null): Boolean =
        first.contains(term, ignoreCase = true) ||
            second?.contains(term, ignoreCase = true) == true ||
            third?.contains(term, ignoreCase = true) == true
}
