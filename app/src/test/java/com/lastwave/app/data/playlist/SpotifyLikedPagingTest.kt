package com.lastwave.app.data.playlist

import android.app.Application
import com.lastwave.app.data.spotify.SpotifyAuthRepository
import io.mockk.coEvery
import java.io.IOException
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class SpotifyLikedPagingTest {
    private val total = 1203
    private var rateLimitedOnce = false

    /** Fake Pathfinder: `total` liked songs, 50 a page, one 429 on the way. */
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val offset = Regex(""""offset":(\d+)""")
            .find(request.url.queryParameter("variables").orEmpty())!!.groupValues[1].toInt()
        val (code, body) = if (offset == 500 && !rateLimitedOnce) {
            rateLimitedOnce = true
            429 to ""
        } else {
            val items = (offset until minOf(offset + 50, total)).joinToString(",") { i ->
                """{"track":{"data":{"name":"Song $i","artists":{"items":[{"profile":{"name":"Artist"}}]}}}}"""
            }
            200 to """{"data":{"me":{"library":{"tracks":{"totalCount":$total,"items":[$items]}}}}}"""
        }
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }.build()

    private val auth = mockk<SpotifyAuthRepository> {
        coEvery { getPersonalToken() } returns "token"
        coEvery { getClientToken() } returns null
    }

    @Test
    fun readsEveryLikedSongPastTheOldThousandCap() = runBlocking {
        val rows = SpotifyPlaylistImporter(client, mockk(), auth).fetchLikedSongs().rows
        assertEquals(total, rows.size)
        assertEquals("Song ${total - 1}", rows.last().title)
    }

    /** A guest: only the embed page and its token. [badPage] answers [badAnswers] times with a GraphQL error. */
    private fun guestImporter(badPage: Int, badAnswers: Int): SpotifyPlaylistImporter {
        var bad = badAnswers
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val variables = request.url.queryParameter("variables")
            val body = if (variables == null) {
                """<script id="__NEXT_DATA__" type="application/json">{"session":{"accessToken":"guest"}}</script>"""
            } else {
                assertEquals("Bearer guest", request.header("Authorization"))
                val offset = Regex(""""offset":(\d+)""").find(variables)!!.groupValues[1].toInt()
                if (offset == badPage && bad-- > 0) {
                    """{"errors":[{"message":"try later"}],"data":{"playlistV2":null}}"""
                } else {
                    val items = (offset until minOf(offset + 100, total)).joinToString(",") { i ->
                        """{"itemV2":{"data":{"name":"Song $i","artists":{"items":[{"profile":{"name":"Artist"}}]}}}}"""
                    }
                    """{"data":{"playlistV2":{"name":"Big","content":{"totalCount":$total,"items":[$items]}}}}"""
                }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val signedOut = mockk<SpotifyAuthRepository> {
            coEvery { getPersonalToken() } returns null
            coEvery { getClientToken() } returns null
        }
        return SpotifyPlaylistImporter(client, mockk(), signedOut)
    }

    @Test
    fun guestReadsTheWholePlaylistPastOneBadPage() = runBlocking {
        val playlist = guestImporter(badPage = 1000, badAnswers = 1).fetchPlaylist("37i9dQZF1DXcBWIGoYBM5M")
        assertEquals("Big", playlist.title)
        assertEquals(total, playlist.rows.size)
    }

    @Test
    fun playlistIsNeverQuietlyCutShort() = runBlocking {
        val result = runCatching {
            guestImporter(badPage = 1000, badAnswers = Int.MAX_VALUE).fetchPlaylist("37i9dQZF1DXcBWIGoYBM5M")
        }
        assertTrue(result.exceptionOrNull() is IOException)
    }
}
