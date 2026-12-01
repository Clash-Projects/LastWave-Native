package com.lastwave.wear.data

import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearTrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchLibraryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun playlistsAndTracksRoundtripPersistOnDisk() {
        val dir = tempFolder.newFolder("wear_lib")
        val store = WatchLibraryStore(dir)

        val playlists = listOf(
            WearPlaylistItem(
                id = "liked_songs",
                title = "Liked Songs",
                trackCount = 2,
                remotePlaylistId = "VLLM",
            ),
        )
        val tracks = listOf(
            WearTrackItem(id = "dX3k_QDnzHE", title = "Midnight City", artist = "M83"),
            WearTrackItem(id = "MVPTGNGiI-4", title = "Nightcall", artist = "Kavinsky"),
        )

        store.savePlaylists(playlists)
        store.savePlaylistTracks("liked_songs", tracks)

        val reloaded = WatchLibraryStore(dir)
        assertEquals(playlists, reloaded.loadPlaylists())
        assertEquals(mapOf("liked_songs" to tracks), reloaded.loadAllPlaylistTracks())
    }

    @Test
    fun recentSearchesDeduplicateAndClear() {
        val dir = tempFolder.newFolder("wear_recent")
        val store = WatchLibraryStore(dir)

        store.addRecentSearch("M83")
        store.addRecentSearch("Kavinsky")
        store.addRecentSearch("m83")

        assertEquals(listOf("m83", "Kavinsky"), store.loadRecentSearches())
        store.clearRecentSearches()
        assertTrue(store.loadRecentSearches().isEmpty())
    }
}
