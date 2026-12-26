package com.lastwave.app.data.localmusic

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import org.junit.Test

class LocalMusicSearchTest {
    private val track = GeneratedTrack(name = "Night Drive", artist = "Silver Lake", album = "Open Road")

    @Test
    fun blankQueryMatchesAll() {
        val search = LocalMusicSearch(" \t ")
        assertThat(search.isEmpty).isTrue()
        assertThat(search.matches(track)).isTrue()
        assertThat(search.matches("")).isTrue()
    }

    @Test
    fun matchesTrimmedCaseInsensitiveSubstringInAnyTrackField() {
        assertThat(LocalMusicSearch("  T dRi  ").matches(track)).isTrue()
        assertThat(LocalMusicSearch("LAKE").matches(track)).isTrue()
        assertThat(LocalMusicSearch("road").matches(track)).isTrue()
    }

    @Test
    fun missingAlbumDoesNotPreventOtherMatchesOrMatchAnAbsentTerm() {
        val noAlbum = track.copy(album = null)
        assertThat(LocalMusicSearch("night").matches(noAlbum)).isTrue()
        assertThat(LocalMusicSearch("road").matches(noAlbum)).isFalse()
    }

    @Test
    fun groupSearchMatchesWithinOneFieldNotAcrossFields() {
        assertThat(LocalMusicSearch("Open").matches("Open Road")).isTrue()
        assertThat(LocalMusicSearch("Lake").matches("Open Road", "Silver Lake")).isTrue()
        assertThat(LocalMusicSearch("Road Silver").matches("Open Road", "Silver Lake")).isFalse()
    }
}
