package com.lastwave.app.data.music

import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioStreamMatchingTest {
    private fun api(vararg candidates: YouTubeMusicTrack): InnerTubeMusicApi {
        val api = spyk(
            InnerTubeMusicApi(
                http = mockk(relaxed = true),
                innerTubeXExtractor = mockk(relaxed = true),
                ytAuth = mockk(relaxed = true),
                settingsPreferences = mockk(relaxed = true),
                appContext = mockk(relaxed = true),
            ),
        )
        coEvery { api.searchSongs(any(), any(), any()) } returns candidates.toList()
        coEvery { api.searchMixed(any(), any()) } returns emptyList()
        return api
    }

    // Synthetic search metadata. Album art must not let a speed edit displace studio audio.
    private fun edit(label: String) = YouTubeMusicTrack(
        videoId = "edit",
        title = "Y Que Fue ($label)",
        artist = "Don Miguelo",
        album = "Y Que Fue",
        artworkUrl = "https://lh3.googleusercontent.com/edit",
    )

    private val original = YouTubeMusicTrack(
        videoId = "original",
        title = "Y Que Fue (Official Audio)",
        artist = "Don Miguelo",
        artworkUrl = "https://i.ytimg.com/vi/original/default.jpg",
    )

    @Test
    fun `speed up edit cannot outrank the original`() = runBlocking {
        val picked = api(edit("Speed Up"), original).findBestMatch("Y Que Fue", "Don Miguelo")
        assertEquals("original", picked.videoId)
    }

    @Test
    fun `speedup edit cannot outrank the original`() = runBlocking {
        val picked = api(edit("Speedup"), original).findBestMatch("Y Que Fue", "Don Miguelo")
        assertEquals("original", picked.videoId)
    }

    @Test
    fun `only a speed up edit is refused by every playback fallback`() = runBlocking {
        assertNull(api(edit("Speed Up")).findBestMatchOrNull("Y Que Fue", "Don Miguelo"))
    }

    @Test
    fun `existing sped up and slowed guards still prefer the original`() = runBlocking {
        val picked = api(edit("Sped Up"), edit("Slowed"), original)
            .findBestMatch("Y Que Fue", "Don Miguelo")
        assertEquals("original", picked.videoId)
    }

    @Test
    fun `requested sped up version still resolves`() = runBlocking {
        val picked = api(original, edit("Sped Up"))
            .findBestMatch("Y Que Fue (Sped Up)", "Don Miguelo")
        assertEquals("edit", picked.videoId)
    }

    @Test
    fun `requested slowed version still resolves`() = runBlocking {
        val picked = api(original, edit("Slowed"))
            .findBestMatch("Y Que Fue (Slowed)", "Don Miguelo")
        assertEquals("edit", picked.videoId)
    }

    @Test
    fun `speed up spellings describe the same requested take`() = runBlocking {
        for (label in listOf("Speed Up", "Speedup", "Spedup", "Sped-Up")) {
            val picked = api(original, edit(label))
                .findBestMatchOrNull("Y Que Fue (Sped Up)", "Don Miguelo")
            assertEquals(label, "edit", picked?.videoId)
        }
    }

    @Test
    fun `a one word title resolves equivalent speed labels`() = runBlocking {
        for (label in listOf("Speed Up", "Speedup", "Spedup", "Sped-Up")) {
            val candidate = YouTubeMusicTrack("edit", "Borderline ($label)", "Tame Impala")
            val picked = api(candidate).findBestMatchOrNull("Borderline (Sped Up)", "Tame Impala")
            assertEquals(label, "edit", picked?.videoId)
        }
    }

    @Test
    fun `downloads retain a requested speed edit with a one word title`() = runBlocking {
        val candidate = YouTubeMusicTrack("edit", "Borderline (Speedup)", "Tame Impala")
        val picked = api(candidate).findDownloadCandidates("Borderline (Sped Up)", "Tame Impala")
        assertEquals(listOf("edit"), picked.map { it.videoId })
    }

    @Test
    fun `download candidates exclude speed up edits too`() = runBlocking {
        val picked = api(edit("Speed Up"), original)
            .findDownloadCandidates("Y Que Fue", "Don Miguelo")
        assertEquals(listOf("original"), picked.map { it.videoId })
    }

    @Test
    fun `requested speed up version cannot fall back to studio audio`() = runBlocking {
        assertNull(api(original).findBestMatchOrNull("Y Que Fue (Speed Up)", "Don Miguelo"))
    }

    @Test
    fun `speed label in an artist name is still ignored`() = runBlocking {
        val studio = YouTubeMusicTrack("original", "Speedup - Night Drive (Official Audio)", "Speedup")
        assertEquals("original", api(studio).findBestMatch("Night Drive", "Speedup").videoId)
    }

    @Test
    fun `speed in a song name is preserved`() = runBlocking {
        val studio = YouTubeMusicTrack("original", "Speed of Sound (Official Audio)", "Coldplay")
        assertEquals("original", api(studio).findBestMatch("Speed of Sound", "Coldplay").videoId)
    }
}
