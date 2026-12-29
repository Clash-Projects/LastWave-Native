package com.lastwave.app.playback.auto

import android.net.Uri
import com.lastwave.app.playback.PlayableTrack
import java.security.MessageDigest

internal object AutoBrowseContract {
    const val ROOT = "auto:root"
    /** What the system resumes after a restart: one song, not a tab. */
    const val RECENT = "auto:recent"
    const val HOME = "auto:home"
    const val LIBRARY = "auto:library"
    const val HISTORY = "auto:history"
    const val PODCASTS = "auto:podcasts"
    const val SONGS = "auto:songs"
    const val DOWNLOADS = "auto:downloads"
    const val PLAYLISTS = "auto:playlists"
    const val ALBUMS = "auto:albums"
    const val ARTISTS = "auto:artists"

    const val MAX_PAGE_SIZE = 200
    /** Rows in one answer when the car does not page: enough to scroll, small enough for one binder call. */
    const val CHUNK_SIZE = 200
    /** Cars show at most this many tabs unless they say otherwise. */
    const val ROOT_LIMIT = 4

    private const val MORE = "auto:more:"
    private const val TRACK = "auto:track:"
    private const val PLAY_ALL = "auto:play:"
    private const val SHUFFLE = "auto:shuffle:"

    /** Tab ids in order of importance. Without podcasts the last place goes to downloads. */
    fun rootTabs(podcasts: Boolean, limit: Int = ROOT_LIMIT): List<String> =
        listOf(HOME, LIBRARY, HISTORY, if (podcasts) PODCASTS else DOWNLOADS).take(limit.coerceAtLeast(1))

    /** Rows of [size] that a car asking for [page] gets. */
    fun pageRange(size: Int, page: Int, pageSize: Int): IntRange {
        if (page < 0 || pageSize <= 0) return IntRange.EMPTY
        val rows = pageSize.coerceAtMost(MAX_PAGE_SIZE)
        val start = page.toLong() * rows
        if (start >= size) return IntRange.EMPTY
        return start.toInt() until minOf(start + rows, size.toLong()).toInt()
    }

    /** Rows of [size] from [offset] for a car that does not page; a "More" folder leads to the rest. */
    fun chunkRange(size: Int, offset: Int): IntRange {
        if (offset < 0 || offset >= size) return IntRange.EMPTY
        // No folder for a handful of leftovers.
        val end = if (size - offset <= CHUNK_SIZE + CHUNK_SIZE / 10) size else offset + CHUNK_SIZE
        return offset until end
    }

    fun moreId(parent: String, offset: Int) = "$MORE$offset:$parent"

    /** The list behind [id] and where in it to start. */
    fun openedList(id: String): Pair<String, Int> {
        if (!id.startsWith(MORE)) return id to 0
        val rest = id.removePrefix(MORE)
        return rest.substringAfter(':') to (rest.substringBefore(':').toIntOrNull() ?: 0)
    }

    fun playAllId(source: String) = PLAY_ALL + source
    fun shuffleId(source: String) = SHUFFLE + source
    fun trackId(source: String, track: PlayableTrack) = "$TRACK${Uri.encode(source)}:${identity(track)}"

    sealed interface PlayRequest {
        val source: String
        data class All(override val source: String) : PlayRequest
        data class Shuffled(override val source: String) : PlayRequest
        data class Track(override val source: String, val identity: String) : PlayRequest
    }

    fun playRequest(mediaId: String): PlayRequest = when {
        mediaId.startsWith(SHUFFLE) -> PlayRequest.Shuffled(mediaId.removePrefix(SHUFFLE))
        mediaId.startsWith(PLAY_ALL) -> PlayRequest.All(mediaId.removePrefix(PLAY_ALL))
        mediaId.startsWith(TRACK) -> mediaId.removePrefix(TRACK).let { rest ->
            PlayRequest.Track(Uri.decode(rest.substringBefore(':')), rest.substringAfter(':', ""))
        }
        else -> PlayRequest.All(mediaId)
    }

    // A library reorder must not make a stale car row play a different song.
    fun identity(track: PlayableTrack): String = key(
        track.videoId?.takeIf(String::isNotBlank)
            ?: track.playbackUrl?.takeIf(String::isNotBlank)
            ?: "${track.title}\u0000${track.artist}\u0000${track.album.orEmpty()}",
    )

    /** One song under any of its copies: online, downloaded or imported. */
    fun songKey(title: String, artist: String) = "${title.trim()}|${artist.trim()}".lowercase()

    fun key(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).take(16)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun songCount(count: Int?): String = when {
        count == null || count <= 0 -> ""
        count == 1 -> "1 song"
        else -> "$count songs"
    }
}
