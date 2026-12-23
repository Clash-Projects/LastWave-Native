package com.lastwave.app.sync

import com.lastwave.core.sync.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WearPhoneRequestsTest {
    private val json = Json

    @Test fun commandMappingPreservesAbsoluteIndexAndTrackIdentity() = runTest {
        val phone = FakePhone()
        val command = PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX, trackIndex = 72, songId = "song-72")
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_COMMAND, json.encodeToString(command).toByteArray())
        assertEquals(listOf(command), phone.commands)
        assertEquals(listOf("playback:watch"), phone.events)
    }

    @Test fun hiddenWatchStopsTheSessionWithoutRequestingMoreData() = runTest {
        val phone = FakePhone()
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_VISIBILITY,
            json.encodeToString(WearVisibility(false)).toByteArray())
        assertEquals(listOf("visible:watch:false"), phone.events)
        assertTrue(phone.sent.isEmpty())
    }

    @Test fun deliveredStateRequestReturnsSnapshotToItsSource() = runTest {
        val phone = FakePhone()
        WearPhoneRequests(phone).receive("delivered-watch", WearableProtocol.PATH_STATE_REQUEST, byteArrayOf())
        assertEquals(listOf("snapshot:delivered-watch"), phone.events)
    }

    @Test fun rejectsUnrelatedPathsAndOversizedMessagesBeforeCommands() = runTest {
        val phone = FakePhone()
        val request = json.encodeToString(PlaybackCommand(PlaybackCommand.Action.PLAY)).toByteArray()
        WearPhoneRequests(phone).receive("watch", "/other/command", request)
        assertTrue(phone.commands.isEmpty())
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_COMMAND, ByteArray(90_001))
        assertTrue(phone.commands.isEmpty())
        assertTrue(phone.events.isEmpty())
    }

    @Test fun playlistPageRequestAndResponsePreserveOffset() = runTest {
        val phone = FakePhone()
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST,
            json.encodeToString(WearPlaylistTracksRequest("7", offset = 40)).toByteArray())
        val (node, path, encoded) = phone.sent.single()
        assertEquals("watch", node)
        assertEquals(WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE, path)
        assertEquals(40, json.decodeFromString<WearPlaylistTracksResponse>(encoded).offset)
        assertEquals(40, phone.cachedPages.single().offset)
    }

    @Test fun playlistPageResponseStillSendsWhenCacheFails() = runTest {
        val phone = FakePhone().apply { failCache = true }
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST,
            json.encodeToString(WearPlaylistTracksRequest("7", offset = 0)).toByteArray())
        val (_, path, _) = phone.sent.single()
        assertEquals(WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE, path)
    }

    @Test fun likeAnswersForTheSongThatWasAskedAbout() = runTest {
        val phone = FakePhone()
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_LIKE_REQUEST,
            json.encodeToString(WearLikeRequest("song", "Title", "Artist", toggle = true)).toByteArray())
        val (_, path, encoded) = phone.sent.single()
        assertEquals(WearableProtocol.PATH_LIKE_RESPONSE, path)
        assertEquals(WearLikeState("song", true), json.decodeFromString<WearLikeState>(encoded))
    }

    @Test fun onlyRealYouTubeIdsAreUsedForSongsPlayedOnTheWatch() {
        assertEquals("abcdefghijk", watchSong("abcdefghijk", "Title", "Artist").videoId)
        assertNull(watchSong("title|artist", "Title", "Artist").videoId)
    }

    @Test fun lyricTimeoutCompletesWithEmptyPayloadForRequestedTrack() = runTest {
        val phone = FakePhone()
        phone.lyricDelay = 9_000
        WearPhoneRequests(phone).receive("watch", WearableProtocol.PATH_LYRICS_REQUEST,
            json.encodeToString(WearLyricsRequest("song", "Title", "Artist", positionMs = 90_000)).toByteArray())
        val (_, path, encoded) = phone.sent.single()
        assertEquals(WearableProtocol.PATH_LYRICS_RESPONSE, path)
        val payload = json.decodeFromString<WearLyricsPayload>(encoded)
        assertEquals("song", payload.songId)
        assertTrue(payload.lines.isEmpty())
    }

    private class FakePhone : WearPhoneEndpoint {
        var lyricDelay = 0L
        var failCache = false
        val commands = mutableListOf<PlaybackCommand>()
        val events = mutableListOf<String>()
        val sent = mutableListOf<Triple<String, String, String>>()
        val cachedPages = mutableListOf<WearPlaylistTracksResponse>()
        override suspend fun setVisible(nodeId: String, visible: Boolean) { events += "visible:$nodeId:$visible" }
        override suspend fun sendSnapshot(nodeId: String) { events += "snapshot:$nodeId" }
        override suspend fun sendPlaybackState(nodeId: String) { events += "playback:$nodeId" }
        override suspend fun getSyncedWatchPlaylists() = emptyList<WearPlaylistItem>()
        override suspend fun playlistPage(request: WearPlaylistTracksRequest) = WearPlaylistTracksResponse(
            playlistId = request.playlistId, playlistTitle = "Playlist", offset = request.offset, totalCount = 100)
        override suspend fun cachePlaylistPage(page: WearPlaylistTracksResponse) {
            if (failCache) error("Cache failed")
            cachedPages += page
        }
        override suspend fun lyrics(request: WearLyricsRequest): WearLyricsPayload {
            delay(lyricDelay)
            return WearLyricsPayload(request.songId)
        }
        override suspend fun like(request: WearLikeRequest) = WearLikeState(request.songId, request.toggle)
        override suspend fun command(command: PlaybackCommand) { commands += command }
        override suspend fun send(nodeId: String, path: String, payload: String) { sent += Triple(nodeId, path, payload) }
    }
}
