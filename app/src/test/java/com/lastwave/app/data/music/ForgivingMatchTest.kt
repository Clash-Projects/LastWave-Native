package com.lastwave.app.data.music

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The last-resort pick relaxes the title only: failing to resolve beats another song. */
class ForgivingMatchTest {
    private fun match(title: String, artist: String, vararg found: YouTubeMusicTrack): String? = runBlocking {
        val api = spyk(
            InnerTubeMusicApi(
                http = mockk(relaxed = true),
                innerTubeXExtractor = mockk(relaxed = true),
                ytAuth = mockk(relaxed = true),
                settingsPreferences = mockk(relaxed = true),
                appContext = mockk(relaxed = true),
            ),
        )
        coEvery { api.searchSongs(any(), any(), any()) } returns found.toList()
        coEvery { api.searchMixed(any(), any()) } returns emptyList()
        api.findBestMatchOrNull(title, artist)?.videoId
    }

    @Test
    fun `another artist's song sharing title words is refused`() {
        // Issue #790: this one played instead.
        val wrong = YouTubeMusicTrack("wrong", "Hidey Ma Ta", "Sushant Ghimire")
        assertThat(match("Tesailey Hidey Ma", "The Elements", wrong)).isNull()
    }

    @Test
    fun `another song by the same artist is refused even when it holds every word`() {
        fun swift(title: String) = YouTubeMusicTrack("wrong", title, "Taylor Swift")
        assertThat(match("This Love", "Taylor Swift", swift("You Are In Love"))).isNull()
        assertThat(match("Stay", "Taylor Swift", swift("All You Had to Do Was Stay"))).isNull()
        assertThat(match("All You Had to Do Was Stay", "Taylor Swift", swift("Stay Stay Stay"))).isNull()
    }

    @Test
    fun `another song from the same film is refused`() {
        val wrong = YouTubeMusicTrack("wrong", "Hum Mar Jayenge | Aashiqui 2", "Arijit Singh")
        assertThat(match("Tum Hi Ho | Aashiqui 2", "Arijit Singh", wrong)).isNull()
    }

    @Test
    fun `a title without words does not take any song by the artist`() {
        val wrong = YouTubeMusicTrack("wrong", "Shape of You", "Ed Sheeran")
        assertThat(match("÷", "Ed Sheeran", wrong)).isNull()
    }

    @Test
    fun `an unknown artist cannot vouch for a loose title`() {
        val wrong = YouTubeMusicTrack("wrong", "Love Me Like You Do", "Ellie Goulding")
        assertThat(match("Love", "Unknown artist", wrong)).isNull()
    }

    @Test
    fun `a title that is one part of a longer one still resolves`() {
        fun arijit(title: String, artist: String = "Arijit Singh") = YouTubeMusicTrack("right", title, artist)
        val piped = "Aashiqui 2 Movie Songs | Tum Hi Ho | Aditya Roy Kapur"
        assertThat(match(piped, "Arijit Singh", arijit("Tum Hi Ho"))).isEqualTo("right")
        assertThat(match(piped, "Arijit Singh", arijit("Tum Hi Ho (feat. Mithoon)"))).isEqualTo("right")
        assertThat(match(piped, "Arijit Singh", arijit("Arijit Singh - Tum Hi Ho", "T-Series"))).isEqualTo("right")
        assertThat(match("Tum Hi Ho", "Arijit Singh", arijit(piped))).isEqualTo("right")
        assertThat(match("Brahmastra | Kesariya | Ranbir Alia", "Arijit Singh", arijit("Kesariya (From \"Brahmastra\")")))
            .isEqualTo("right")
    }

    @Test
    fun `a song named after its artist still resolves`() {
        val right = YouTubeMusicTrack("right", "Talk Talk", "Talk Talk")
        assertThat(match("The Party's Over | Talk Talk", "Talk Talk", right)).isEqualTo("right")
        assertThat(match("Talk Talk", "Talk Talk", YouTubeMusicTrack("right", "The Party's Over | Talk Talk", "Talk Talk")))
            .isEqualTo("right")
    }

    @Test
    fun `excluded video ids are not returned by the fallback`() = runBlocking {
        val api = spyk(
            InnerTubeMusicApi(
                http = mockk(relaxed = true),
                innerTubeXExtractor = mockk(relaxed = true),
                ytAuth = mockk(relaxed = true),
                settingsPreferences = mockk(relaxed = true),
                appContext = mockk(relaxed = true),
            ),
        )
        val excluded = YouTubeMusicTrack("bad", "Tum Hi Ho", "Arijit Singh")
        val fallback = YouTubeMusicTrack("good", "Tum Hi Ho (feat. Mithoon)", "Arijit Singh")
        coEvery { api.searchSongs(any(), any(), any()) } returns listOf(excluded, fallback)
        coEvery { api.searchMixed(any(), any()) } returns emptyList()
        val picked = api.findBestMatch(
            title = "Aashiqui 2 Movie Songs | Tum Hi Ho",
            artist = "Arijit Singh",
            excludedVideoId = "bad",
        )
        assertThat(picked.videoId).isEqualTo("good")
    }
}
