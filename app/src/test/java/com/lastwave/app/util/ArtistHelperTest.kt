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

    @Test
    fun `localized play counts are not artists`() {
        // YouTube Music prints these in the album track column when the artist
        // is not linked; they used to survive as the artist (issue #991).
        assertThat(ArtistHelper.isPlayCountOrStat("7,2 Mln riproduzioni")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,4 Mln visualizzazioni")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("2,1 M de reproducciones")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,2 M de visualizaciones")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("3,4 Mln de reproduções")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,5 Mio. Aufrufe")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("12,3 Mln wyświetleń")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,2 Mln просмотров")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("2,3 M pemutaran")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1,2万回再生")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("조회수 1.2억회")).isTrue()
        assertThat(ArtistHelper.isPlayCountOrStat("1.2亿次播放")).isTrue()
    }

    @Test
    fun `a whole album row subtitle is a stat`() {
        assertThat(ArtistHelper.isPlayCountOrStat("7,2 Mln riproduzioni • Track 1")).isTrue()
    }

    @Test
    fun `artists with digits in their names are still artists`() {
        assertThat(ArtistHelper.isPlayCountOrStat("21 Savage")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("50 Cent")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("Blink-182")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("The 1975")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("6ix9ine")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("24kGoldn")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("Benee")).isFalse()
        assertThat(ArtistHelper.isPlayCountOrStat("Abe Parker")).isFalse()
    }
}
