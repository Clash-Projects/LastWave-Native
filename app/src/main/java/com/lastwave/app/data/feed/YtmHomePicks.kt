package com.lastwave.app.data.feed

import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PureRadioQueue.normalizedSongKey

/**
 * YTM's own song picks. The title is localized and guests get "Song mixes", so without a
 * title match this is the first songs-only row with a "Play all" button.
 */
internal fun ytmQuickPicksShelf(shelves: List<HomeShelf>): HomeShelf? =
    shelves.firstOrNull {
        it.title.contains("quick pick", ignoreCase = true) || it.title.contains("picked for you", ignoreCase = true)
    } ?: shelves.firstOrNull { shelf ->
        // "Your daily discover" also plays whole, but as cards.
        shelf.playAllButton?.watchVideoId != null && shelf.items.size >= MIN_ROW_SONGS &&
            shelf.items.all { it is HomeShelfItem.Track && it.cardData?.isTwoRow != true }
    }

internal fun HomeShelf.tracks(): List<YouTubeMusicTrack> =
    items.filterIsInstance<HomeShelfItem.Track>().map { it.track }

/** Leaves out songs already shown higher up, unless that would empty the row. */
internal fun <T> List<T>.withoutShown(shown: Set<String>, key: (T) -> String): List<T> =
    filterNot { key(it) in shown }.takeIf { it.size >= MIN_ROW_SONGS } ?: this

/** Quick Dial sits on top and is built on its own, so the history rows below step aside for it. */
internal fun FeedData.withoutDialSongs(dial: List<PlayableTrack>): FeedData {
    val shown = dial.mapTo(HashSet()) { normalizedSongKey(it.title, it.artist) }
    return copy(
        jumpBackIn = jumpBackIn.withoutShown(shown) { normalizedSongKey(it.name, it.artist.displayName) }.take(ROW_SONGS),
        heavyRotation = heavyRotation.withoutShown(shown) { normalizedSongKey(it.name, it.artist) }.take(ROW_SONGS),
    )
}

private const val MIN_ROW_SONGS = 4
internal const val ROW_SONGS = 15
