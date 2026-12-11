package com.lastwave.app.ui.wrapped.data

import com.lastwave.app.data.wrapped.WrappedGenreResult
import com.lastwave.app.data.wrapped.WrappedRankedArtist
import com.lastwave.app.data.wrapped.WrappedRankedTrack
import com.lastwave.app.playback.PlayableTrack

private val WrappedRankedTrack.recordingKey get() = videoId ?: canonicalTrackKey

internal fun storySoundtrack(
    tracks: List<WrappedRankedTrack>,
    artists: List<WrappedRankedArtist>,
    genre: WrappedGenreResult,
): List<PlayableTrack> {
    if (tracks.isEmpty()) return emptyList()
    val uses = mutableMapOf<String, Int>()
    fun reserve(track: WrappedRankedTrack): WrappedRankedTrack {
        uses[track.recordingKey] = uses.getOrDefault(track.recordingKey, 0) + 1
        return track
    }
    fun trackAtRank(rank: Int?) = rank?.let { tracks.getOrNull(it - 1) }
    fun leastUsed(candidates: List<WrappedRankedTrack>) =
        candidates.minByOrNull { uses.getOrDefault(it.recordingKey, 0) }?.let(::reserve)

    // Reserve the reveals first so the intro cannot give away the winner.
    val topSong = reserve(tracks.first())
    val artistLeaders = artists.take(5).mapNotNull { trackAtRank(it.topTrackRank) }
    val topArtist = trackAtRank(artists.firstOrNull()?.topTrackRank)?.let(::reserve)
    val topGenre = trackAtRank(genre.topTrackRank)?.let(::reserve)
    val artistList = leastUsed(artistLeaders)
    val songList = leastUsed(tracks.take(5))
    val slots = listOf(
        null, null, null, // Intro, Opening, Listening Time
        topSong, songList, topArtist, artistList,
        null, null, topGenre, null, // Habits, Archetype, Year Summary, Verdict
    )

    val pool = tracks.asSequence().distinctBy { it.recordingKey }.take(slots.size).toList()
    var previousKey: String? = null
    return slots.mapIndexed { index, featured ->
        val nextKey = slots.getOrNull(index + 1)?.recordingKey
        val track = featured ?: reserve(
            pool.minWith(
                compareBy<WrappedRankedTrack> { it.recordingKey == previousKey }
                    .thenBy { it.recordingKey == nextKey }
                    .thenBy { uses.getOrDefault(it.recordingKey, 0) },
            ),
        )
        previousKey = track.recordingKey
        PlayableTrack(
            title = track.title,
            artist = track.artist,
            album = track.album.takeIf(String::isNotBlank),
            artworkUrl = track.artworkUrl,
            videoId = track.videoId,
            durationMs = track.trackDurationMs.takeIf { it > 0L },
        )
    }
}
