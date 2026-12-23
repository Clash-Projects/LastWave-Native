package com.lastwave.app.playback

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.companion.CompanionClient
import com.lastwave.app.data.companion.CompanionEndpoint
import com.lastwave.app.data.companion.CompanionSnapshot
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class DesktopPlaybackTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob())
    private val state = MutableStateFlow(MusicPlayerState())
    private val shownVolumes = CopyOnWriteArrayList<Float>()
    private val owner = mockk<MusicPlayer>(relaxed = true)
    private val desktop = DesktopPlayback(owner, scope)

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        mockkStatic("com.lastwave.app.playback.MusicPlayerCastKt")
        every { owner._state } returns state
        every { owner.state } returns state
        every { owner.isCasting } answers { state.value.isCasting }
        every { owner.prepareForCast() } answers {
            state.value.also { state.update { it.copy(isCasting = true) } }
        }
        every { owner.onCastVolumeChanged(any()) } answers { shownVolumes += secondArg<Float>() }
        every { owner.onMain(any()) } answers { firstArg<() -> Unit>()() }
        setField("_state", state)
        setField("desktop", desktop)
    }

    @After
    fun tearDown() {
        scope.cancel()
        unmockkAll()
        Dispatchers.resetMain()
        main.close()
    }

    @Test
    fun `a status that was on its way cannot undo a newer volume`() = runBlocking {
        val pollStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val settled = CountDownLatch(2)
        var volume = 1.0
        val client = client { path ->
            if (path == "/v1/command") {
                volume = 0.5
                ""
            } else {
                val reply = status(volume)
                pollStarted.countDown()
                release.await(5, TimeUnit.SECONDS)
                settled.countDown()
                reply
            }
        }
        withContext(main) { desktop.start(client, snapshot(1.0)) }

        assertThat(pollStarted.await(5, TimeUnit.SECONDS)).isTrue()
        withContext(main) { desktop.setVolume(0.5f) }
        release.countDown()
        assertThat(settled.await(5, TimeUnit.SECONDS)).isTrue()
        waitUntil { shownVolumes.size > 1 }

        assertThat(shownVolumes.take(2)).containsExactly(1f, 0.5f).inOrder()
    }

    @Test
    fun `the same song added twice stays two rows`() = runBlocking {
        every { owner.addToQueue(any()) } answers { callOriginal() }
        val song = PlayableTrack(title = "Song", artist = "Artist", artworkUrl = "https://example.com/a.jpg")

        withContext(main) {
            desktop.start(client { status(1.0) }, snapshot(1.0))
            repeat(2) { owner.addToQueue(song) }
        }

        val (first, second) = state.value.queue
        assertThat(first).isEqualTo(second)
        assertThat(first).isNotSameInstanceAs(second)
    }

    @Test
    fun `a speed picked while synced is not kept for the phone`() = runBlocking {
        every { owner.setPlaybackParameters(any(), any()) } answers { callOriginal() }
        setField("userPlaybackSpeed", 1f)

        withContext(main) {
            desktop.start(client { status(1.0) }, snapshot(1.0))
            owner.setPlaybackParameters(1.5f, 1f)
        }

        assertThat(field("userPlaybackSpeed").get(owner)).isEqualTo(1f)
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(10)
    }

    /** Player methods read their own fields directly, which a mock leaves empty. */
    private fun field(name: String) = MusicPlayer::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun setField(name: String, value: Any) = field(name).set(owner, value)

    private fun snapshot(volume: Double) = CompanionSnapshot(
        session = "s", queueVersion = 1, queue = emptyList(), currentIndex = -1, current = null,
        isPlaying = false, isBuffering = false, positionMs = 0, durationMs = 0, volume = volume, repeatMode = "off",
    )

    private fun status(volume: Double) =
        """{"session":"s","queueVersion":1,"queue":null,"currentIndex":-1,"current":null,"isPlaying":false,
            "isBuffering":false,"positionMs":0,"durationMs":0,"volume":$volume,"repeatMode":"off"}"""

    private fun client(reply: (path: String) -> String): CompanionClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(reply(chain.request().url.encodedPath).toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return CompanionClient(CompanionEndpoint("192.168.1.10", 47457, "a".repeat(43)), "b".repeat(43), http)
    }
}
