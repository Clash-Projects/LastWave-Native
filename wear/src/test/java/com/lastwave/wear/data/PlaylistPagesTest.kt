package com.lastwave.wear.data

import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearTrackItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistPagesTest {
    @org.junit.Test fun editingOrRemovingPlaylistInvalidatesItsCachedTracks() {
        val original = com.lastwave.core.sync.WearPlaylistItem("one", "One", trackCount = 2, contentVersion = 10)
        val removed = original.copy(id = "removed")
        org.junit.Assert.assertEquals(setOf("one"), unchangedPlaylistIds(listOf(original, removed), listOf(original)))
        org.junit.Assert.assertTrue(unchangedPlaylistIds(listOf(original), listOf(original.copy(contentVersion = 11))).isEmpty())
        org.junit.Assert.assertTrue(unchangedPlaylistIds(listOf(original), listOf(original.copy(trackCount = 3))).isEmpty())
    }

    private fun track(id: String) = WearTrackItem(id, id, "artist")
    private fun page(offset: Int, vararg ids: String) = WearPlaylistTracksResponse(
        playlistId = "playlist", playlistTitle = "Playlist", offset = offset,
        totalCount = 100, tracks = ids.map(::track),
    )

    @Test fun firstPageReplacesStaleSnapshot() {
        assertEquals(listOf(track("new")), mergePlaylistPage(listOf(track("old")), page(0, "new")))
    }

    @Test fun nextPageAppendsWithoutDroppingDuplicateTracks() {
        assertEquals(listOf(track("one"), track("one")), mergePlaylistPage(listOf(track("one")), page(1, "one")))
    }

    @Test fun repeatedPageDoesNotDuplicateRows() {
        assertEquals(listOf(track("one"), track("two")),
            mergePlaylistPage(listOf(track("one"), track("two")), page(1, "two")))
    }

    @Test fun outOfOrderPageCannotCreateAnIndexGap() {
        assertEquals(listOf(track("one")), mergePlaylistPage(listOf(track("one")), page(40, "later")))
    }
}
