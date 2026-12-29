package com.lastwave.app.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtistHelperTest {
    @Test
    fun `placeholder artists of local files are not names`() {
        listOf("", "Unknown artist", " Unknown Artist ", "<unknown>").forEach {
            assertThat(ArtistHelper.isUnknownArtist(it)).isTrue()
        }
        assertThat(ArtistHelper.isUnknownArtist("Unknown Mortal Orchestra")).isFalse()
    }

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
    fun `localized release type labels are not artists`() {
        listOf(
            "Album", "Álbum", "Albüm", "albums", "Single", "Sencillo", "Tekli",
            "single'lar", "EP", "E.P.", "Playlist", "Альбом", "アルバム", "앨범", "专辑",
        ).forEach { assertThat(ArtistHelper.isReleaseTypeLabel(it)).isTrue() }
        listOf(
            "Sfera Ebbasta", "The Album Leaf", "Álbum Rock", "Singles Only", "EPMD",
        ).forEach { assertThat(ArtistHelper.isReleaseTypeLabel(it)).isFalse() }
    }

    @Test
    fun `album byline yields the artist and never the release type`() {
        assertThat(
            ArtistHelper.albumArtistFromByline(listOf("Sfera Ebbasta", "\u2022", "Álbum", "\u2022", "2020")),
        ).isEqualTo("Sfera Ebbasta")
        // Issue #733: a byline with no artist text must not fall back to the label.
        assertThat(ArtistHelper.albumArtistFromByline(listOf("Álbum", "\u2022", "2020"))).isNull()
        assertThat(ArtistHelper.albumArtistFromByline(listOf("Albüm", "\u2022", "2021", "\u2022", "12 songs"))).isNull()
        assertThat(
            ArtistHelper.albumArtistFromByline(
                listOf("Arijit Singh", ", ", "Badshah", "\u2022", "Single", "\u2022", "2024"),
            ),
        ).isEqualTo("Arijit Singh, Badshah")
    }

    @Test
    fun `release type labels map to the canonical type`() {
        assertThat(ArtistHelper.canonicalReleaseType("Álbum")).isEqualTo("Album")
        assertThat(ArtistHelper.canonicalReleaseType("Albüm")).isEqualTo("Album")
        assertThat(ArtistHelper.canonicalReleaseType("Sencillo")).isEqualTo("Single")
        assertThat(ArtistHelper.canonicalReleaseType("Single'lar")).isEqualTo("Single")
        assertThat(ArtistHelper.canonicalReleaseType("Compilation")).isEqualTo("Compilation")
        assertThat(ArtistHelper.canonicalReleaseType("2020")).isNull()
        assertThat(ArtistHelper.canonicalReleaseType("Singles Only")).isNull()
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
