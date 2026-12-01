package com.lastwave.wear.data

import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearTrackItem

internal fun mergePlaylistPage(previous: List<WearTrackItem>, page: WearPlaylistTracksResponse): List<WearTrackItem> =
    when {
        page.offset == 0 -> page.tracks
        page.offset in 1..previous.size -> previous.take(page.offset) + page.tracks
        else -> previous
    }
