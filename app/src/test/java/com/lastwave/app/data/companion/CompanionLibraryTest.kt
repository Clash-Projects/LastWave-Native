package com.lastwave.app.data.companion

import android.app.Application
import androidx.room.Room
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import com.lastwave.app.data.playlist.PlaylistRepository
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class CompanionLibraryTest {
    @Test
    fun syncImportsEveryPageAndReassemblesSplitPlaylistInOrder() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val library = CompanionLibrary(db, mockk<PlaylistRepository>(relaxed = true))
            val id = UUID.randomUUID().toString()
            val first = CompanionLibraryTrack("abcdefghijk", "First song", "Artist", "Album", 180)
            val second = first.copy(videoId = "lmnopqrstuv", name = "Second song")
            val third = first.copy(videoId = "ABCDEFGHIJK", name = "Third song")
            val emptyPlaylist = CompanionPlaylist(UUID.randomUUID().toString(), "Empty mix", emptyList())
            val older = CompanionListen("First song", "Artist", "Album", 180_000, 10_000)
            val newer = older.copy(title = "Second song", playedAtMillis = 20_000)
            val pages = mapOf(
                null to CompanionLibrarySnapshot(emptyList(), listOf(first), emptyList(), "likes-end"),
                "likes-end" to CompanionLibrarySnapshot(
                    listOf(emptyPlaylist, CompanionPlaylist(id, "Desktop mix", listOf(first, second))),
                    listOf(second), emptyList(), "playlist-part",
                ),
                "playlist-part" to CompanionLibrarySnapshot(
                    listOf(CompanionPlaylist(id, "Desktop mix", listOf(third))),
                    emptyList(), listOf(older), "history-part",
                ),
                "history-part" to CompanionLibrarySnapshot(emptyList(), emptyList(), listOf(newer)),
            )
            val requests = mutableListOf<String?>()
            val uploads = mutableListOf<CompanionLibrarySnapshot>()
            val client = desktopClient { request ->
                val cursor = request.url.queryParameter("cursor")
                requests += cursor
                val body = request.body
                if (cursor == null) {
                    assertEquals("POST", request.method)
                    val buffer = Buffer()
                    checkNotNull(body).writeTo(buffer)
                    uploads += Json.decodeFromString<CompanionLibrarySnapshot>(buffer.readUtf8())
                } else {
                    assertEquals("GET", request.method)
                    assertEquals(null, body)
                }
                Json.encodeToString(pages.getValue(cursor))
            }

            repeat(2) { library.merge(client.syncLibrary(library.snapshot())) }

            assertEquals(pages.keys.toList() + pages.keys.toList(), requests)
            assertEquals(2, uploads.size)
            assertEquals(0, uploads.first().playlists.size)
            val imported = library.snapshot()
            assertEquals(
                listOf(emptyPlaylist, CompanionPlaylist(id, "Desktop mix", listOf(first, second, third))),
                imported.playlists,
            )
            assertEquals(listOf(first, second), imported.likes)
            assertEquals(listOf(newer, older), imported.history)
        } finally {
            db.close()
        }
    }

    @Test
    fun repeatedCursorFailsInsteadOfReturningAnIncompleteLibrary() = runBlocking {
        val initial = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
        val requests = mutableListOf<String?>()
        val client = desktopClient { request ->
            requests += request.url.queryParameter("cursor")
            Json.encodeToString(initial.copy(nextCursor = "repeated"))
        }
        try {
            client.syncLibrary(initial)
            fail("A repeated cursor must stop the sync")
        } catch (error: IOException) {
            assertEquals("Invalid Desktop library cursor", error.message)
        }
        assertEquals(listOf(null, "repeated"), requests)
    }

    @Test
    fun responseWithoutCursorWorksWithSinglePageDesktop() = runBlocking {
        val initial = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
        val client = desktopClient { request ->
            assertEquals("POST", request.method)
            """{"playlists":[],"likes":[],"history":[]}"""
        }
        assertEquals(initial, client.syncLibrary(initial))
    }

    private fun desktopClient(reply: (Request) -> String): CompanionClient {
        val token = "b".repeat(43)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/v1/library", request.url.encodedPath)
            assertEquals("Bearer $token", request.header("Authorization"))
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(reply(request).toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return CompanionClient(CompanionEndpoint("192.168.1.10", 47457, "a".repeat(43)), token, http)
    }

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
