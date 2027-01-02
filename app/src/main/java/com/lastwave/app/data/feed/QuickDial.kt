package com.lastwave.app.data.feed

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PureRadioQueue.normalizedSongKey
import com.lastwave.app.playback.toPlayableTrack
import kotlin.math.pow

internal const val QUICK_DIAL_LIMIT = 27

internal data class QuickDialLibrary(
    val likes: List<GeneratedTrack> = emptyList(),
    val localByKey: Map<String, GeneratedTrack> = emptyMap(),
    val offlineLikes: List<GeneratedTrack> = emptyList(),
)

internal fun quickDialTracks(
    plays: List<SongPlayStatsEntity>,
    library: QuickDialLibrary,
    recent: List<YouTubeMusicTrack>,
    liked: List<YouTubeMusicTrack>,
    excluded: Set<String>,
    now: Long = System.currentTimeMillis(),
): List<PlayableTrack> {
    val history = recent.filter { it.videoId.isNotBlank() }.map { it.toPlayableTrack() }
    val favorites = liked.filter { it.videoId.isNotBlank() }.map { it.toPlayableTrack() }
    val saved = library.likes.map { it.toPlayableTrack() }
    val known = (saved + history + favorites).associateBy { it.videoId }

    // Halves with every month unheard, and counts ten plays at most: a song that was on repeat
    // last year otherwise outranks everything played this week for good.
    fun SongPlayStatsEntity.score(): Double {
        val age = (now - lastPlayedAtMillis).coerceAtLeast(0L) / 86_400_000.0
        return (1.0 + playCount.coerceAtMost(10)) / (1.0 + skipCount) * 0.5.pow(age / 30)
    }

    fun List<SongPlayStatsEntity>.ranked() = sortedWith(
        compareByDescending<SongPlayStatsEntity> { it.score() }
            .thenByDescending { it.lastPlayedAtMillis }
            .thenBy { it.trackKey },
    ).mapNotNull { play ->
        val key = normalizedSongKey(play.title, play.artist)
        // A local listen can retain the video ID from an earlier stream.
        if (key !in library.localByKey) {
            if (play.videoId.isNullOrBlank()) return@mapNotNull null
            known[play.videoId]?.let { return@mapNotNull it }
        }
        PlayableTrack(
            title = play.title, artist = play.artist, videoId = play.videoId, artworkUrl = play.artworkUrl,
        )
    }

    // One listen is no favourite: those songs only fill the slots nothing else wants.
    val (repeated, single) = plays.partition { it.playCount > 1 }
    val singleIds = single.mapNotNullTo(HashSet()) { it.videoId }
    val singleKeys = single.mapTo(HashSet()) { normalizedSongKey(it.title, it.artist) }
    val (heardOnce, accountHistory) = history.partition {
        it.videoId in singleIds || normalizedSongKey(it.title, it.artist) in singleKeys
    }

    // Give repeat plays more slots, while leaving room for likes and account history on page one.
    val offline = library.offlineLikes.map { it.toPlayableTrack() }
    val repeatPlays = repeated.ranked().iterator()
    val sources = listOf(
        repeatPlays, saved.iterator(), repeatPlays, favorites.iterator(),
        repeatPlays, accountHistory.iterator(), offline.iterator(),
    )
    val fillers = listOf((heardOnce + single.ranked()).iterator())
    val keys = mutableSetOf<String>()
    val ids = mutableSetOf<String>()
    return buildList {
        for (group in listOf(sources, fillers)) {
            while (group.any { it.hasNext() }) {
                for (source in group) {
                    while (source.hasNext()) {
                        val track = source.next()
                        val id = track.videoId
                        val key = normalizedSongKey(track.title, track.artist)
                        if (track.title.isBlank() || track.artist.isBlank() || key in excluded || key in keys) continue
                        if (!id.isNullOrBlank() && !ids.add(id)) continue
                        keys.add(key)
                        add(library.localByKey[key]?.toPlayableTrack() ?: track)
                        if (size == QUICK_DIAL_LIMIT) return@buildList
                        break
                    }
                }
            }
        }
    }
}
