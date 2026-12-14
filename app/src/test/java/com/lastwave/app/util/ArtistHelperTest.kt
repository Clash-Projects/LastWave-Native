package com.lastwave.app.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtistHelperTest {
    @Test
    fun `french play counts are not artists`() {
        assertThat(ArtistHelper.isPlayCountOrStat("44 k lectures")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,2 M de vues")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("Antenora")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("21 Savage")).isFalse()
    }

    @Test
    fun `bands with separators stay whole while others split`() {
        assertThat(ArtistHelper.splitArtists("Earth, Wind & Fire, Drake feat. Simon & Garfunkel"))
            .containsExactly("Earth, Wind & Fire", "Drake", "Simon & Garfunkel").inOrder()
        assertThat(ArtistHelper.splitArtists("crosby, stills, nash & young")).containsExactly("crosby, stills, nash & young")
        assertThat(ArtistHelper.splitArtists("Alan Walker x Au/Ra")).containsExactly("Alan Walker", "Au", "Ra").inOrder()
        assertThat(ArtistHelper.splitArtists("3.4K plays")).isEmpty()
        assertThat(ArtistHelper.primaryArtist("3.4K plays")).isEmpty()
        assertThat(ArtistHelper.primaryArtist(" Drake & 21 Savage")).isEqualTo("Drake")
        // Cached second call must match the first.
        assertThat(ArtistHelper.splitArtists("Drake & 21 Savage")).containsExactly("Drake", "21 Savage").inOrder()
        assertThat(ArtistHelper.splitArtists("Drake & 21 Savage")).containsExactly("Drake", "21 Savage").inOrder()
    }
}
