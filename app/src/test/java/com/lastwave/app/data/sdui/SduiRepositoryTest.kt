package com.lastwave.app.data.sdui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.network.NetworkMonitor
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs the app's own network path against an answer our server signed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SduiRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val phone = SduiDevice(version = 45, sdk = 34, tablet = false, language = "en")

    private fun repository(body: String, code: Int = 200): SduiRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
        }.build()
        return SduiRepository(context, { client }, SduiMetrics(context), SduiGuard(context), NetworkMonitor(context))
    }

    @Test
    fun `a preview made by the server shows on its surface`() = runBlocking {
        val repository = repository(SIGNED)
        assertThat(repository.openPreview("abcdefghjk")).isEqualTo("settings")
        val shown = repository.shownNow("settings", phone).single()
        assertThat(shown.preview).isTrue()
        assertThat(repository.homePreviews.tryReceive().isSuccess).isFalse()
        repository.hide(shown)
        assertThat(repository.shownNow("settings", phone)).isEmpty()
    }

    @Test
    fun `a campaign is blocked once the app died twice while showing it`() = runBlocking {
        val campaign = repository(SIGNED).apply { openPreview("abcdefghjk") }.shownNow("settings", phone)
        // A new guard is a new start of the app; nothing ever told the old one that all went well.
        assertThat(SduiGuard(context).arm(campaign)).isEqualTo(campaign)
        assertThat(SduiGuard(context).arm(campaign)).isEqualTo(campaign)
        assertThat(SduiGuard(context).blocked()).containsExactly(campaign.single().key)
        assertThat(SduiGuard(context).arm(campaign)).isEmpty()
    }

    @Test
    fun `an altered, expired or malformed preview changes nothing`() = runBlocking {
        assertThat(repository(SIGNED.replace("Hi", "Ho")).openPreview("abcdefghjk")).isNull()
        assertThat(repository("{}", code = 404).openPreview("abcdefghjk")).isNull()
        assertThat(repository(SIGNED).openPreview("../live.bin")).isNull()
    }

    @Test
    fun `an announced version is fetched by name, without waiting for the next poll`() = runBlocking {
        val asked = Collections.synchronizedList(mutableListOf<String>())
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            asked += url.encodedPath + url.encodedQuery?.let { "?$it" }.orEmpty()
            val body = if (url.encodedPath == "/v1/events") ":\n\ndata: $VERSION\n\n" else SIGNED
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(body.toResponseBody()).build()
        }.build()
        val repository = SduiRepository(context, { client }, SduiMetrics(context), SduiGuard(context), NetworkMonitor(context))
        val running = launch(Dispatchers.Default) { repository.keepFresh() }
        withTimeout(10_000L) { repository.shown("settings", phone).first { it.isNotEmpty() } }
        running.cancelAndJoin()
        assertThat(asked).contains("/v1/live.bin?v=$VERSION")
    }

    @Test
    fun `no fallback check queues behind a slow announced download`() = runBlocking<Unit> {
        val asked = Collections.synchronizedList(mutableListOf<String>())
        val repository = live { call ->
            asked += call.request().url.encodedQuery.orEmpty()
            // Longer than the grace the fallback gives the stream.
            Thread.sleep(4_000L)
        }
        val running = launch(Dispatchers.Default) { repository.keepFresh() }
        withTimeout(10_000L) { repository.shown("settings", phone).first { it.isNotEmpty() } }
        delay(500L)
        running.cancelAndJoin()
        assertThat(asked).containsExactly("v=$VERSION")
    }

    @Test
    fun `an open stream is closed before a refresh opens the next, and on the way out`() = runBlocking {
        val streams = Collections.synchronizedList(mutableListOf<Call>())
        val closedFirst = Collections.synchronizedList(mutableListOf<Boolean>())
        val repository = live(onStream = { call ->
            closedFirst += streams.all { it.isCanceled() }
            streams += call
        })
        val running = launch(Dispatchers.Default) { repository.keepFresh() }
        withTimeout(10_000L) { while (streams.size < 1) delay(20L) }
        repository.refresh()
        withTimeout(10_000L) { while (streams.size < 2) delay(20L) }
        withTimeout(5_000L) { running.cancelAndJoin() }
        assertThat(closedFirst).containsExactly(true, true)
        assertThat(streams.all { it.isCanceled() }).isTrue()
    }

    /** A server whose event stream announces one version and then stays open until the app closes it. */
    private fun live(onStream: (Call) -> Unit = {}, onDocument: (Call) -> Unit = {}): SduiRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val call = chain.call()
            val body = if (chain.request().url.encodedPath == "/v1/events") {
                onStream(call)
                object : Source {
                    private var announced = false
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (!announced) {
                            announced = true
                            val line = "data: $VERSION\n\n"
                            sink.writeUtf8(line)
                            return line.length.toLong()
                        }
                        while (!call.isCanceled()) Thread.sleep(20L)
                        throw IOException("closed")
                    }
                    override fun timeout() = Timeout.NONE
                    override fun close() = Unit
                }.buffer().asResponseBody()
            } else {
                onDocument(call)
                SIGNED.toResponseBody()
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(body).build()
        }.build()
        return SduiRepository(context, { client }, SduiMetrics(context), SduiGuard(context), NetworkMonitor(context))
    }

    private companion object {
        const val VERSION = "0123456789abcdef01234567"
        const val SIGNED = """{"payload":"{\"schema\":1,\"poll\":1800,\"campaigns\":[{\"id\":\"c_test\",\"rev\":0,\"minSchema\":1,\"surface\":\"settings\",\"root\":{\"type\":\"text\",\"text\":\"Hi\"}}]}","sig":"MEUCIQDNzVtWRJSDPgJZXCtZ16zdLXn8HZPlFg0nbBdDBbkkMwIgAdo3gSWTJlxVN6HocluakS+4sU6pi4a2c1oClyOQo8A="}"""
    }
}
