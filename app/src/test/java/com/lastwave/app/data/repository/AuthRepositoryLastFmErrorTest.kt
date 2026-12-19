package com.lastwave.app.data.repository

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmErrors
import com.lastwave.app.data.network.LastFmException
import com.lastwave.app.data.network.LastFmKeyHealth
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response

class AuthRepositoryLastFmErrorTest {
    private val session = MutableStateFlow(
        SessionData(apiKey = "key", apiSecret = "secret", username = "me", isLoaded = true)
    )
    private val preferences = mockk<SessionPreferences>()
    init {
        every { preferences.session } returns session
    }
    private val health = mockk<LastFmKeyHealth>(relaxed = true)
    private val api = mockk<LastFmApiService>()

    private fun repository(scope: CoroutineScope) = AuthRepository(api, preferences, health, scope)

    @Test
    fun signInSurfacesErrorBodyOnNon2xx() = runTest {
        coEvery { api.get(any()) } answers {
            Response.error(403, """{"error":17,"message":"You don't have permission"}""".toResponseBody())
        }

        val error = repository(backgroundScope)
            .signIn("0123456789abcdef0123456789abcdef", "fedcba9876543210fedcba9876543210", "me")
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(17)
        assertThat(error.message).contains("private")
        assertThat(error.message).doesNotContain("Empty response")
    }

    @Test
    fun obtainSessionKeySurfacesErrorBodyOnNon2xx() = runTest {
        coEvery { api.post(any()) } answers {
            Response.error(403, """{"error":26,"message":"Suspended API key"}""".toResponseBody())
        }

        val result = repository(backgroundScope).obtainSessionKey("password")

        assertThat(result).isEqualTo(
            AuthRepository.SessionKeyResult.Failed(LastFmErrors.friendlyMessage(26, null))
        )
    }

    @Test
    fun completeWebAuthSurfacesErrorBodyOnNon2xx() = runTest {
        coEvery { api.post(any()) } answers {
            Response.error(400, """{"error":15,"message":"Token expired"}""".toResponseBody())
        }

        val error = repository(backgroundScope)
            .completeWebAuth("token")
            .exceptionOrNull() as LastFmException

        assertThat(error.code).isEqualTo(15)
        assertThat(error.message).contains("expired")
    }

    @Test
    fun deleteScrobbleSurfacesErrorBodyOnNon2xx() = runTest {
        session.value = session.value.copy(sessionKey = "sk")
        coEvery { api.post(any()) } answers {
            Response.error(403, """{"error":9,"message":"Invalid session key"}""".toResponseBody())
        }

        val result = repository(backgroundScope).deleteScrobble("Song", "Artist", 123_000L)

        assertThat(result).isEqualTo(
            AuthRepository.DeleteScrobbleResult.Failed(LastFmErrors.friendlyMessage(9, null))
        )
    }

    @Test
    fun verifyApiKeyReturnsRawErrorBodyMessageWithoutJsonQuotes() = runTest {
        coEvery { api.get(any()) } answers {
            Response.error(403, """{"error":999,"message":"Key rejected for testing"}""".toResponseBody())
        }

        val message = repository(backgroundScope).verifyApiKey("0123456789abcdef0123456789abcdef")

        assertThat(message).isEqualTo("Key rejected for testing")
    }
}
