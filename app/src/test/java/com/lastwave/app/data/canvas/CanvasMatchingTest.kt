package com.lastwave.app.data.canvas

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CanvasMatchingTest {

    @Test
    fun testNormalizeForMatch() {
        val raw = "Beyoncé - CRAZY IN LOVE (feat. JAY-Z)"
        val normalized = raw.normalizeForMatch()
        assertThat(normalized).isEqualTo("beyonce crazy in love feat jay z")
    }

    @Test
    fun testSplitArtists() {
        val artists1 = splitArtists("Taylor Swift feat. Post Malone")
        assertThat(artists1).containsExactly("taylor swift", "post malone")

        val artists2 = splitArtists("Daft Punk & Pharrell Williams")
        assertThat(artists2).containsExactly("daft punk", "pharrell williams")

        val artists3 = splitArtists("Marshmello x Khalid")
        assertThat(artists3).containsExactly("marshmello", "khalid")
    }

    @Test
    fun testCanvasArtworkMatches() {
        val canvas = CanvasArtwork(
            url = "https://example.com/loop.mp4",
            title = "Crazy In Love",
            artist = "Beyoncé ft. Jay-Z",
            album = "Dangerously in Love",
            source = CanvasSource.APPLE,
        )

        // Matching with minor punctuation/case variations
        val isMatch = canvas.matches(
            wantTitle = "Crazy in Love",
            wantArtist = "Beyonce",
        )
        assertThat(isMatch).isTrue()

        // Mismatched title should be rejected
        val wrongTitle = canvas.matches(
            wantTitle = "Halo",
            wantArtist = "Beyonce",
        )
        assertThat(wrongTitle).isFalse()
    }

    @Test
    fun testSpotifyCanvasIsCheckedAgainstTheTrack() {
        val canvas = CanvasArtwork(
            url = "https://example.com/loop.mp4",
            title = "Crazy In Love",
            artist = "Beyoncé, Jay-Z",
            album = "Dangerously in Love",
            source = CanvasSource.SPOTIFY,
        )

        assertThat(
            canvas.matches(
                wantTitle = "Crazy In Love",
                wantArtist = "Beyoncé ft. Jay-Z",
            ),
        ).isTrue()

        // A canvas for a different song is refused.
        assertThat(
            canvas.matches(
                wantTitle = "Halo",
                wantArtist = "Beyoncé",
            ),
        ).isFalse()

        // So is one by a different artist.
        assertThat(
            canvas.matches(
                wantTitle = "Crazy In Love",
                wantArtist = "Adele",
            ),
        ).isFalse()
    }

    @Test
    fun testSpotifyCanvasAcceptsTheSameReleasePackagedDifferently() {
        val canvas = CanvasArtwork(
            url = "https://example.com/loop.mp4",
            title = "Crazy In Love",
            artist = "Beyoncé",
            album = "Dangerously in Love",
            source = CanvasSource.SPOTIFY,
        )

        assertThat(
            canvas.matches(
                wantTitle = "Crazy In Love (Remastered 2011)",
                wantArtist = "Beyonce",
            ),
        ).isTrue()

        assertThat(
            canvas.matches(
                wantTitle = "Crazy In Love (feat. Jay-Z)",
                wantArtist = "Beyoncé",
            ),
        ).isTrue()
    }

    @Test
    fun testTitlesThatOnlyShareAWordAreNotTheSameSong() {
        val canvas = CanvasArtwork(
            url = "https://example.com/loop.mp4",
            title = "Love",
            artist = "Someone",
            album = null,
            source = CanvasSource.SPOTIFY,
        )

        assertThat(
            canvas.matches(
                wantTitle = "Love Story",
                wantArtist = "Someone",
            ),
        ).isFalse()
    }

    @Test
    fun testSingleMatchesItsParentAlbum() {
        val canvas = CanvasArtwork(url = "u", title = "Espresso", artist = "Sabrina Carpenter", album = "Short n' Sweet")
        assertThat(canvas.matches("Espresso", "Sabrina Carpenter")).isTrue()
    }

    @Test
    fun testNonLatinNamesAreCompared() {
        assertThat(isSameSong("夜に駆ける", listOf("ヨアソビ"), "夜に駆ける", "ヨアソビ")).isTrue()
        assertThat(isSameSong("夜に駆ける", listOf("ヨアソビ"), "群青", "ヨアソビ")).isFalse()
        assertThat(isSameSong("केसरिया", listOf("प्रीतम"), "केसरिया", "अरिजीत")).isFalse()
    }

    @Test
    fun testRawVideoTitlesMatchTheSong() {
        val artists = listOf("The Weeknd")
        for (raw in listOf(
            "Blinding Lights (Official Video)",
            "Blinding Lights (Lyrics)",
            "Blinding Lights [4K]",
            "The Weeknd - Blinding Lights (Official Music Video)",
        )) {
            assertThat(isSameSong("Blinding Lights", artists, raw, "The Weeknd")).isTrue()
        }
        assertThat(isSameSong("Save Your Tears", artists, "Blinding Lights (Official Video)", "The Weeknd")).isFalse()
    }

    @Test
    fun testFilmAndLongFeatureCreditsAreTheSameSong() {
        assertThat(isSameSong("Kesariya (From \"Brahmastra\")", listOf("Pritam", "Arijit Singh"), "Kesariya", "Pritam, Arijit Singh")).isTrue()
        assertThat(isSameSong("Kesariya - From \"Brahmastra\"", listOf("Pritam"), "Kesariya", "Pritam")).isTrue()
        assertThat(isSameSong("Starboy (feat. Daft Punk and Someone Else)", listOf("The Weeknd"), "Starboy", "The Weeknd")).isTrue()
        assertThat(isSameSong("Kesariya", listOf("Someone"), "Kesariya", "Pritam")).isFalse()
    }
}
