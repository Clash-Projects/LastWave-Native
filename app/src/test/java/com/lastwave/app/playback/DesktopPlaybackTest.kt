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
import kotlinx.coroutines.delay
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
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
    private val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("playback", 0)
    private val owner = mockk<MusicPlayer>(relaxed = true)
    private val desktop = DesktopPlayback(owner, scope)

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        mockkStatic("com.lastwave.app.playback.MusicPlayerCastKt")
        every { owner._state } returns state
        every { owner.state } returns state
        every { owner.appContext } returns RuntimeEnvironment.getApplication()
        every { owner.playbackPreferences } returns preferences
        every { owner.sessionRestoreJob } returns null
        every { owner.finishCasting() } answers { state.update { it.copy(isCasting = false, isPlaying = false) } }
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

    @Test
    fun `a synced phone may sleep unless a sleep timer has to pause the desktop`() {
        val playing = MusicPlayerState(isPlaying = true)
        val synced = playing.copy(isCasting = true, isDesktopSync = true)
        val timed = synced.copy(sleepTimerRemainingMs = 60_000)
        val endOfTrack = synced.copy(sleepTimerMode = SleepTimerMode.END_OF_TRACK)

        assertThat(needsPlaybackWakeLock(playing)).isTrue()
        assertThat(needsPlaybackWakeLock(synced)).isFalse()
        assertThat(needsPlaybackWakeLock(timed)).isTrue()
        assertThat(needsPlaybackWakeLock(endOfTrack)).isTrue()
        // The service only looks again when this says something changed.
        assertThat(sameServiceState(synced, timed)).isFalse()
    }

    @Test
    fun `the desktop is asked less often when nobody is looking`() {
        assertThat(desktopPollDelayMs(screenOn = true, playing = true, failures = 0)).isEqualTo(1_000)
        assertThat(desktopPollDelayMs(screenOn = true, playing = false, failures = 0)).isEqualTo(5_000)
        assertThat(desktopPollDelayMs(screenOn = false, playing = true, failures = 0)).isEqualTo(30_000)
        val retries = listOf(1, 2, 3, 4, 5, 500).map { desktopPollDelayMs(screenOn = true, playing = false, failures = it) }
        assertThat(retries).containsExactly(3_000L, 6_000L, 12_000L, 24_000L, 30_000L, 30_000L).inOrder()
    }

    @Test
    fun `sync ends when the desktop stays away and comes back with it`() = runBlocking {
        val song = PlayableTrack(title = "Phone song", artist = "Artist")
        state.value = MusicPlayerState(current = song, queue = listOf(song), currentIndex = 0)
        var online = true
        val client = client { if (online) status(1.0) else throw IOException("offline") }
        withContext(main) {
            desktop.start(client, snapshot(1.0))
            desktop.setEnabled(true)
            online = false
            repeat(4) { desktop.next() ; delay(200) }
        }

        assertThat(desktop.active).isFalse()
        assertThat(state.value.queue).containsExactly(song)
        withContext(main) { desktop.resume { client } }
        assertThat(desktop.active).isFalse()

        online = true
        state.update { it.copy(isPlaying = true) }
        withContext(main) { desktop.resume { client } }
        assertThat(desktop.active).isFalse()

        // A new app start reads the switch from storage.
        state.update { it.copy(isPlaying = false) }
        val restarted = DesktopPlayback(owner, scope)
        assertThat(restarted.enabled.value).isTrue()
        withContext(main) { restarted.resume { client } }
        assertThat(restarted.active).isTrue()

        withContext(main) { restarted.setEnabled(false) }
        assertThat(restarted.active).isFalse()
        assertThat(DesktopPlayback(owner, scope).enabled.value).isFalse()
    }

    @Test
    fun `commands reach the desktop in the order they were tapped, after earlier queue edits`() = runBlocking {
        val pollStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sent = CopyOnWriteArrayList<String>()
        val client = client { path ->
            when (path) {
                "/v1/state" -> {
                    pollStarted.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    status(1.0)
                }
                "/v1/queue" -> """{"queueVersion":1}""".also { sent += path }
                else -> "".also { sent += path }
            }
        }
        val added = PlayableTrack(title = "Added", artist = "Artist")
        val picked = PlayableTrack(title = "Picked", artist = "Artist")
        withContext(main) { desktop.start(client, snapshot(1.0)) }
        assertThat(pollStarted.await(5, TimeUnit.SECONDS)).isTrue()

        withContext(main) {
            state.update { it.copy(queue = listOf(added)) }
            desktop.next()
            state.update { it.copy(queue = listOf(picked), current = picked, currentIndex = 0) }
            desktop.load(state.value)
        }
        release.countDown()
        waitUntil { sent.size >= 3 }

        // The edit, then Next, then the newly picked song, which Next must not skip.
        assertThat(sent.take(3)).containsExactly("/v1/queue", "/v1/command", "/v1/queue").inOrder()
    }

    @Test
    fun `the phone's queue keeps its own way of growing after sync`() = runBlocking {
        every { owner.queueContinuation() } answers { callOriginal() }
        every { owner.restoreQueueContinuation(any()) } answers { callOriginal() }
        val seeds = ConcurrentHashMap.newKeySet<String>().apply { add("phone") }
        setField("radioUsedSeeds", seeds)
        setField("radioQueueActive", true)
        setField("currentRadioContinuationToken", "phone token")

        withContext(main) {
            desktop.start(client { status(1.0) }, snapshot(1.0))
            // Discover was started while synced.
            setField("discoverQueueActive", true)
            setField("radioQueueActive", false)
            setField("currentRadioContinuationToken", "desktop token")
            desktop.stop()
        }

        assertThat(field("discoverQueueActive").get(owner)).isEqualTo(false)
        assertThat(field("radioQueueActive").get(owner)).isEqualTo(true)
        assertThat(field("currentRadioContinuationToken").get(owner)).isEqualTo("phone token")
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
        isPlaying = true, isBuffering = false, positionMs = 0, durationMs = 0, volume = volume, repeatMode = "off",
    )

    private fun status(volume: Double) =
        """{"session":"s","queueVersion":1,"queue":null,"currentIndex":-1,"current":null,"isPlaying":true,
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
