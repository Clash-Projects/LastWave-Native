package com.lastwave.wear.sync

import com.lastwave.core.sync.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearPayloadMappingTest {
    private val sink = FakeDataLayerReceiver()
    private val json = Json

    @Test fun messageAndPersistedStateMapToSamePlayback() {
        val state = WearPlaybackState(songId = "track", shuffleEnabled = true, repeatMode = 2, positionMs = 48000)
        receiveWearPayload(sink, WearableProtocol.PATH_PLAYBACK_MESSAGE, json.encodeToString(state))
        assertEquals(state, sink.state)
        sink.state = null
        receiveWearPayload(sink, WearableProtocol.PATH_PLAYBACK_STATE, json.encodeToString(state))
        assertEquals(state, sink.state)
    }

    @Test fun queueWindowRetainsAbsoluteOffset() {
        val queue = WearQueuePayload(startIndex = 40, currentIndex = 8,
            tracks = listOf(WearTrackItem("track", "Title", "Artist")))
        receiveWearPayload(sink, WearableProtocol.PATH_QUEUE_STATE, json.encodeToString(queue))
        assertEquals(queue, sink.queue)
    }

    @Test fun emptySelectionClearsWatchPlaylists() {
        receiveWearPayload(sink, WearableProtocol.PATH_SYNCED_PLAYLISTS, json.encodeToString(WearPlaylistsPayload()))
        assertEquals(emptyList<WearPlaylistItem>(), sink.playlists)
    }

    @Test fun lyricsWindowRetainsTrackAndLineOffset() {
        val lyrics = WearLyricsPayload(songId = "track", isSynced = true, startIndex = 60, totalLines = 200,
            lines = listOf(WearLyricLine(120000, "Current line")))
        receiveWearPayload(sink, WearableProtocol.PATH_LYRICS_RESPONSE, json.encodeToString(lyrics))
        assertEquals(lyrics, sink.lyrics)
    }

    @Test fun playlistPagesMapFromMessageAndPersistentSnapshot() {
        val page = WearPlaylistTracksResponse("playlist", "Title", offset = 40, totalCount = 96)
        receiveWearPayload(sink, WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE, json.encodeToString(page))
        assertEquals(page, sink.page)
        sink.page = null
        receiveWearPayload(sink, WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX + "playlist", json.encodeToString(page))
        assertEquals(page, sink.page)
    }

    @Test fun unrelatedPathsAreIgnored() {
        receiveWearPayload(sink, "/other-app/data", json.encodeToString(WearPlaybackState(songId = "ignored")))
        assertNull(sink.state)
    }

    @Test fun theLikeAnswerReachesTheWatch() {
        val receiver = FakeDataLayerReceiver()
        receiveWearPayload(receiver, WearableProtocol.PATH_LIKE_RESPONSE, Json.encodeToString(WearLikeState("song", true)))
        assertEquals(WearLikeState("song", true), receiver.like)
    }

    private class FakeDataLayerReceiver : WearPayloadReceiver {
        var state: WearPlaybackState? = null
        var queue: WearQueuePayload? = null
        var playlists: List<WearPlaylistItem>? = null
        var page: WearPlaylistTracksResponse? = null
        var lyrics: WearLyricsPayload? = null
        override fun updatePhonePlaybackState(state: WearPlaybackState) { this.state = state }
        override fun updatePhoneQueue(queue: WearQueuePayload) { this.queue = queue }
        override fun updateSyncedPlaylists(playlists: List<WearPlaylistItem>) { this.playlists = playlists }
        override fun updatePlaylistPage(page: WearPlaylistTracksResponse) { this.page = page }
        override fun updateLyrics(payload: WearLyricsPayload) { lyrics = payload }
        var like: WearLikeState? = null
        override fun updateLike(state: WearLikeState) { like = state }
    }
}
