package com.lastwave.app.data.dj

import com.lastwave.app.playback.PlayableTrack

/** What the listener asked the DJ for. */
sealed interface DjRequest {
    val label: String

    data object Auto : DjRequest { override val label = "Pick for me" }
    data class Genre(val name: String) : DjRequest { override val label get() = name }
    data class Era(val fromYear: Int, val toYear: Int, override val label: String) : DjRequest
    data object Tops : DjRequest { override val label = "My tops" }
    data class Mood(val name: String) : DjRequest { override val label get() = name }
    data class Song(val title: String, val artist: String, val itemId: String?) : DjRequest { override val label get() = "$title · $artist" }
    data class Artist(val name: String) : DjRequest { override val label get() = name }
    data object Discover : DjRequest { override val label = "Something new" }
    data object BackInTime : DjRequest { override val label = "Back in time" }
}

/**
 * One song the DJ chose and why. [tag] groups picks into categories (genre:rock, explore, memory…) so a skipped
 * category can be learned from. [entities] are what a thumb on this pick teaches ("g:rock", "a:artist").
 */
data class DjPick(
    val track: PlayableTrack,
    val tag: String,
    val why: String,
    val entities: List<String>,
    val explore: Boolean,
    val line: String? = null,
    /** The song's own genres (used to learn what a mood means to you). */
    val genres: List<String> = emptyList(),
)

/** A batch of picks with a theme and an opening line. */
data class DjSet(val theme: String, val picks: List<DjPick>)
