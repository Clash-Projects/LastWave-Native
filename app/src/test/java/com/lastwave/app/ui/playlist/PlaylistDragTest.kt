package com.lastwave.app.ui.playlist

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import org.junit.Test

class PlaylistDragTest {
    private val tracks = List(20) { GeneratedTrack("Song $it", "Artist") }

    @Test
    fun fastDragCrossesSeveralMidpointsInEitherDirection() {
        val rows = listOf(PlaylistDragSlot(2, 20f), PlaylistDragSlot(3, 63f), PlaylistDragSlot(4, 124f),
            PlaylistDragSlot(5, 193f), PlaylistDragSlot(6, 244f))
        assertThat(playlistDragTarget(2, 230f, rows)).isEqualTo(5)
        assertThat(playlistDragTarget(6, 30f, rows)).isEqualTo(3)
        assertThat(playlistDragTarget(4, 193f, rows)).isNull()
    }

    @Test
    fun edgeScrollCanMovePastRowsThatAreNoLongerVisible() {
        val rows = (5..9).map { PlaylistDragSlot(it, (it - 4) * 50f) }
        assertThat(playlistDragScrollDirection(300f, 0, 280, 64f)).isEqualTo(1)
        assertThat(playlistDragTarget(2, 300f, rows)).isEqualTo(9)
        assertThat(playlistDragScrollDirection(-20f, 0, 280, 64f)).isEqualTo(-1)
        assertThat(playlistDragTarget(12, -20f, rows)).isEqualTo(5)
        assertThat(playlistDragScrollDirection(140f, 0, 280, 64f)).isEqualTo(0)
    }

    @Test
    fun dropSavesOneMoveForTheDraggedOccurrence() {
        val repeatedTracks = tracks.toMutableList().apply { this[2] = this[0] }
        val key = playlistTrackKeys(repeatedTracks)[2]
        val down = PlaylistDrag(repeatedTracks, key, 1, 60, 2)
        val moved = down.moveTo(8).moveTo(17)
        assertThat(moved.order).containsExactlyElementsIn(repeatedTracks.indices.toMutableList().apply {
            add(17, removeAt(2))
        }).inOrder()
        assertThat(moved.drop(repeatedTracks, released = true)).isEqualTo(2 to 17)
    }

    @Test
    fun cancellationChangedTracksAndReturnToOriginDoNotSave() {
        val down = PlaylistDrag(tracks, "key", 1, 60, 18)
        val moved = down.moveTo(2)
        assertThat(moved.drop(tracks, released = true)).isEqualTo(18 to 2)
        assertThat(moved.drop(tracks, released = false)).isNull()
        assertThat(moved.drop(tracks.dropLast(1), released = true)).isNull()
        assertThat(moved.moveTo(18).drop(tracks, released = true)).isNull()
    }
}
