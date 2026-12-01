package com.lastwave.app.sync

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.core.sync.PlaybackCommand
import org.junit.Assert.*
import org.junit.Test

class WearQueueSelectionTest {
    @Test fun absoluteIndexSelectsTheTappedDuplicate() {
        val tracks = List(100) { PlayableTrack("Song", "Artist", videoId = "same") }
        val command = PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX, songId = "same", trackIndex = 72)
        assertEquals(72, command.queueTargetIndex(tracks))
    }

    @Test fun rejectsOldWindowAfterTheQueueWasReordered() {
        val tracks = listOf(PlayableTrack("One", "Artist", videoId = "one"), PlayableTrack("Two", "Artist", videoId = "two"))
        val command = PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX, songId = "two", trackIndex = 1)
        assertEquals(1, command.queueTargetIndex(tracks))
        assertNull(command.queueTargetIndex(tracks.reversed()))
        assertNull(command.copy(trackIndex = -1).queueTargetIndex(tracks))
        assertNull(command.copy(trackIndex = 100).queueTargetIndex(tracks))
        assertNull(command.copy(songId = null).queueTargetIndex(tracks))
    }

    @Test fun localRowsUseFileIdentityInsteadOfMatchingTitles() {
        val first = PlayableTrack("Same title", "Artist", playbackUrl = "/audio/first.flac")
        val second = first.copy(playbackUrl = "/audio/second.flac")
        val command = PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX, songId = second.wearId(), trackIndex = 1)
        assertNotEquals(first.wearId(), second.wearId())
        assertEquals(1, command.queueTargetIndex(listOf(first, second)))
    }
}
