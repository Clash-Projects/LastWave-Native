package com.lastwave.app.ui.playlist

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.SavedLibraryCollections.SavedLibraryAlbum
import com.lastwave.app.data.playlist.SavedLibraryCollections.SavedLibraryArtist
import com.lastwave.app.ui.common.GroupPosition
import org.junit.Test

class LibraryLayoutTest {
    @Test fun collectionsAreExclusiveAndSearchMatchesArtist() {
        val albums = listOf(SavedLibraryAlbum("a", "Record", "Band"))
        val artists = listOf(SavedLibraryArtist("b", "Band"))
        for (filter in PlaylistFilter.entries) {
            assertThat(filter.albums(albums, "band").isNotEmpty()).isEqualTo(filter == PlaylistFilter.ALBUMS)
            assertThat(filter.artists(artists, "").isNotEmpty()).isEqualTo(filter == PlaylistFilter.ARTISTS)
            assertThat(filter.albums(albums, "missing")).isEmpty()
            assertThat(filter.artists(artists, "missing")).isEmpty()
        }
    }

    @Test fun shortcutsJoinTheFirstPlaylistAndCloseTheLastOne() {
        assertThat(libraryRowPosition(0, 1, false)).isEqualTo(GroupPosition.SINGLE)
        assertThat(libraryRowPosition(0, 1, true)).isEqualTo(GroupPosition.BOTTOM)
        assertThat(libraryRowPosition(0, 2, true)).isEqualTo(GroupPosition.MIDDLE)
        assertThat(libraryRowPosition(1, 2, true)).isEqualTo(GroupPosition.BOTTOM)
    }

    @Test fun localHeroUsesOnlyLocalCovers() {
        val track = GeneratedTrack(name = "Private", artist = "Artist", url = "/song", artworkUrl = "file:///art.jpg")
        val remote = track.copy(artworkUrl = "https://example.org/cover.jpg")
        assertThat(localHeroCover(null, listOf(remote))).isNull()
        assertThat(localHeroCover(null, listOf(remote, track))).isEqualTo(track.artworkUrl)
        assertThat(localHeroCover("content://media/1", listOf(track))).isEqualTo("content://media/1")
    }
}
