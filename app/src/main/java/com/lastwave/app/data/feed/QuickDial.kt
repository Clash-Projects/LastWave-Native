package com.lastwave.app.data.feed

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PureRadioQueue.normalizedSongKey
import com.lastwave.app.playback.toPlayableTrack

internal const val QUICK_DIAL_LIMIT = 27

internal data class QuickDialLibrary(
    val likes: List<GeneratedTrack> = emptyList(),
    val localByKey: Map<String, GeneratedTrack> = emptyMap(),
    val offlineLikes: List<GeneratedTrack> = emptyList(),
)

internal fun buildQuickDialLibrary(
    likes: List<GeneratedTrack>,
    local: List<GeneratedTrack>,
    likedUrls: Set<String>,
    preferLiked: Boolean,
): QuickDialLibrary {
    fun GeneratedTrack.isOfflineLike() = LocalOfflineRepository.normalizeUrl(url) in likedUrls

    val localByKey = mutableMapOf<String, GeneratedTrack>()
    val offlineLikes = mutableListOf<GeneratedTrack>()
    for (track in local) {
        val liked = track.isOfflineLike()
        val key = track.key
        // History can select a song beyond the offline candidate limit. Last import wins on ties.
        if (!preferLiked || liked || localByKey[key]?.isOfflineLike() != true) localByKey[key] = track
        if (liked && offlineLikes.size < QUICK_DIAL_LIMIT * 2) offlineLikes += track
    }
    return QuickDialLibrary(likes, localByKey, offlineLikes)
}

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

    // A month without a listen halves the weight of an otherwise identical song.
    fun SongPlayStatsEntity.score(): Double {
        val age = (now - lastPlayedAtMillis).coerceAtLeast(0L) / 86_400_000.0
        return (1.0 + playCount) / (1.0 + skipCount) / (1.0 + age / 30)
    }

    val repeatPlays = plays.sortedWith(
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
    }.iterator()

    // Give repeat plays more slots, while leaving room for likes and account history on page one.
    val offline = library.offlineLikes.map { it.toPlayableTrack() }
    val sources = listOf(
        repeatPlays, history.iterator(), repeatPlays, saved.iterator(),
        repeatPlays, favorites.iterator(), offline.iterator(),
    )
    val keys = mutableSetOf<String>()
    val ids = mutableSetOf<String>()
    return buildList {
        while (sources.any { it.hasNext() }) {
            for (source in sources) {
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
