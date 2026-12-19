package com.lastwave.app.data.network

import com.google.common.truth.Truth.assertThat
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

class LastFmHttpErrorTest {

    private fun errorResponse(code: Int, body: String): Response<ResponseBody> =
        Response.error(code, body.toResponseBody())

    private fun successResponse(body: String): Response<ResponseBody> =
        Response.success(body.toResponseBody())

    private fun thrown(response: Response<ResponseBody>): LastFmException =
        assertThrows(LastFmException::class.java) { response.lastFmBodyOrThrow() }

    @Test
    fun non2xxErrorBodyMapsPrivateProfileError17() {
        val error = thrown(errorResponse(403, """{"error":17,"message":"You don't have permission"}"""))

        assertThat(error.code).isEqualTo(17)
        assertThat(error.message).contains("private")
        assertThat(error.message).doesNotContain("Empty response")
    }

    @Test
    fun non2xxErrorBodyMapsKeyAndRateLimitErrors() {
        val authError = thrown(errorResponse(403, """{"error":4,"message":"Authentication failed"}"""))
        assertThat(authError.code).isEqualTo(4)
        assertThat(authError.message).contains("API key")

        val suspendedError = thrown(errorResponse(403, """{"error":26,"message":"Suspended API key"}"""))
        assertThat(suspendedError.code).isEqualTo(26)
        assertThat(suspendedError.message).contains("Suspended")

        val rateError = thrown(errorResponse(429, """{"error":29,"message":"Rate limit exceeded"}"""))
        assertThat(rateError.code).isEqualTo(29)
        assertThat(rateError.message).contains("Rate limit")
    }

    @Test
    fun unknownErrorCodeUsesRawMessageWithoutJsonQuotes() {
        val error = thrown(errorResponse(400, """{"error":999,"message":"Something specific went wrong"}"""))

        assertThat(error.code).isEqualTo(999)
        assertThat(error.message).isEqualTo("Something specific went wrong")
    }

    @Test
    fun nonJsonErrorBodyFallsBackToHttpStatus() {
        val error = thrown(errorResponse(503, "<html>Service Unavailable</html>"))

        assertThat(error.code).isNull()
        assertThat(error.message).isEqualTo("Last.fm HTTP 503")
    }

    @Test
    fun blankErrorBodyFallsBackToHttpStatus() {
        val error = thrown(errorResponse(502, ""))

        assertThat(error.code).isNull()
        assertThat(error.message).isEqualTo("Last.fm HTTP 502")
    }

    @Test
    fun successfulBodyIsReturnedUnchanged() {
        val body = """{"recenttracks":{"track":[]}}"""

        assertThat(successResponse(body).lastFmBodyOrThrow()).isEqualTo(body)
    }

    @Test
    fun successfulHttpStatusWithErrorPayloadStillThrowsFriendlyError() {
        val error = thrown(successResponse("""{"error":29,"message":"Rate limit exceeded"}"""))

        assertThat(error.code).isEqualTo(29)
        assertThat(error.message).contains("Rate limit")
    }

    @Test
    fun blankSuccessfulBodySaysEmptyResponse() {
        val error = thrown(successResponse(""))

        assertThat(error.message).isEqualTo("Empty response from Last.fm")
    }

    @Test
    fun malformedSuccessfulBodyIsRejected() {
        assertThat(thrown(successResponse("<html>login page</html>")).message)
            .isEqualTo("Last.fm returned an unexpected response")
        assertThat(thrown(successResponse("""{"session":{"key":""") ).message)
            .isEqualTo("Last.fm returned an unexpected response")
        assertThat(thrown(successResponse("[1,2,3]")).message)
            .isEqualTo("Last.fm returned an unexpected response")
    }

    @Test
    fun friendlyMessageFallsBackWhenRawMessageIsBlank() {
        assertThat(LastFmErrors.friendlyMessage(null, "  "))
            .isEqualTo("Auth error (code unknown)")
        assertThat(LastFmErrors.friendlyMessage(17, null)).contains("private")
    }
}
