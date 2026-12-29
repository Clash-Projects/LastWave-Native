package com.lastwave.app.data.addon

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class AddonClientRequestsTest {
    private val searches = CopyOnWriteArrayList<String>()

    private fun respond(request: Request, code: Int, body: String, retryAfter: String? = null) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("x")
        .apply { retryAfter?.let { header("Retry-After", it) } }
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()

    private fun addon(manifest: String, busyFirst: Boolean = false) = AddonClient(
        "https://addon.example.com",
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            when {
                request.url.encodedPath.endsWith("/manifest.json") -> respond(request, 200, manifest)
                else -> {
                    searches += request.url.toString()
                    if (busyFirst && searches.size == 1) respond(request, 429, "{}", retryAfter = "0")
                    else respond(request, 200, """{"tracks":[{"id":"1","title":"Song","artist":"Artist"}]}""")
                }
            }
        }.build(),
    )

    @Test fun ourQualityIsSentInTheAddonsOwnWordsWithItsDefaults() = runBlocking {
        val manifest = """{"id":"a","settings":[
            {"key":"quality","default":"HIGH","options":[{"value":"HIGH"},{"value":"LOSSLESS"},{"value":"HI_RES_LOSSLESS"}]},
            {"key":"region","default":"US"}]}"""
        addon(manifest).search("song", "hi_res")
        assertThat(searches.single()).contains("quality=HI_RES_LOSSLESS")
        assertThat(searches.single()).contains("region=US")
    }

    @Test fun anAddonWithoutSettingsGetsOurWords() = runBlocking {
        addon("""{"id":"a"}""").search("song", "lossless")
        assertThat(searches.single()).contains("quality=lossless")
    }

    @Test fun aBusyAddonIsAskedOnceMore() = runBlocking {
        val result = addon("""{"id":"a"}""", busyFirst = true).search("song", "lossless")
        assertThat(result.getOrThrow()).hasSize(1)
        assertThat(searches).hasSize(2)
    }

    @Test fun theSameSearchIsAskedOnce() = runBlocking {
        val client = addon("""{"id":"a"}""")
        client.search("song", "lossless")
        client.search("song", "lossless")
        assertThat(searches).hasSize(1)
    }

    @Test fun qualityWordsFallBackToTheNearestTier() {
        assertThat(AddonClient.matchQuality("lossless", listOf("mp3", "flac"))).isEqualTo("flac")
        assertThat(AddonClient.matchQuality("hi_res", listOf("LOSSLESS", "HIGH"))).isEqualTo("LOSSLESS")
        assertThat(AddonClient.matchQuality("high", listOf("LOSSLESS"))).isNull()
        assertThat(AddonClient.matchQuality("atmos", listOf("HIGH", "LOSSLESS", "HI_RES_LOSSLESS"))).isEqualTo("HI_RES_LOSSLESS")
        assertThat(AddonClient.matchQuality("atmos", listOf("HIGH", "DOLBY_ATMOS"))).isEqualTo("DOLBY_ATMOS")
        assertThat(AddonClient.busyWaitMs("30")).isEqualTo(2_000L)
        assertThat(AddonClient.busyWaitMs(null)).isEqualTo(1_000L)
    }
}
