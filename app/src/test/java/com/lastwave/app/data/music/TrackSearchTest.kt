package com.lastwave.app.data.music

import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackSearchTest {
    private val api = InnerTubeMusicApi(
        http = mockk(relaxed = true),
        innerTubeXExtractor = mockk(relaxed = true),
        ytAuth = mockk(relaxed = true),
        settingsPreferences = mockk(relaxed = true),
        appContext = mockk(relaxed = true),
    )

    private fun watch(id: String, type: String) =
        """"navigationEndpoint":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":
            {"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_$type"}}}}"""

    private fun column(run: String) =
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[$run]}}}"""

    private fun row(id: String, type: String, title: String, artist: String) =
        """{"musicResponsiveListItemRenderer":{"flexColumns":[
            ${column("""{"text":"$title",${watch(id, type)}}""")},${column("""{"text":"$artist"}""")}]}}"""

    private fun card(id: String, type: String, title: String, artist: String, contents: String = "") =
        """{"musicCardShelfRenderer":{"title":{"runs":[{"text":"$title",${watch(id, type)}}]},
            "subtitle":{"runs":[{"text":"$artist"}]},"contents":[$contents]}}"""

    private fun merged(songs: List<YouTubeMusicTrack>, vararg results: String) =
        api.mergeTopResults(songs, Json.parseToJsonElement("""{"contents":[${results.joinToString(",")}]}""")).map { it.videoId }

    private val songs = listOf(
        YouTubeMusicTrack("song1", "My Only Vice (feat. The Weeknd)", "Justice, The Weeknd & Grand Theft Auto VI"),
        YouTubeMusicTrack("song2", "Sacrifice", "The Weeknd"),
    )

    @Test
    fun videoOnlyReleaseFromTheTopCardJoinsTheSongs() {
        val result = merged(
            songs,
            card(
                "song1", "ATV", "My Only Vice (feat. The Weeknd)", "Justice, The Weeknd & Grand Theft Auto VI",
                contents = row("collab", "OMV", "My Only Vice", "The Weeknd, Michael McDonald & Justice"),
            ),
            row("late", "ATV", "Heartless", "The Weeknd"),
        )
        assertEquals(listOf("song1", "collab", "song2", "late"), result)
    }

    @Test
    fun officialTopResultMissingFromSongsLeads() {
        assertEquals(
            listOf("new", "song1", "song2"),
            merged(songs, card("new", "OMV", "Brand New", "The Weeknd & Someone")),
        )
    }

    @Test
    fun dubsOfOneSongAreDifferentReleases() {
        val hindi = YouTubeMusicTrack("hi", "Srivalli (Hindi Version)", "Sid Sriram")
        assertEquals(
            listOf("hi", "ta"),
            merged(
                listOf(hindi),
                row("ta", "OMV", "Srivalli (Tamil Version)", "Sid Sriram"),
                row("hi2", "OMV", "Srivalli (Hindi Version)", "Sid Sriram"),
            ),
        )
    }

    @Test
    fun oneVideoCreditedTwoWaysIsListedOnce() {
        assertEquals(
            listOf("new", "song1", "song2"),
            merged(
                songs,
                card("new", "OMV", "Brand New", "The Weeknd & Someone"),
                row("new", "OMV", "Brand New Song", "The Weeknd"),
            ),
        )
    }

    @Test
    fun fanUploadsEpisodesAndVideoTwinsStayOut() {
        assertEquals(
            listOf("song1", "song2"),
            merged(
                songs,
                row("fan", "UGC", "The Weeknd - My Only Vice Lyrics", "Fan Channel"),
                row("pod", "PODCAST_EPISODE", "The Weeknd reviewed", "Some Podcast"),
                row("twin", "OMV", "Sacrifice (Official Video)", "The Weeknd"),
            ),
        )
    }
}
