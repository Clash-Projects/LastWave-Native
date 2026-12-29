package com.lastwave.wear.playback

import com.lastwave.core.sync.WearTrackItem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchPlaybackTest {
    @Test fun oneBadSongIsSkippedButALostConnectionWaits() {
        assertEquals(AfterError.STOP, afterError(offline = true, refused = true, failures = 1, hasNext = true))
        assertEquals(AfterError.RETRY, afterError(offline = false, refused = false, failures = 1, hasNext = true))
        assertEquals(AfterError.SKIP, afterError(offline = false, refused = false, failures = 2, hasNext = true))
        assertEquals(AfterError.SKIP, afterError(offline = false, refused = true, failures = 1, hasNext = true))
        assertEquals(AfterError.STOP, afterError(offline = false, refused = true, failures = 1, hasNext = false))
        assertEquals(AfterError.STOP, afterError(offline = false, refused = true, failures = 7, hasNext = true))
    }

    @Test fun onlyTheSameSongByTheSameArtistIsPlayedForADownload() {
        fun row(id: String, title: String, about: String) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$title"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$about"}]}}}]}}"""
        val answer = Json.parseToJsonElement("""{"contents":[${row("coverversio", "Midnight City", "Some Band")},
            ${row("liveversion", "Midnight City Live", "M83")},${row("rightanswer", "Midnight City", "M83 - Hurry Up")}]}""")
        assertEquals("rightanswer", matchingSong(answer, "Midnight City (feat. Someone)", "M83"))
        assertNull(matchingSong(answer, "Reunion", "M83"))
        assertNull(matchingSong(answer, "Midnight City", ""))
    }

    @Test fun thePlayerGetsTheLargeCoverNotThePhonesSmallCopy() {
        val track = WearTrackItem("id", "Title", "Artist", artworkUrl = "file:///small.png", remoteArtworkUrl = "https://a/b=w96-h96-l90")
        assertEquals("https://a/b=w320-h320-l90", track.fullCover())
        assertEquals("file:///small.png", track.copy(remoteArtworkUrl = null).fullCover())
    }
}
