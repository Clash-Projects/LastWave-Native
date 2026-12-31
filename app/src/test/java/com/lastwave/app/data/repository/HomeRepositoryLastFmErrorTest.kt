package com.lastwave.app.data.repository

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmException
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response

class HomeRepositoryLastFmErrorTest {
    private val session = MutableStateFlow(
        SessionData(apiKey = "key", apiSecret = "secret", username = "me", isLoaded = true)
    )
    private val preferences = mockk<SessionPreferences>()
    init {
        every { preferences.session } returns session
    }
    private val api = mockk<LastFmApiService>()
    private val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
    private val repository = HomeRepository(api, preferences, innerTube, mockk(relaxed = true))

    private fun failNextGet(code: Int, body: String) {
        coEvery { api.get(any()) } answers {
            Response.error(code, body.toResponseBody())
        }
    }

    @Test
    fun recentTracksSurfacesErrorBodyOnNon2xx() = runTest {
        failNextGet(403, """{"error":17,"message":"You don't have permission"}""")

        val error = repository.fetchRecentTracks(username = "friend", forceRefresh = true)
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(17)
        assertThat(error.message).contains("private")
        assertThat(error.message).doesNotContain("Empty response")
    }

    @Test
    fun topTracksSurfacesErrorBodyOnNon2xx() = runTest {
        failNextGet(403, """{"error":4,"message":"Authentication failed"}""")

        val error = repository.fetchTopTracksForPeriod("7day", username = "friend")
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(4)
        assertThat(error.message).contains("API key")
    }

    @Test
    fun topArtistsSurfacesErrorBodyOnNon2xx() = runTest {
        failNextGet(403, """{"error":26,"message":"Suspended API key"}""")

        val error = repository.fetchTopArtistsForPeriod("7day", username = "friend")
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(26)
        assertThat(error.message).contains("Suspended")
    }

    @Test
    fun topAlbumsSurfacesErrorBodyOnNon2xx() = runTest {
        failNextGet(503, "<html>Service Unavailable</html>")

        val error = repository.fetchTopAlbums(username = "friend")
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isNull()
        assertThat(error.message).isEqualTo("Last.fm HTTP 503")
    }

    @Test
    fun statsSurfacesErrorBodyFromAnyParallelRequest() = runTest {
        failNextGet(403, """{"error":17,"message":"You don't have permission"}""")

        val error = repository.fetchStats(username = "friend", forceRefresh = true)
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(17)
        assertThat(error.message).contains("private")
        assertThat(error.message).doesNotContain("Empty response")
    }

    @Test
    fun statsPrefersCodedLastFmErrorOverEarlierNetworkFailure() = runTest {
        coEvery { api.get(any()) } answers {
            val method = firstArg<Map<String, String>>()["method"]
            if (method == "user.getinfo") throw IOException("timeout")
            Response.error(403, """{"error":17,"message":"You don't have permission"}""".toResponseBody())
        }

        val error = repository.fetchStats(username = "friend", forceRefresh = true)
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(17)
        assertThat(error.message).contains("private")
    }

    @Test
    fun statsReportsHttpStatusWhenAllRequestsFailWithoutJsonError() = runTest {
        failNextGet(503, "<html>Service Unavailable</html>")

        val error = repository.fetchStats(username = "friend", forceRefresh = true)
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isNull()
        assertThat(error.message).isEqualTo("Last.fm HTTP 503")
    }

    @Test
    fun successfulTopTracksBodyStillParses() = runTest {
        val body = """{"toptracks":{"track":[],"@attr":{"total":"0"}}}"""
        coEvery { api.get(any()) } answers {
            Response.success(body.toResponseBody())
        }

        val result = repository.fetchTopTracksForPeriod("7day", username = "friend")

        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEmpty()
    }
}
