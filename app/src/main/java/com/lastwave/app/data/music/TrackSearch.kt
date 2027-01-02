package com.lastwave.app.data.music

import com.lastwave.app.data.video.extractYoutubeVideoId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Label and artist releases; fan uploads (UGC) and podcast episodes stay out of the Songs tab. */
private val OFFICIAL_RELEASE_TYPES = setOf(
    "MUSIC_VIDEO_TYPE_ATV", MUSIC_VIDEO_TYPE_OMV, "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC",
)

/** How long finished Songs results wait for the top results before showing without them. */
private const val TOP_RESULTS_GRACE_MS = 2_500L
private val PLAIN_WORD_QUERY = Regex("[a-z]+|[A-Z]+|[A-Z][a-z]+")

/**
 * Song search for the search screen. YTM's Songs filter leaves out releases that only exist as a
 * music video (a new collab is often one), so the unfiltered top results are read alongside it.
 */
internal suspend fun InnerTubeMusicApi.searchTracks(query: String): List<YouTubeMusicTrack> = coroutineScope {
    extractYoutubeVideoId(query)?.takeUnless { videoId ->
        query.trim() == videoId && PLAIN_WORD_QUERY.matches(videoId)
    }?.let { videoId ->
        fetchSongDetails(videoId)?.let { return@coroutineScope listOf(it) }
    }
    val top = async(Dispatchers.IO) {
        try {
            val config = getWebConfig()
            post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("query", query.trim())
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }
    val songs = searchSongs(query)
    val root = withTimeoutOrNull(TOP_RESULTS_GRACE_MS) { top.await() }
    top.cancel()
    if (root == null) songs else mergeTopResults(songs, root)
}

/**
 * [songs] in YTM's order plus the official releases in the unfiltered response [root] it lacks:
 * the top result first when it is one, the rest of its card under the first song, others last.
 */
internal fun InnerTubeMusicApi.mergeTopResults(
    songs: List<YouTubeMusicTrack>,
    root: JsonElement,
): List<YouTubeMusicTrack> {
    // baseTitle drops "(Hindi Version)": the language keeps one dub from hiding another.
    fun songKey(track: YouTubeMusicTrack) = listOf(
        TextMatch.normalize(TextMatch.baseTitle(track.title)),
        TextMatch.tokens(track.artist),
        TextMatch.takes(track.title),
        SongLanguage.named(track.title),
    )
    fun isOfficial(renderer: JsonObject?) =
        renderer?.let { findString(it, "musicVideoType") } in OFFICIAL_RELEASE_TYPES
    fun rows(element: JsonElement) = collectObjects(element, listOf("musicResponsiveListItemRenderer"))
        .filter(::isOfficial).mapNotNull(::parseSong)

    val seenIds = songs.mapTo(HashSet()) { it.videoId }
    val seenSongs = songs.mapTo(HashSet(), ::songKey)
    fun List<YouTubeMusicTrack>.missing() =
        filter { it.videoId.isNotBlank() && it.videoId !in seenIds && seenSongs.add(songKey(it)) && seenIds.add(it.videoId) }

    val cards = collectObjects(root, listOf("musicCardShelfRenderer"))
    val topResult = cards.filter { isOfficial(it.obj("title")) }.mapNotNull(::parseCardShelfSong).missing()
    val cardRows = cards.flatMap(::rows).missing()
    val others = rows(root).missing()
    return topResult + songs.take(1) + cardRows + songs.drop(1) + others
}
