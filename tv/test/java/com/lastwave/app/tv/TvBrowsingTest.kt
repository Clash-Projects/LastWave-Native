package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.ui.playlist.LocalSortMode
import org.junit.Test

class TvBrowsingTest {
    private val songs = listOf(
        GeneratedTrack("Coast", "Nova", url = "/music/a/coast.mp3", album = "Tides", trackNumber = 2),
        GeneratedTrack("Amber", "Nova", url = "/music/a/amber.mp3", album = "Tides", trackNumber = 1),
        GeneratedTrack("Bright", "Kite", url = "/music/b/bright.mp3"),
    )

    private fun view(tab: String, group: String? = null, sort: LocalSortMode = LocalSortMode.TITLE, ascending: Boolean = true, query: String = "") =
        tvLocalView(
            songs, tab, group, mapOf("/music/empty" to "Empty"), emptyMap(), setOf("/music/b/bright.mp3"),
            listOf(LocalOfflineRepository.OfflinePlaylist("p", "Mine", listOf("/music/b/bright.mp3", "/gone.mp3", "/music/a/coast.mp3"))), sort, ascending, query,
        )

    private fun TvLocalView.names() = this.songs.map { it.name }

    @Test fun shelvesWithTheSameNameGetDifferentKeys() {
        val keys = tvUniqueKeys(listOf("mix", "new", "mix", "mix"))
        assertThat(keys).containsNoDuplicates()
        assertThat(keys.take(2)).containsExactly("mix", "new").inOrder()
    }

    @Test fun focusedShelfScrollsToTheTopAndTheLastPlaceFits() {
        assertThat(TvScrollTo(0f, 16f).calculateScrollDistance(216f, 200f, 400f)).isEqualTo(200f)
        assertThat(TvScrollTo(0.3f).calculateScrollDistance(300f, 100f, 1_000f)).isEqualTo(0f)
        // An item longer than the list starts at the list's start.
        assertThat(TvScrollTo(0.3f).calculateScrollDistance(50f, 500f, 400f)).isEqualTo(50f)
    }

    @Test fun longTextIsCutBetweenSentencesAndLosesNoWords() {
        val text = "One two three. Four five six. Seven eight nine.\n\nTen."
        val parts = tvParagraphs(text, 20)
        assertThat(parts).containsExactly("One two three.", "Four five six.", "Seven eight nine.", "Ten.").inOrder()
        assertThat(tvParagraphs("x".repeat(50), 20).joinToString("")).isEqualTo("x".repeat(50))
        assertThat(tvParagraphs("  ")).isEmpty()
    }

    @Test fun songsAreSortedFilteredAndLiked() {
        assertThat(view("Songs").names()).containsExactly("Amber", "Bright", "Coast").inOrder()
        assertThat(view("Songs", ascending = false).names()).containsExactly("Coast", "Bright", "Amber").inOrder()
        assertThat(view("Songs", query = "kite").names()).containsExactly("Bright")
        assertThat(view("Liked").names()).containsExactly("Bright")
        assertThat(view("Songs").groups).isNull()
    }

    @Test fun groupsOpenWithTheirOwnSongs() {
        val albums = view("Albums")
        assertThat(albums.groups!!.map { it.title }).containsExactly("Tides · Nova", "Unknown album · Kite")
        val tides = view("Albums", albums.groups!!.first { it.title == "Tides · Nova" }.id)
        assertThat(tides.groups).isNull()
        assertThat(tides.names()).containsExactly("Amber", "Coast").inOrder()
        assertThat(view("Playlists", "p").group!!.tracks.map { it.name }).containsExactly("Bright", "Coast").inOrder()
        assertThat(view("Folders").groups!!.map { it.title }).containsExactly("a", "b", "Empty")
    }

    @Test fun aGroupThatIsGoneShowsTheGroupsAgain() {
        assertThat(view("Playlists", "deleted").groups).hasSize(1)
        assertThat(view("Playlists", "deleted").group).isNull()
    }
}
