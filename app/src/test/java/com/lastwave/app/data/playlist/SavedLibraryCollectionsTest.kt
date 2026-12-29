package com.lastwave.app.data.playlist

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.music.LIBRARY_ALBUMS_BROWSE_ID
import com.lastwave.app.data.music.LIBRARY_ARTISTS_BROWSE_ID
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "en")
class SavedLibraryCollectionsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun ytMusicLibraryBrowseIdsMatchInnerTubeSpec() {
        assertThat(LIBRARY_ALBUMS_BROWSE_ID).isEqualTo("FEmusic_liked_albums")
        assertThat(LIBRARY_ARTISTS_BROWSE_ID).isEqualTo("FEmusic_library_corpus_artists")
    }

    @Test fun albumAndArtistKeysNormalizeAndPreferBrowseId() {
        assertThat(SavedLibraryCollections.albumKey("Random Access Memories", "Daft Punk", "VLMPREb_123"))
            .isEqualTo("MPREb_123")
        assertThat(SavedLibraryCollections.albumKey(" Random Access Memories ", "Daft Punk ", null))
            .isEqualTo("random access memories|daft punk")
        assertThat(SavedLibraryCollections.artistKey("Daft Punk", "UC_abc"))
            .isEqualTo("UC_abc")
        assertThat(SavedLibraryCollections.artistKey(" Daft Punk ", ""))
            .isEqualTo("daft punk")
    }

    @Test fun localSavesSurviveYouTubeMergeAndDuplicatesCollapse() = runBlocking {
        val store = SavedLibraryCollections(RuntimeEnvironment.getApplication())
        store.saveAlbum(
            title = "Local Album",
            artist = "Indie Artist",
            browseId = "MPREb_local",
        )
        store.saveAlbum(
            title = "Synced Album",
            artist = "Pop Artist",
            browseId = "MPREb_both",
            playlistId = "VLOLAK5uy_cached",
        )
        store.replaceYouTubeAlbums(
            listOf(
                SavedLibraryCollections.SavedLibraryAlbum(
                    id = "MPREb_both",
                    title = "Synced Album",
                    artist = "Pop Artist",
                    browseId = "MPREb_both",
                    fromYouTube = true,
                ),
            ),
        )
        val mergedAlbums = store.albums.value
        assertThat(mergedAlbums.map { it.id }).containsExactly("MPREb_both", "MPREb_local")
        val synced = mergedAlbums.first { it.id == "MPREb_both" }
        assertThat(synced.fromYouTube).isTrue()
        assertThat(synced.playlistId).isEqualTo("OLAK5uy_cached")

        store.saveArtist(name = "Local Artist", browseId = "UC_local")
        store.replaceYouTubeArtists(
            listOf(
                SavedLibraryCollections.SavedLibraryArtist(
                    id = "UC_yt",
                    name = "YT Artist",
                    browseId = "UC_yt",
                    fromYouTube = true,
                ),
            ),
        )
        assertThat(store.artists.value.map { it.id }).containsExactly("UC_yt", "UC_local")
        assertThat(store.isArtistSaved("YT Artist", "UC_yt")).isTrue()

        store.removeAlbum("MPREb_local")
        store.removeArtist("UC_local")
        assertThat(store.isAlbumSaved("Local Album", "Indie Artist", "MPREb_local")).isFalse()
        assertThat(store.isArtistSaved("Local Artist", "UC_local")).isFalse()
    }
}
