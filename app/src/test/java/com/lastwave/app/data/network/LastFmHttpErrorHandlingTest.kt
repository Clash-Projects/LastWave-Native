package com.lastwave.app.data.network

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GenerateRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.RecommendationExclusionDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.repository.AuthRepository
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ViewingProfileState
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.generate.MixLauncher
import com.lastwave.app.ui.home.FriendProfileViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
class LastFmHttpErrorHandlingTest {
    private data class StubHttpResponse(
        val statusCode: Int,
        val reason: String,
        val body: String,
        val contentType: String = "application/json",
    )

    private class DeterministicLastFmServer : AutoCloseable {
        private val listener = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool { task -> Thread(task).apply { isDaemon = true } }
        private val queued = ConcurrentLinkedQueue<StubHttpResponse>()
        @Volatile var requestDispatcher: ((String) -> StubHttpResponse?)? = null
        val baseUrl: String get() = "http://127.0.0.1:${listener.localPort}/"

        init {
            executor.execute {
                while (!listener.isClosed) {
                    val socket = try { listener.accept() } catch (_: IOException) { break }
                    executor.execute { handle(socket) }
                }
            }
        }

        fun enqueue(statusCode: Int, body: String, contentType: String = "application/json", reason: String = "Error") {
            queued.add(StubHttpResponse(statusCode, reason, body, contentType))
        }

        private fun handle(socket: Socket) {
            runCatching {
                socket.use {
                    socket.soTimeout = 2_000
                    val input = socket.getInputStream()
                    val headerLines = mutableListOf<String>()
                    val lineBuf = StringBuilder()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\n'.code) {
                            val line = lineBuf.toString().trimEnd('\r')
                            lineBuf.clear()
                            if (line.isEmpty()) break
                            headerLines += line
                        } else {
                            lineBuf.append(b.toChar())
                        }
                    }
                    val contentLength = headerLines.firstOrNull {
                        it.startsWith("Content-Length:", ignoreCase = true)
                    }?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                    if (contentLength > 0) {
                        val buf = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = input.read(buf, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                    }

                    val requestLine = headerLines.firstOrNull().orEmpty()
                    val next = requestDispatcher?.invoke(requestLine)
                        ?: queued.poll()
                        ?: StubHttpResponse(500, "No Stub", "")
                    val bodyBytes = next.body.toByteArray(Charsets.UTF_8)
                    val headers = buildString {
                        append("HTTP/1.1 ${next.statusCode} ${next.reason}\r\n")
                        append("Content-Type: ${next.contentType}\r\n")
                        append("Content-Length: ${bodyBytes.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    socket.getOutputStream().write(headers.toByteArray(Charsets.US_ASCII))
                    socket.getOutputStream().write(bodyBytes)
                    socket.getOutputStream().flush()
                }
            }
        }

        override fun close() {
            listener.close()
            executor.shutdownNow()
        }
    }

    private lateinit var server: DeterministicLastFmServer
    private lateinit var api: LastFmApiService
    private lateinit var authScope: CoroutineScope
    private val sessionFlow = MutableStateFlow(
        SessionData(
            apiKey = "0123456789abcdef0123456789abcdef",
            apiSecret = "fedcba9876543210fedcba9876543210",
            sessionKey = "session-key-123",
            username = "alice",
            isLoaded = true,
        )
    )
    private lateinit var sessionPreferences: SessionPreferences
    private lateinit var homeRepository: HomeRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var rateGuard: LastFmRateGuard
    private lateinit var scrobbleRepository: ScrobbleRepository
    private lateinit var generateRepository: GenerateRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = DeterministicLastFmServer()
        api = Retrofit.Builder()
            .baseUrl(server.baseUrl)
            .client(OkHttpClient.Builder().build())
            .build()
            .create(LastFmApiService::class.java)
        sessionPreferences = mockk(relaxed = true) {
            every { session } returns sessionFlow
            every { currentSession } answers { sessionFlow.value }
        }
        authScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        homeRepository = HomeRepository(api, sessionPreferences, mockk<InnerTubeMusicApi>(relaxed = true))
        authRepository = AuthRepository(api, sessionPreferences, authScope)
        rateGuard = mockk(relaxed = true) {
            every { cooldownRemainingMs } returns 0L
            coEvery { suspendAwaitClearance(any()) } returns true
        }
        scrobbleRepository = ScrobbleRepository(
            api = api,
            sessionPreferences = sessionPreferences,
            rateGuard = rateGuard,
            extras = mockk<ExtraScrobblers>(relaxed = true),
            history = mockk<ListeningHistoryDao>(relaxed = true),
        )
        val playlistRepo = mockk<PlaylistRepository>(relaxed = true) {
            every { changes } returns MutableSharedFlow()
        }
        generateRepository = GenerateRepository(
            api = api,
            sessionPreferences = sessionPreferences,
            recommendationExclusionDao = mockk<RecommendationExclusionDao>(relaxed = true),
            tasteProfileProvider = mockk<TasteProfileProvider>(relaxed = true),
            playlistRepository = playlistRepo,
            viewingProfileState = ViewingProfileState(),
            innerTube = mockk<InnerTubeMusicApi>(relaxed = true),
            recommendationRepository = mockk<RecommendationRepository>(relaxed = true),
            songPlayStatsDao = mockk<SongPlayStatsDao>(relaxed = true),
            downloadedTrackDao = mockk<DownloadedTrackDao>(relaxed = true),
            extraScrobblerPreferences = mockk<ExtraScrobblerPreferences>(relaxed = true),
            extraStatsRepository = mockk<ExtraStatsRepository>(relaxed = true),
            listenBrainzClient = mockk<ListenBrainzClient>(relaxed = true),
        )
    }

