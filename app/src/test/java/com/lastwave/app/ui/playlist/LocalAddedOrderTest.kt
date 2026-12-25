package com.lastwave.app.ui.playlist

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalAddedOrderTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun addedSortUsesTheMediaIdOrTheFileDate() {
        val newer = folder.newFile("a.mp3").apply { setLastModified(2_000_000) }
        val older = folder.newFile("b.mp3").apply { setLastModified(1_000_000) }
        val tracks = listOf(
            GeneratedTrack("Newer file", "Artist", url = newer.path),
            GeneratedTrack("Older file", "Artist", url = older.path),
            GeneratedTrack("Media id", "Artist", url = "content://media/external/audio/media/42"),
            GeneratedTrack("Missing file", "Artist", url = "/gone/c.mp3"),
        )

        val sorted = sortLocalTracks(tracks, LocalSortMode.ADDED, ascending = true, addedOrder = localAddedOrder(tracks))

        assertThat(sorted.map { it.name })
            .containsExactly("Missing file", "Media id", "Older file", "Newer file").inOrder()
    }
}
