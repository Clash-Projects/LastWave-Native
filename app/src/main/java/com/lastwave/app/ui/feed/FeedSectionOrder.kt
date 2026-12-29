package com.lastwave.app.ui.feed

import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.tracks
import com.lastwave.app.data.feed.ytmQuickPicksShelf
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistSummary

internal fun mergeFeedShelves(previous: List<HomeShelf>, fresh: List<HomeShelf>): List<HomeShelf> {
    val previousTitles = previous.map { it.title.trim().lowercase() }.toSet()
    val freshByTitle = fresh.filter { it.items.isNotEmpty() }.associateBy { it.title.trim().lowercase() }
    return previous.map { old -> freshByTitle[old.title.trim().lowercase()]?.copy(title = old.title) ?: old } +
        fresh.filter { it.items.isNotEmpty() && it.title.trim().lowercase() !in previousTitles }
}

internal fun feedQuickPicks(feed: FeedData): List<YouTubeMusicTrack> =
    ytmQuickPicksShelf(feed.nativeShelves)?.tracks().orEmpty().ifEmpty { feed.quickPicks }
        .distinctBy { it.videoId.ifBlank { it.title } }

/**
 * YTM orders its shelves for the moment and the listener. LastWave's own rows, and whatever the
 * user pinned, keep their places; YTM's fill the slots between them in YTM's order.
 */
internal fun inYtmOrder(sections: List<String>, pinned: Set<String>, rank: (String) -> Int): List<String> {
    fun moves(key: String) = key.startsWith("yt:") && key !in pinned
    val shelves = sections.filter(::moves).sortedBy(rank).iterator()
    return sections.map { if (moves(it)) shelves.next() else it }
}

internal fun feedNewReleases(feed: FeedData): List<YouTubePlaylistSummary> {
    val shelf = feed.nativeShelves.firstOrNull { it.title.contains("new release", ignoreCase = true) }
    val fromYt = shelf?.items?.mapNotNull { item ->
        when (item) {
            is HomeShelfItem.Playlist -> item.playlist
            is HomeShelfItem.Track -> YouTubePlaylistSummary(
                id = item.track.videoId, title = item.track.title, author = item.track.artist,
                artworkUrl = item.track.artworkUrl,
            )
            else -> null
        }
    }.orEmpty()
    return (feed.newReleases + fromYt).distinctBy { it.id.ifBlank { it.title } }
}

internal fun List<HomeShelf>.missingFrom(shown: List<HomeShelf>): List<HomeShelf> {
    val titles = shown.mapTo(HashSet()) { it.title.trim().lowercase() }
    return filter { it.title.trim().lowercase() !in titles }
}

/**
 * Keeps the screen steady while a refresh is still arriving. Once it is [complete], YTM's shelves
 * are exactly the ones it sent, in its order: keeping the missing ones showed the same songs all day.
 */
internal fun retainFeedSections(
    previous: FeedData,
    pagedShelves: List<HomeShelf>,
    fresh: FeedData,
    complete: Boolean = true,
): Pair<FeedData, List<HomeShelf>> {
    if (previous.isYtConnected != fresh.isYtConnected ||
        previous.ytAccountScopeKey != fresh.ytAccountScopeKey ||
        previous.ytAccountName != fresh.ytAccountName ||
        previous.userName != fresh.userName
    ) return fresh to emptyList()

    val sent = fresh.nativeShelves.filter { it.items.isNotEmpty() }
    val nativeShelves = when {
        sent.isEmpty() -> previous.nativeShelves
        complete -> sent
        else -> sent + previous.nativeShelves.missingFrom(sent)
    }
    // Pages scrolled in under other first shelves belong to an older Home.
    val keepPages = !complete || nativeShelves == previous.nativeShelves

    return fresh.copy(
        nativeShelves = nativeShelves,
        spotlight = fresh.spotlight ?: previous.spotlight,
        quickTiles = fresh.quickTiles.ifEmpty { previous.quickTiles },
        quickPicks = fresh.quickPicks.ifEmpty { previous.quickPicks },
        newReleases = fresh.newReleases.ifEmpty { previous.newReleases },
        charts = fresh.charts.ifEmpty { previous.charts },
        mixes = fresh.mixes.ifEmpty { previous.mixes },
        jumpBackIn = fresh.jumpBackIn.ifEmpty { previous.jumpBackIn },
        recentAlbums = fresh.recentAlbums.ifEmpty { previous.recentAlbums },
        topArtists = fresh.topArtists.ifEmpty { previous.topArtists },
        heavyRotation = fresh.heavyRotation.ifEmpty { previous.heavyRotation },
        becauseYouListenTo = fresh.becauseYouListenTo?.takeIf { it.items.isNotEmpty() } ?: previous.becauseYouListenTo,
        freshFinds = fresh.freshFinds.ifEmpty { previous.freshFinds },
        podcastShows = fresh.podcastShows.ifEmpty { previous.podcastShows },
        podcastShelfTitle = if (fresh.podcastShows.isEmpty()) previous.podcastShelfTitle else fresh.podcastShelfTitle,
        // Scrolling and the feed load can both fetch page two: a page the feed now holds is not kept,
        // and with no page left paging resumes after the feed's last one.
    ) to if (keepPages) pagedShelves.missingFrom(nativeShelves) else emptyList()
}