    @After
    fun tearDown() {
        authScope.cancel()
        server.close()
        Dispatchers.resetMain()
    }

    @Test
    fun homeFetchFriendsSurfacesLastFmErrorOnHttp403() = runBlocking {
        server.enqueue(403, """{"error":10,"message":"Invalid API key - You must be granted a valid key by last.fm"}""")

        val result = homeRepository.fetchFriends()

        assertThat(result.isFailure).isTrue()
        val error = result.exceptionOrNull()
        assertThat(error).isInstanceOf(LastFmException::class.java)
        assertThat((error as LastFmException).code).isEqualTo(10)
        assertThat(error.message).isEqualTo(LastFmErrors.friendlyMessage(10, null))
    }

    @Test
    fun homeFetchFriendsFallsBackToHttpCodeForEmptyOrMalformed4xx5xx() = runBlocking {
        server.enqueue(503, "")
        val emptyResult = homeRepository.fetchFriends()
        assertThat(emptyResult.exceptionOrNull()?.message).isEqualTo("Last.fm HTTP 503")

        server.enqueue(502, "<html><body>Bad Gateway</body></html>", contentType = "text/html")
        val htmlResult = homeRepository.fetchFriends()
        assertThat(htmlResult.exceptionOrNull()?.message).isEqualTo("Last.fm HTTP 502")
    }

    @Test
    fun homeFetchRecentTracksAndStatsAndTopListsSurface4xx5xxErrors() = runBlocking {
        server.enqueue(403, """{"error":17,"message":"Login: User required to be logged in"}""")
        val recentResult = homeRepository.fetchRecentTracks(username = "bob")
        assertThat(recentResult.isFailure).isTrue()
        assertThat((recentResult.exceptionOrNull() as? LastFmException)?.code).isEqualTo(17)
        assertThat(recentResult.exceptionOrNull()?.message).isNotEqualTo("Empty response from Last.fm")

        repeat(4) {
            server.enqueue(403, """{"error":10,"message":"Invalid API key"}""")
        }
        val statsResult = homeRepository.fetchStats(username = "bob")
        assertThat(statsResult.isFailure).isTrue()
        assertThat((statsResult.exceptionOrNull() as? LastFmException)?.code).isEqualTo(10)
        assertThat(statsResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(10, null))

        repeat(4) {
            server.enqueue(502, "<html>502</html>", contentType = "text/html")
        }
        val htmlStatsResult = homeRepository.fetchStats(username = "charlie")
        assertThat(htmlStatsResult.exceptionOrNull()?.message).isEqualTo("Last.fm HTTP 502")

        server.enqueue(403, """{"error":26,"message":"Suspended API key"}""")
        val topTracksResult = homeRepository.fetchTopTracksForPeriod(username = "bob")
        assertThat(topTracksResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(26, null))

        server.enqueue(403, """{"error":10,"message":"Invalid API key"}""")
        val topArtistsResult = homeRepository.fetchTopArtistsForPeriod(username = "bob")
        assertThat(topArtistsResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(10, null))

        server.enqueue(404, """{"error":6,"message":"User not found"}""")
        val topAlbumsResult = homeRepository.fetchTopAlbums(username = "bob")
        assertThat(topAlbumsResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(6, null))
    }

