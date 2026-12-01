package com.lastwave.core.sync

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WearableProtocolTest {
    @Test fun queueWindowKeepsAbsoluteOffsetAtBeginningMiddleAndEnd() {
        assertEquals(0, queueWindowStart(100, 0))
        assertEquals(30, queueWindowStart(100, 50))
        assertEquals(60, queueWindowStart(100, 99))
        assertEquals(0, queueWindowStart(10, 9))
        assertEquals(0, queueWindowStart(0, -1))
    }

    @Test fun lyricsWindowFollowsSeekInBothDirectionsWithoutSendingWholeSong() {
        val full = WearLyricsPayload("song", isSynced = true,
            lines = List(200) { WearLyricLine(it * 1_000L, "Line $it") })
        val middle = full.windowAt(100_500)
        assertEquals(96, middle.startIndex)
        assertEquals(200, middle.totalLines)
        assertEquals(13, middle.lines.size)
        assertEquals(100_000L, middle.lines[4].timeMs)
        assertNull(middle.plainLyrics)
        assertEquals(0, full.windowAt(500).startIndex)
        assertEquals(195, full.windowAt(199_500).startIndex)
        assertEquals(5, full.windowAt(199_500).lines.size)
        assertEquals(6, full.windowAt(10_000).startIndex)
    }

    @Test fun staticLyricsAreBoundedAndDoNotDuplicateLineData() {
        val plain = WearLyricsPayload("song", lines = List(500) { WearLyricLine(0, "x".repeat(100)) })
            .windowAt(0)
        assertTrue(plain.lines.isEmpty())
        assertEquals(16_000, plain.plainLyrics?.length)
        assertFalse(plain.isSynced)
    }

    @Test fun playlistSelectionDoesNotExposeAnythingWhenEmptyOrDeleted() {
        val all = listOf(WearPlaylistItem("1", "One"), WearPlaylistItem("2", "Two"))
        assertTrue(selectWatchPlaylists(all, emptySet()).isEmpty())
        assertTrue(selectWatchPlaylists(all, setOf("deleted")).isEmpty())
        assertEquals(listOf(all[1]), selectWatchPlaylists(all, setOf("2")))
    }

    @Test fun playbackAdvancesLocallyButNotWhilePausedOrBuffering() {
        val state = WearPlaybackState(positionMs = 1_000, durationMs = 10_000,
            isPlaying = true, playbackSpeed = 2f, updatedAtEpochMs = 1_000)
        assertEquals(5_000L, state.extrapolatedPositionMs(3_000))
        assertEquals(10_000L, state.extrapolatedPositionMs(100_000))
        assertEquals(1_000L, state.copy(isPlaying = false).extrapolatedPositionMs(3_000))
        assertEquals(1_000L, state.copy(isBuffering = true).extrapolatedPositionMs(3_000))
    }

    @Test fun commandAndWindowRoundTripKeepAbsoluteQueueIndices() {
        val command = PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX, trackIndex = 51, songId = "duplicate")
        assertEquals(command, Json.decodeFromString<PlaybackCommand>(Json.encodeToString(command)))
        val queue = WearQueuePayload(startIndex = 30, currentIndex = 21,
            tracks = listOf(WearTrackItem("duplicate", "Song", "Artist")))
        assertEquals(51, Json.decodeFromString<WearQueuePayload>(Json.encodeToString(queue)).let { it.startIndex + it.currentIndex })
    }
}
