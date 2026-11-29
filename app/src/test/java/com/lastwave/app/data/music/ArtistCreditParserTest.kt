package com.lastwave.app.data.music

import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Regression tests for issue #788: multi-artist songs showed only the first artist. */
class ArtistCreditParserTest {

    private lateinit var api: InnerTubeMusicApi
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        api = InnerTubeMusicApi(
            http = mockk(relaxed = true),
            streamExtractor = mockk(relaxed = true),
            innerTubeXExtractor = mockk(relaxed = true),
            ytAuth = mockk(relaxed = true),
            settingsPreferences = mockk(relaxed = true),
            appContext = mockk(relaxed = true),
        )
    }

    private fun artistRun(name: String, id: String) =
        """{ "text": "$name", "navigationEndpoint": { "browseEndpoint": { "browseId": "$id" } } }"""

    private fun text(t: String) = """{ "text": "$t" }"""

    @Test
    fun playlistPanelSong_keepsAllLinkedArtists() {
        val runs = listOf(
            artistRun("Arijit Singh", "UC1"), text(", "),
            artistRun("Shreya Ghoshal", "UC2"), text(" & "),
            artistRun("Pritam", "UC3"), text(" • "),
            artistRun("Some Album", "MPREb_1"), text(" • "), text("2024"),
        ).joinToString(",")
        val el = json.parseToJsonElement(
            """{ "playlistPanelVideoRenderer": { "videoId": "v1",
                 "title": { "runs": [{ "text": "Song" }] },
                 "longBylineText": { "runs": [ $runs ] } } }"""
        )
        val track = api.parsePlaylistPanelItem(el)!!
        assertEquals("Arijit Singh, Shreya Ghoshal & Pritam", track.artist)
        assertEquals("Some Album", track.album)
    }

    @Test
    fun responsiveListSong_doesNotMergeArtistColumnWithAlbumColumn() {
        val el = json.parseToJsonElement(
            """{ "videoId": "v2", "flexColumns": [
                 { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Song" }] } } },
                 { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [
                     ${artistRun("Drake", "UCa")}, ${text(" & ")}, ${artistRun("21 Savage", "UCb")} ] } } },
                 { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [
                     ${artistRun("Her Loss", "MPREb_2")} ] } } }
               ] }"""
        ).let { it as kotlinx.serialization.json.JsonObject }
        val track = api.parseSong(el)!!
        assertEquals("Drake & 21 Savage", track.artist)
        assertEquals("Her Loss", track.album)
    }

    @Test
    fun singleArtist_unchanged() {
        val el = json.parseToJsonElement(
            """{ "playlistPanelVideoRenderer": { "videoId": "v3",
                 "title": { "runs": [{ "text": "Song" }] },
                 "longBylineText": { "runs": [ ${artistRun("Adele", "UCx")}, ${text(" • ")}, ${text("25")} ] } } }"""
        )
        assertEquals("Adele", api.parsePlaylistPanelItem(el)!!.artist)
    }

    @Test
    fun unlinkedArtists_fallBackToFirstArtistLikeSegment() {
        val el = json.parseToJsonElement(
            """{ "playlistPanelVideoRenderer": { "videoId": "v4",
                 "title": { "runs": [{ "text": "Song" }] },
                 "longBylineText": { "runs": [ ${text("Song")}, ${text(" • ")}, ${text("A & B")}, ${text(" • ")}, ${text("1.2M views")} ] } } }"""
        )
        assertEquals("A & B", api.parsePlaylistPanelItem(el)!!.artist)
    }
}
