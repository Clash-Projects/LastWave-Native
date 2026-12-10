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
import org.junit.Assert.assertTrue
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
    fun downloadRejectsPagesThatExceedTheCumulativeByteBudget() = runBlocking {
        val initial = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
        val pageBytes = 7 * 1024 * 1024 / 2
        var requests = 0
        val client = desktopClient {
            Json.encodeToString(initial.copy(nextCursor = "page-${++requests}")).padEnd(pageBytes, ' ')
        }

        val failure = runCatching { client.syncLibrary(initial) }.exceptionOrNull()

        assertEquals(413, (failure as? CompanionRequestException)?.status)
        assertEquals((LIBRARY_DOWNLOAD_LIMIT / pageBytes).toInt() + 1, requests)
    }

    @Test
    fun downloadRejectsTooManyPagesEvenWhenTheyHaveUniqueCursors() = runBlocking {
        val initial = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
        var requests = 0
        val client = desktopClient {
            Json.encodeToString(initial.copy(nextCursor = "page-${++requests}"))
        }

        val failure = runCatching { client.syncLibrary(initial) }.exceptionOrNull()

        assertEquals(413, (failure as? CompanionRequestException)?.status)
        assertEquals(LIBRARY_PAGE_LIMIT, requests)
    }

    @Test
    fun downloadRejectsOversizedCursorBeforeRequestingAnotherPage() = runBlocking {
        val initial = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
        var requests = 0
        val client = desktopClient {
            requests++
            Json.encodeToString(initial.copy(nextCursor = "a".repeat(2048)))
        }

        val failure = runCatching { client.syncLibrary(initial) }.exceptionOrNull()

        assertEquals("Invalid Desktop library cursor", failure?.message)
        assertEquals(1, requests)
    }

    @Test
    fun syncCanUploadAPlaylistLargerThanOneRequestAfterImportingIt() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val library = CompanionLibrary(db, mockk<PlaylistRepository>(relaxed = true))
            val id = UUID.randomUUID().toString()
            val artist = "é".repeat(2_000)
            val tracks = List(4_500) { index ->
                CompanionLibraryTrack(index.toString().padStart(11, '0'), "Track $index", artist, "Album", 180)
            }
            val pages = tracks.chunked(900)
            val empty = CompanionLibrarySnapshot(emptyList(), emptyList(), emptyList())
            val liked = tracks.first().copy(artist = "Artist")
            val listen = CompanionListen(liked.name, liked.artist, liked.album, 180_000, 10_000)
            fun exportPage(request: Request): String {
                val page = request.url.queryParameter("cursor")?.toInt() ?: 0
                assertEquals(null, request.url.queryParameter("export"))
                val nextCursor = (page + 1).takeIf { it < pages.size }?.toString()
                return Json.encodeToString(CompanionLibrarySnapshot(
                    listOf(CompanionPlaylist(id, "Desktop mix", pages[page])),
                    if (page == 0) listOf(liked) else emptyList(),
                    if (nextCursor == null) listOf(listen) else emptyList(),
                    nextCursor,
                ))
            }
            library.merge(desktopClient(::exportPage).syncLibrary(library.snapshot()))

            val imported = library.snapshot()
            assertEquals(tracks, imported.playlists.single().tracks)
            assertTrue(Json.encodeToString(imported).encodeToByteArray().size > LIBRARY_BODY_LIMIT)
            val uploadedIds = mutableListOf<String>()
            val uploadedLikes = mutableListOf<CompanionLibraryTrack>()
            val uploadedHistory = mutableListOf<CompanionListen>()
            val exportFlags = mutableListOf<String?>()
            val retryClient = desktopClient { request ->
                if (request.method == "GET") return@desktopClient exportPage(request)
                assertEquals("POST", request.method)
                val export = request.url.queryParameter("export")
                exportFlags += export
                val body = checkNotNull(request.body)
                assertTrue(body.contentLength() <= LIBRARY_BODY_LIMIT)
                val buffer = Buffer()
                body.writeTo(buffer)
                val upload = Json.decodeFromString<CompanionLibrarySnapshot>(buffer.readUtf8())
                for (playlist in upload.playlists) {
                    assertEquals(id, playlist.id)
                    assertEquals("Desktop mix", playlist.title)
                    uploadedIds += playlist.tracks.map { it.videoId }
                }
                uploadedLikes += upload.likes
                uploadedHistory += upload.history
                if (export == "false") Json.encodeToString(empty) else exportPage(request)
            }

            library.merge(retryClient.syncLibrary(imported))

            assertEquals(listOf("false", "false", null), exportFlags)
            assertEquals(tracks.map { it.videoId }, uploadedIds)
            assertEquals(listOf(liked), uploadedLikes)
            assertEquals(listOf(listen), uploadedHistory)
            assertEquals(imported, library.snapshot())
        } finally {
            db.close()
        }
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