    @Test
    fun homeGuestChartTopTracksFallsBackToHttpCodeOnHttp500Html() = runBlocking {
        sessionFlow.value = SessionData(apiKey = "0123456789abcdef0123456789abcdef", username = "", isLoaded = true)
        server.enqueue(500, "<html>Internal Error</html>", contentType = "text/html")

        val result = homeRepository.fetchRecentTracks()

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(LastFmException::class.java)
        assertThat(result.exceptionOrNull()?.message).isEqualTo("Last.fm HTTP 500")
    }

    @Test
    fun friendProfileViewModelReceivesFriendlyErrorInsteadOfEmptyResponse() = runBlocking {
        repeat(10) {
            server.enqueue(403, """{"error":10,"message":"Invalid API key"}""")
        }
        val settingsPrefs = mockk<SettingsPreferences> {
            every { settings } returns MutableStateFlow(MiscSettings())
        }
        val vm = FriendProfileViewModel(
            appContext = mockk(relaxed = true),
            homeRepository = homeRepository,
            settingsPreferences = settingsPrefs,
            musicPlayer = mockk<MusicPlayer>(relaxed = true),
            mixLauncher = MixLauncher(),
        )
        try {
            vm.loadFriend("bob")
            val state = withTimeout(5_000) {
                vm.uiState.first { !it.isLoading }
            }
            assertThat(state.error).isEqualTo(LastFmErrors.friendlyMessage(10, null))
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun authPathsSurfaceStructured4xx5xxErrorsAndHttpCodeFallbacks() = runBlocking {
        server.enqueue(403, """{"error":14,"message":"Unauthorized Token"}""")
        val webAuthResult = authRepository.completeWebAuth("tok-123")
        assertThat(webAuthResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(14, null))

        server.enqueue(404, """{"error":6,"message":"User not found"}""")
        val signInResult = authRepository.signIn("0123456789abcdef0123456789abcdef", "secret", "nobody")
        assertThat(signInResult.exceptionOrNull()?.message).isEqualTo(LastFmErrors.friendlyMessage(6, null))

        server.enqueue(502, "")
        val signInHtmlResult = authRepository.signIn("0123456789abcdef0123456789abcdef", "secret", "nobody")
        assertThat(signInHtmlResult.exceptionOrNull()?.message).isEqualTo("Last.fm HTTP 502")

        server.enqueue(403, """{"error":4,"message":"Invalid credentials"}""")
        val sessionKeyResult = authRepository.obtainSessionKey("pw")
        assertThat(sessionKeyResult).isEqualTo(
            AuthRepository.SessionKeyResult.Failed(LastFmErrors.friendlyMessage(4, null)),
        )

        server.enqueue(500, "<html>500</html>", contentType = "text/html")
        val sessionKeyHtmlResult = authRepository.obtainSessionKey("pw")
        assertThat(sessionKeyHtmlResult).isEqualTo(
            AuthRepository.SessionKeyResult.Failed("Last.fm HTTP 500"),
        )

        server.enqueue(403, """{"error":9,"message":"Invalid session key"}""")
        val deleteResult = authRepository.deleteScrobble("Song", "Artist", 1_700_000_000_000L)
        assertThat(deleteResult).isEqualTo(
            AuthRepository.DeleteScrobbleResult.Failed(LastFmErrors.friendlyMessage(9, null)),
        )

        server.enqueue(500, "<html>500</html>", contentType = "text/html")
        val deleteHtmlResult = authRepository.deleteScrobble("Song", "Artist", 1_700_000_000_000L)
        assertThat(deleteHtmlResult).isEqualTo(
            AuthRepository.DeleteScrobbleResult.Failed("Last.fm HTTP 500"),
        )
    }

    @Test
    fun scrobblePreservesRateLimitAndSuccessSemanticsAndHandles4xx5xxErrors() = runBlocking {
        server.enqueue(403, """{"error":9,"message":"Invalid session key"}""")
        val authFail = scrobbleRepository.scrobble("Artist", "Song", null, 1_700_000_000L)
        assertThat(authFail).isEqualTo(
            ScrobbleRepository.Result.Failed(LastFmErrors.friendlyMessage(9, null), retryable = false),
        )

        server.enqueue(429, """{"error":29,"message":"Rate limit exceeded"}""")
        val http429 = scrobbleRepository.updateNowPlaying("Artist", "Song", null)
        assertThat(http429).isEqualTo(
            ScrobbleRepository.Result.Failed("Last.fm rate limited (429)", retryable = true),
        )

        server.enqueue(403, """{"error":29,"message":"Rate limit exceeded"}""")
        val err29 = scrobbleRepository.updateNowPlaying("Artist", "Song 2", null)
        assertThat(err29).isEqualTo(
            ScrobbleRepository.Result.Failed("Last.fm rate limited (error 29)", retryable = true),
        )

        server.enqueue(503, "")
        val http503 = scrobbleRepository.updateNowPlaying("Artist", "Song 3", null)
        assertThat(http503).isEqualTo(
            ScrobbleRepository.Result.Failed("Last.fm HTTP 503", retryable = true),
        )

        server.enqueue(400, "not-json", contentType = "text/plain")
        val http400 = scrobbleRepository.updateNowPlaying("Artist", "Song 4", null)
        assertThat(http400).isEqualTo(
            ScrobbleRepository.Result.Failed("Last.fm HTTP 400", retryable = false),
        )

        server.enqueue(200, """{"nowplaying":{}}""")
        val ok = scrobbleRepository.updateNowPlaying("Artist", "Song 5", null)
        assertThat(ok).isEqualTo(ScrobbleRepository.Result.Success)
        verify(atLeast = 1) { rateGuard.onRequestSucceeded() }
    }

    @Test
    fun generateRepositoryCallSurfacesStructured4xxErrorAndHttpFallback() = runBlocking {
        server.enqueue(403, """{"error":10,"message":"Invalid API key"}""")
        val err = runCatching {
            generateRepository.call(mapOf("method" to "user.gettoptracks", "user" to "alice"))
        }.exceptionOrNull()
        assertThat(err).isInstanceOf(LastFmException::class.java)
        assertThat(err?.message).isEqualTo(LastFmErrors.friendlyMessage(10, null))

        server.enqueue(503, "")
        val emptyErr = runCatching {
            generateRepository.call(mapOf("method" to "user.gettopartists", "user" to "alice"))
        }.exceptionOrNull()
        assertThat(emptyErr?.message).isEqualTo("Last.fm HTTP 503")
    }

    @Test
    fun preservesHttp200SuccessEmptyBodyAndUnmappedErrorMessages() = runBlocking {
        server.enqueue(200, """{"friends":{"user":[{"name":"bob","realname":"Bob","image":[]}]}}""")
        val friends = homeRepository.fetchFriends().getOrThrow()
        assertThat(friends.single().name).isEqualTo("bob")

        server.enqueue(200, "")
        val empty200 = homeRepository.fetchFriends().exceptionOrNull()
        assertThat(empty200?.message).isEqualTo("Empty response from Last.fm")

        server.enqueue(403, """{"error":99,"message":"Last.fm Pro required for this method"}""")
        val proErr = homeRepository.fetchFriends().exceptionOrNull()
        assertThat(proErr?.message).isEqualTo("Last.fm Pro required for this method")
        assertThat((proErr as? LastFmException)?.code).isEqualTo(99)

        server.requestDispatcher = { requestLine ->
            if ("method=user.getinfo" in requestLine) {
                StubHttpResponse(200, "OK", """{"user":{"playcount":"42","image":[]}}""")
            } else {
                StubHttpResponse(403, "Error", """{"error":10,"message":"Invalid API key"}""")
            }
        }
        val partialStats = try {
            homeRepository.fetchStats(username = "dave").getOrThrow()
        } finally {
            server.requestDispatcher = null
        }
        assertThat(partialStats.scrobbles).isEqualTo(42L)

        server.enqueue(200, """{"session":{"name":"alice","key":"sk-1"}}""")
        assertThat(authRepository.completeWebAuth("tok").getOrThrow()).isEqualTo("alice")

        server.enqueue(200, """{}""")
        assertThat(authRepository.deleteScrobble("Song", "Artist", 1_700_000_000_000L))
            .isEqualTo(AuthRepository.DeleteScrobbleResult.Success)
    }
}
