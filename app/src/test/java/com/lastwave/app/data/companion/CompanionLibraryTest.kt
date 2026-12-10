package com.lastwave.app.data.companion

import android.app.Application
import androidx.room.Room
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import com.lastwave.app.data.playlist.PlaylistRepository
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class CompanionLibraryTest {
    @Test
    fun retryKeepsPlaylistIdentityAndImportsLikesAndHistoryOnce() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            db.savedPlaylistDao().upsert(SavedPlaylistEntity(1, "Phone mix", "", "custom",
                """[{"name":"Offline","artist":"Artist","url":"file:///private/song.flac"}]""", 10))
            val sync = CompanionLibrary(db, mockk<PlaylistRepository>(relaxed = true))
            val first = sync.snapshot().playlists.single()
            assertEquals(emptyList<CompanionLibraryTrack>(), first.tracks)
            val track = CompanionLibraryTrack("abcdefghijk", "Song", "Artist", "Album", 180)
            val remote = CompanionLibrarySnapshot(
                listOf(CompanionPlaylist(first.id, "Remote rename", listOf(track))), listOf(track),
                listOf(CompanionListen("Song", "Artist", "Album", 180_000, 12_345_678)),
            )
            sync.merge(remote)
            sync.merge(remote)
            val merged = sync.snapshot()
            assertEquals(listOf(CompanionPlaylist(first.id, "Phone mix", listOf(track))), merged.playlists)
            assertEquals(listOf(track), merged.likes)
            assertEquals(remote.history, merged.history)
            assertFalse(merged.toString().contains("file:///"))
            assertEquals(true, db.savedPlaylistDao().getById(1)?.tracksJson?.contains("file:///private/song.flac"))
        } finally {
            db.close()
        }
    }
}
