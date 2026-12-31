package com.lastwave.app.data.ytmusic

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.music.YtAccountInfo
import com.lastwave.app.data.music.YtFetchResult
import com.lastwave.app.data.music.YtMusicTasteSignals
import com.lastwave.app.data.music.YtSyncFailureKind
import com.lastwave.app.data.music.fetchLikedSongsResultImpl
import com.lastwave.app.data.music.parseAccountInfoResponse
import com.lastwave.app.data.music.parseHistoryTracksResponse
import com.lastwave.app.data.music.parsePlaylistRenderers
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.podcast.PodcastRepository
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.repository.HomeRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class YtMusicAccountSyncTest {

    private fun json(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    private fun realApi(auth: YtMusicAuthManager = mockk(relaxed = true)): InnerTubeMusicApi {
        val context = RuntimeEnvironment.getApplication()
        val settings = mockk<SettingsPreferences>(relaxed = true)
        every { settings.readLanguageTagSync() } returns "en"
        return spyk(
            InnerTubeMusicApi(
                http = okhttp3.OkHttpClient(),
                innerTubeXExtractor = mockk(relaxed = true),
                ytAuth = auth,
                settingsPreferences = settings,
                appContext = context,
            ),
        )
    }

    private fun testAccount(
        name: String = "Test Channel",
        handle: String? = "@testchannel",
        pageId: String = "",
        onBehalfOfUser: String? = null,
        connectedAt: Long = 1_000L,
    ) = YtConnection(
        cookies = mapOf("SAPISID" to "dummy_sapisid", "SID" to "dummy_sid"),
        accountName = name,
        channelHandle = handle,
        connectedAtMillis = connectedAt,
        pageId = pageId,
        onBehalfOfUser = onBehalfOfUser,
    )

    @Test
    fun cookiePrecedencePrefersMusicYouTubeOverOtherDomains() {
        val merged = YtMusicAuthManager.mergeCookiesByPrecedence(
            listOf(
                "SID=root_sid; SAPISID=root_sap",
                "SID=accounts_sid",
                "SID=www_sid",
                "SID=music_sid; SAPISID=music_sap",
            ),
        )
        assertThat(merged["SID"]).isEqualTo("music_sid")
        assertThat(merged["SAPISID"]).isEqualTo("music_sap")
    }

    @Test
    fun isMusicYouTubeUrlRejectsGoogleRedirectUrls() {
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl("https://accounts.google.com/ServiceLogin")).isFalse()
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl("https://www.youtube.com/signin")).isFalse()
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl(null)).isFalse()
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl("not a url")).isFalse()
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl("https://music.youtube.com/")).isTrue()
        assertThat(YtMusicAuthManager.isMusicYouTubeUrl("https://MUSIC.YOUTUBE.COM/library")).isTrue()
    }

    @Test
    fun hasRequiredSessionTokensRequiresBothSapisidAndSid() {
        assertThat(YtMusicAuthManager.hasRequiredSessionTokens("SAPISID=abc")).isFalse()
        assertThat(YtMusicAuthManager.hasRequiredSessionTokens("SID=xyz")).isFalse()
        assertThat(YtMusicAuthManager.hasRequiredSessionTokens("SAPISID=abc; SID=xyz")).isTrue()
        assertThat(YtMusicAuthManager.hasRequiredSessionTokens("__Secure-3PAPISID=abc; __Secure-3PSID=xyz")).isTrue()
    }

    @Test
    fun mergeConsentCookiesDoesNotDuplicateUserConsentCookies() {
        val cookies = mapOf("CONSENT" to "USER_CONSENT", "SOCS" to "USER_SOCS", "SID" to "s")
        val merged = InnerTubeMusicApi.mergeConsentCookies(cookies, "CONSENT=USER_CONSENT; SOCS=USER_SOCS; SID=s")
        assertThat(merged).isEqualTo("CONSENT=USER_CONSENT; SOCS=USER_SOCS; SID=s")
        val addedDefaults = InnerTubeMusicApi.mergeConsentCookies(mapOf("SID" to "s"), "SID=s")
        assertThat(addedDefaults).contains("CONSENT=")
        assertThat(addedDefaults).contains("SOCS=")
        assertThat(addedDefaults).endsWith("SID=s")
    }

    @Test
    fun parseAccountInfoHandlesRunsSimpleTextGoogleHeaderExpiredAndParseError() {
        val api = realApi()

        val runsResp = api.parseAccountInfoResponse(
            json(
                """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
                    "accountName":{"runs":[{"text":"Main "},{"text":"Channel"}]},
                    "channelHandle":{"runs":[{"text":"@mainchannel"}]},
                    "accountPhoto":{"thumbnails":[{"url":"https://example.com/a.jpg"}]}
                }}}}}}]}""",
            ),
        )
        assertThat(runsResp).isEqualTo(
            YtFetchResult.Success(YtAccountInfo("Main Channel", "@mainchannel", "https://example.com/a.jpg")),
        )

        val simpleResp = api.parseAccountInfoResponse(
            json(
                """{"header":{"activeAccountHeaderRenderer":{
                    "accountName":{"simpleText":"Brand Channel"},
                    "channelHandle":{"simpleText":"@brand"}
                }}}""",
            ),
        )
        assertThat(simpleResp).isEqualTo(YtFetchResult.Success(YtAccountInfo("Brand Channel", "@brand", null)))

        val googleHeaderResp = api.parseAccountInfoResponse(
            json("""{"googleAccountHeaderRenderer":{"name":{"simpleText":"Google Profile"}}}"""),
        )
        assertThat(googleHeaderResp).isEqualTo(YtFetchResult.Success(YtAccountInfo("Google Profile", null, null)))

        val loggedOutResp = api.parseAccountInfoResponse(
            json("""{"responseContext":{"serviceTrackingParams":[{"params":[{"key":"logged_in","value":"0"}]}]}}"""),
        )
        assertThat((loggedOutResp as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.AUTH_EXPIRED)

        val errorBodyResp = api.parseAccountInfoResponse(
            json("""{"error":{"code":401,"status":"UNAUTHENTICATED"}}"""),
        )
        assertThat((errorBodyResp as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.AUTH_EXPIRED)

        val parseErrorResp = api.parseAccountInfoResponse(json("""{"contents":{}}"""))
        assertThat((parseErrorResp as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.PARSE_ERROR)
    }

    @Test
    fun parseHistoryTracksDistinguishesPopulatedPausedEmptyExpiredAndParseError() {
        val api = realApi()

        val populated = api.parseHistoryTracksResponse(
            json(
                """{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[
                    {"musicResponsiveListItemRenderer":{
                        "playlistItemData":{"videoId":"vid00000001"},
                        "flexColumns":[
                            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Track One"}]}}},
                            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist One"}]}}}
                        ]
                    }}
                ]}}]}}}""",
            ),
        )
        assertThat(populated).isInstanceOf(YtFetchResult.Success::class.java)
        val tracks = (populated as YtFetchResult.Success).data
        assertThat(tracks).hasSize(1)
        assertThat(tracks.single().videoId).isEqualTo("vid00000001")

        val paused = api.parseHistoryTracksResponse(
            json("""{"contents":{"musicNotifierShelfRenderer":{"title":{"runs":[{"text":"Watch history is paused"}]}}}}"""),
        )
        assertThat(paused).isInstanceOf(YtFetchResult.Empty::class.java)
        assertThat((paused as YtFetchResult.Empty).reason).contains("paused")

        val signInNotice = api.parseHistoryTracksResponse(
            json("""{"contents":{"musicNotifierShelfRenderer":{"title":{"runs":[{"text":"Please sign in to see history"}]}}}}"""),
        )
        assertThat((signInNotice as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.AUTH_EXPIRED)

        val emptyShelf = api.parseHistoryTracksResponse(
            json("""{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[]}}]}}}"""),
        )
        assertThat(emptyShelf).isInstanceOf(YtFetchResult.Empty::class.java)

        val badShape = api.parseHistoryTracksResponse(json("""{"unexpected":true}"""))
        assertThat((badShape as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.PARSE_ERROR)
    }

    @Test
    fun likedMusicAuthFailureNeverFallsBackToAnonymousAndReturnsAuthExpired() = runTest {
        val account = testAccount()
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns MutableStateFlow(account)
        val api = realApi(auth)

        coEvery { api.browseRoot(any(), authenticated = true, any(), any(), any()) } throws
            InnerTubeMusicApi.InnerTubeHttpException(401)
        coEvery { api.browseRoot(any(), authenticated = false, any(), any(), any()) } returns
            json("""{"contents":{}}""")
        coEvery {
            api.post(
                url = match { it.contains("/next") },
                body = match { it["playlistId"]?.toString()?.contains("\"LM\"") == true },
                clientName = any(),
                clientVersion = any(),
                userAgent = any(),
                authenticated = true,
                origin = any(),
                referer = any(),
                visitorData = any(),
                maxAttempts = any(),
                callTimeoutMs = any(),
                authenticatedAccount = any(),
                checkAccountMatch = any(),
            )
        } throws InnerTubeMusicApi.InnerTubeHttpException(401)

        val result = api.fetchLikedSongsResultImpl(account = account)
        assertThat(result).isInstanceOf(YtFetchResult.Failure::class.java)
        val failure = result as YtFetchResult.Failure
        assertThat(failure.kind).isEqualTo(YtSyncFailureKind.AUTH_EXPIRED)
        assertThat(failure.httpStatus).isEqualTo(401)

        coVerify(exactly = 0) { api.browseRoot(any(), authenticated = false, any(), any(), any()) }
        coVerify(exactly = 1) {
            api.post(
                url = match { it.contains("/next") },
                body = match { it["playlistId"]?.toString()?.contains("\"LM\"") == true },
                clientName = any(),
                clientVersion = any(),
                userAgent = any(),
                authenticated = true,
                origin = any(),
                referer = any(),
                visitorData = any(),
                maxAttempts = any(),
                callTimeoutMs = any(),
                authenticatedAccount = any(),
                checkAccountMatch = any(),
            )
        }
    }

    @Test
    fun likedMusicDistinguishesGenuineEmptyFromParseError() = runTest {
        val account = testAccount()
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns MutableStateFlow(account)
        val api = realApi(auth)

        coEvery { api.browseRoot(any(), authenticated = true, any(), any(), any()) } returns json(
            """{"header":{"musicDetailHeaderRenderer":{
                "title":{"runs":[{"text":"Liked Music"}]},
                "secondSubtitle":{"runs":[{"text":"0 songs"}]}
            }},"contents":{}}""",
        )
        val emptyResult = api.fetchLikedSongsResultImpl(account = account)
        assertThat(emptyResult).isInstanceOf(YtFetchResult.Empty::class.java)

        coEvery { api.browseRoot(any(), authenticated = true, any(), any(), any()) } returns json(
            """{"header":{"musicDetailHeaderRenderer":{
                "title":{"runs":[{"text":"Liked Music"}]},
                "secondSubtitle":{"runs":[{"text":"12 songs"}]}
            }},"contents":{}}""",
        )
        val parseErrorResult = api.fetchLikedSongsResultImpl(account = account)
        assertThat((parseErrorResult as YtFetchResult.Failure).kind).isEqualTo(YtSyncFailureKind.PARSE_ERROR)
    }

    @Test
    fun verifyAndConnectRefusesOnlyASessionYouTubeRejects() = runTest {
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val session = mockk<SessionPreferences>(relaxed = true)
        val library = mockk<YtMusicLibraryManager>(relaxed = true)
        val sync = mockk<YtMusicSyncManager>(relaxed = true)
        val taste = mockk<TasteProfileProvider>(relaxed = true)
        val feed = mockk<FeedRepository>(relaxed = true)

        coEvery { innerTube.fetchAccountInfoResult(any(), checkAccountMatch = false) } returns
            YtFetchResult.Failure(YtSyncFailureKind.AUTH_EXPIRED, "Session expired", 401)

        suspend fun signIn() = verifyAndConnectYouTubeAccount(
            rawCookieHeader = "SAPISID=dummy_sap; SID=dummy_sid",
            ytAuthManager = auth,
            innerTube = innerTube,
            sessionPreferences = session,
            libraryManager = library,
            syncManager = sync,
            tasteProfileProvider = taste,
            feedRepository = feed,
            applicationScope = backgroundScope,
            retryDelaysMs = longArrayOf(0L),
        )
        assertThat(signIn()).isInstanceOf(YtConnectOutcome.Failed::class.java)
        coVerify(exactly = 0) { auth.connect(any(), any(), any(), any()) }
        coVerify(exactly = 0) { session.exitGuestMode() }

        // Valid cookies whose profile can't be loaded or read still sign in.
        for (kind in listOf(YtSyncFailureKind.NETWORK, YtSyncFailureKind.PARSE_ERROR, YtSyncFailureKind.HTTP_ERROR)) {
            coEvery { innerTube.fetchAccountInfoResult(any(), checkAccountMatch = false) } returns
                YtFetchResult.Failure(kind, "No profile")
            assertThat(signIn()).isInstanceOf(YtConnectOutcome.Connected::class.java)
        }
        coVerify(exactly = 3) { auth.connect(any(), YtMusicAuthManager.PLACEHOLDER_ACCOUNT_NAME, null, null) }
    }

    @Test
    fun verifyAndConnectPersistsVerifiedIdentityAndRefreshesOnAppScope() = runTest {
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val session = mockk<SessionPreferences>(relaxed = true)
        val library = mockk<YtMusicLibraryManager>(relaxed = true)
        val sync = mockk<YtMusicSyncManager>(relaxed = true)
        val taste = mockk<TasteProfileProvider>(relaxed = true)
        val feed = mockk<FeedRepository>(relaxed = true)
        val appJob = kotlinx.coroutines.SupervisorJob()
        val appScope = kotlinx.coroutines.CoroutineScope(appJob + kotlinx.coroutines.Dispatchers.Unconfined)

        coEvery { innerTube.fetchAccountInfoResult(any(), checkAccountMatch = false) } returns
            YtFetchResult.Success(YtAccountInfo("Verified User", "@verified", "https://example.com/u.jpg"))

        val outcome = verifyAndConnectYouTubeAccount(
            rawCookieHeader = "SAPISID=dummy_sap; SID=dummy_sid",
            ytAuthManager = auth,
            innerTube = innerTube,
            sessionPreferences = session,
            libraryManager = library,
            syncManager = sync,
            tasteProfileProvider = taste,
            feedRepository = feed,
            applicationScope = appScope,
            retryDelaysMs = longArrayOf(0L),
        )
        appJob.children.forEach { it.join() }
        appJob.cancel()
        assertThat(outcome).isEqualTo(
            YtConnectOutcome.Connected(YtAccountInfo("Verified User", "@verified", "https://example.com/u.jpg")),
        )
        coVerify(exactly = 1) { feed.clearAccountCache() }
        coVerify(exactly = 1) { taste.invalidate() }
        coVerify(exactly = 1) {
            auth.connect(any(), "Verified User", "@verified", "https://example.com/u.jpg")
        }
        coVerify(exactly = 1) { session.exitGuestMode() }
        coVerify(exactly = 1) { library.refresh() }
        coVerify(exactly = 1) { sync.syncNow("connected") }
    }

    @Test
    fun feedRepositorySeparatesBrandChannelCachesAddsHistoryTileAndDiscardsLateWrite() = runTest {
        val channelA = testAccount(name = "Channel A", handle = "@chA", pageId = "111")
        val channelB = testAccount(name = "Channel B", handle = "@chB", pageId = "222")
        val connectionFlow = MutableStateFlow(channelA)
        val ytAuth = mockk<YtMusicAuthManager>(relaxed = true)
        every { ytAuth.connection } returns connectionFlow
        coEvery { ytAuth.awaitLoadedConnection() } answers { connectionFlow.value }

        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val settings = mockk<SettingsPreferences>(relaxed = true)
        every { settings.settings } returns MutableStateFlow(MiscSettings(podcastsEnabled = false))
        val startedA = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        coEvery { innerTube.fetchHomePage() } returns HomePage()
        coEvery { innerTube.fetchTasteSignals(any(), any(), any()) } coAnswers {
            if (!startedA.isCompleted) {
                startedA.complete(Unit)
                gate.await()
            }
            YtMusicTasteSignals(
                recentTracks = listOf(YouTubeMusicTrack("hist0000001", "History Song", "History Artist")),
                likedTracks = listOf(YouTubeMusicTrack("like0000001", "Liked Song", "Liked Artist")),
            )
        }

        val repo = FeedRepository(
            innerTube = innerTube,
            recommendationRepository = mockk<RecommendationRepository>(relaxed = true),
            homeRepository = mockk<HomeRepository>(relaxed = true),
            tasteProfileProvider = mockk<TasteProfileProvider>(relaxed = true),
            ytAuth = ytAuth,
            playlistRepository = mockk<PlaylistRepository>(relaxed = true),
            podcastRepository = mockk<PodcastRepository>(relaxed = true),
            settingsPreferences = settings,
            context = RuntimeEnvironment.getApplication(),
            offlineLibrary = mockk(),
            songPlayStatsDao = mockk(relaxed = true),
        )

        val loadA = async { repo.loadFeed(null) }
        // Wait until channel A's load has captured channelA and entered fetchTasteSignals.
        startedA.await()
        // Switch to brand channel B before channel A's fetch finishes.
        connectionFlow.value = channelB
        gate.complete(Unit)
        val resultA = loadA.await()
        assertThat(resultA.quickTiles.any { it.collection == "yt_recent" }).isTrue()
        assertThat(repo.getCachedFeed(null, channelA)).isNull()
        assertThat(repo.getCachedFeed(null, channelB)).isNull()

        // Complete a real load on channel B and confirm isolation from channel A.
        val resultB = repo.loadFeed(null)
        assertThat(resultB.ytAccountScopeKey).isEqualTo(channelB.accountScopeKey())
        assertThat(repo.getCachedFeed(null, channelB)).isNotNull()
        assertThat(repo.getCachedFeed(null, channelA)).isNull()

        repo.clearAccountCache()
        assertThat(repo.getCachedFeed(null, channelB)).isNull()
    }

    private suspend fun playlistHeaderAuthor(header: String): String? {
        val account = testAccount()
        val auth = mockk<YtMusicAuthManager>()
        every { auth.connection } returns MutableStateFlow(account)
        val api = realApi(auth)
        coEvery { api.fetchPlaylistRoot("VLPL_shared", account, false) } returns (json(header) to true)
        return requireNotNull(api.fetchPlaylist("PL_shared")).author
    }

    @Test
    fun playlistHeaderCreditsTheLinkedChannelInsteadOfThePlaylistLabel() = runTest {
        val author = playlistHeaderAuthor(
            """{"header":{"musicDetailHeaderRenderer":{
                "title":{"runs":[{"text":"Road trip"}]},
                "subtitle":{"runs":[{"text":"Playlist"},{"text":" • "},
                    {"text":"Original curator","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_creator"}}}]},
                "secondSubtitle":{"runs":[{"text":"0 songs"}]}
            }}}""",
        )
        assertThat(author).isEqualTo("Original curator")
    }

    @Test
    fun linkedCreatorsKeepMetadataWordsWhenImported() = runTest {
        val repo = mockk<PlaylistRepository>()
        coEvery { repo.save(any(), any(), any(), any(), any()) } answers {
            SavedPlaylist(1L, firstArg(), secondArg(), thirdArg(), arg(3), 0L)
        }
        val importer = PlaylistImportManager(repo, mockk(), mockk(), mockk(), mockk())
        for (name in listOf("The Playlist Guy", "My Songs", "21 Playlist Makers")) {
            val author = playlistHeaderAuthor(
                """{"header":{"musicDetailHeaderRenderer":{
                    "title":{"runs":[{"text":"Road trip"}]},
                    "subtitle":{"runs":[{"text":"Playlist"},{"text":" • "},
                        {"text":"$name","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_creator"}}}]}
                }}}""",
            )
            assertThat(author).isEqualTo(name)
            val saved = importer.importYouTubePlaylist(YouTubePlaylistResult("PL_shared", "Road trip", author = author))
            assertThat(saved.youtubeCreator).isEqualTo(name)
        }
    }

    @Test
    fun playlistHeaderWithoutACreatorDoesNotCreditTheTypeOrTrackCount() = runTest {
        val author = playlistHeaderAuthor(
            """{"header":{"musicResponsiveHeaderRenderer":{
                "title":{"runs":[{"text":"Road trip"}]},
                "subtitle":{"runs":[{"text":"Playlist"},{"text":" • "},{"text":"2025"}]},
                "secondSubtitle":{"runs":[{"text":"0 songs"}]}
            }}}""",
        )
        assertThat(author).isNull()
    }

    @Test
    fun playlistHeaderUsesTheCreatorStraplineBeforeTheType() = runTest {
        val author = playlistHeaderAuthor(
            """{"header":{"musicResponsiveHeaderRenderer":{
                "title":{"runs":[{"text":"Road trip"}]},
                "subtitle":{"runs":[{"text":"Playlist"}]},
                "straplineTextOne":{"runs":[{"text":"Original curator"}]}
            }}}""",
        )
        assertThat(author).isEqualTo("Original curator")
    }

    @Test
    fun libraryRefreshDoesNotMistakeASongCountForTheCreator() {
        val api = realApi()
        for (metadata in listOf("12 songs", "12 tracks", "1.2K views", "Track 16", "3:45", "2025", "Playlist")) {
            val row = api.parsePlaylistRenderers(json(
                """{"musicTwoRowItemRenderer":{
                    "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL_shared"}},
                    "title":{"runs":[{"text":"Road trip"}]},
                    "subtitle":{"runs":[{"text":"$metadata"}]}
                }}""",
            )).single()

            if (metadata == "12 songs") assertThat(row.trackCountText).isEqualTo("12 songs")
            assertThat(row.author).isNull()
        }
    }

    @Test
    fun libraryRefreshAndProgressiveDetailKeepTheOriginalPlaylistCreator() = runTest {
        val account = testAccount(name = "Listener")
        val auth = mockk<YtMusicAuthManager>()
        every { auth.connection } returns MutableStateFlow(account)
        coEvery { auth.awaitLoadedConnection() } returns account
        val prefs = mockk<YtMusicPreferences>(relaxed = true)
        every { prefs.hiddenLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.pinnedLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.playlistMappings } returns MutableStateFlow(emptyMap())
        val id = "PL_shared"
        coEvery { prefs.cachedLibraryPlaylists(account.channelScopeKey()) } returns listOf(
            YtCachedLibraryPlaylist(id, "Road trip", author = "Original curator", artworkUrl = "https://example.org/cover"),
        )
        val api = mockk<InnerTubeMusicApi>()
        coEvery { api.fetchLibraryPlaylists() } returns listOf(YouTubePlaylistSummary(id, "Road trip", trackCountText = "1 track"))
        val songs = listOf(YouTubeMusicTrack(videoId = "playlist001", title = "Song", artist = "Band"))
        coEvery { api.fetchPlaylist(id, null, true, any()) } answers {
            arg<(List<YouTubeMusicTrack>) -> Unit>(3)(songs)
            YouTubePlaylistResult(id, "Road trip", author = account.accountName, tracks = songs, trackCount = 1)
        }
        val repo = mockk<PlaylistRepository>()
        every { repo.playlists } returns MutableStateFlow(emptyList())
        val manager = YtMusicLibraryManager(
            RuntimeEnvironment.getApplication(), auth, prefs, api, mockk(), repo, backgroundScope,
        )

        val rows = manager.playlists.first { list -> list.any { it.remotePlaylistId == id && it.remoteTrackCount == 1 } }
        val row = rows.single { it.remotePlaylistId == id }
        val updates = mutableListOf<String>()
        val detail = manager.loadDetail(row.id) { updates += it.subtitle }

        assertThat(manager.accountPlaylists.value.single { it.id == id }.author).isEqualTo("Original curator")
        assertThat(row.subtitle).isEqualTo("Original curator")
        assertThat(updates).containsExactly("Original curator", "Original curator").inOrder()
        assertThat(detail?.subtitle).isEqualTo("Original curator")
        assertThat(detail?.tracks?.single()?.name).isEqualTo("Song")

        coEvery { api.fetchLibraryPlaylists() } returns listOf(
            YouTubePlaylistSummary(id, "Road trip", author = account.accountName),
            YouTubePlaylistSummary("PL_own", "My playlist", author = account.accountName, artworkUrl = "https://example.org/own"),
        )
        manager.refresh()
        val refreshed = manager.playlists.first { list -> list.any { it.remotePlaylistId == "PL_own" } }
        assertThat(refreshed.single { it.remotePlaylistId == id }.subtitle).isEqualTo("Original curator")
        assertThat(refreshed.single { it.remotePlaylistId == "PL_own" }.subtitle).isEqualTo("Listener")
    }

    @Test
    fun libraryManagerClearsOnChannelSwitchDiscardsLateFetchAndNeverUsesLocalLikes() = runTest {
        val channelA = testAccount(name = "Channel A", handle = "@a", pageId = "100")
        val channelB = testAccount(name = "Channel B", handle = "@b", pageId = "200")
        val connectionFlow = MutableStateFlow(channelA)
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns connectionFlow
        coEvery { auth.awaitLoadedConnection() } returns channelA

        val prefs = mockk<YtMusicPreferences>(relaxed = true)
        every { prefs.hiddenLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.pinnedLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.playlistMappings } returns MutableStateFlow(emptyMap())
        coEvery { prefs.cachedLibraryPlaylists(any()) } returns emptyList()

        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val startedA = CompletableDeferred<Unit>()
        val gateA = CompletableDeferred<Unit>()
        val finishedB = CompletableDeferred<Unit>()
        coEvery { innerTube.fetchLibraryPlaylists() } coAnswers {
            if (connectionFlow.value == channelA) {
                startedA.complete(Unit)
                gateA.await()
                listOf(YouTubePlaylistSummary("PL_A", "Channel A Playlist"))
            } else {
                listOf(YouTubePlaylistSummary("PL_B", "Channel B Playlist")).also {
                    finishedB.complete(Unit)
                }
            }
        }
        coEvery { innerTube.fetchPlaylist(any(), any(), any(), any()) } returns null

        val playlistRepo = mockk<PlaylistRepository>(relaxed = true)
        every { playlistRepo.playlists } returns MutableStateFlow(emptyList())
        coEvery { playlistRepo.getLikedSongs() } returns SavedPlaylist(
            id = 1L,
            title = "Local Liked",
            subtitle = "",
            mode = LIKED_SONGS_MODE,
            tracks = listOf(GeneratedTrack("Local Only", "Local Artist", url = "https://music.youtube.com/watch?v=local000001")),
            createdAtMillis = 0L,
        )

        val manager = YtMusicLibraryManager(
            context = RuntimeEnvironment.getApplication(),
            auth = auth,
            preferences = prefs,
            innerTube = innerTube,
            importManager = mockk<PlaylistImportManager>(relaxed = true),
            playlistRepository = playlistRepo,
            applicationScope = backgroundScope,
        )
        advanceUntilIdle()
        // Wait until channel A's request is truly in flight before switching directly to B.
        startedA.await()
        connectionFlow.value = channelB
        gateA.complete(Unit)
        finishedB.await()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default.limitedParallelism(1)) {
            kotlinx.coroutines.withTimeout(2_000L) {
                manager.accountPlaylists.first { list -> list.any { it.id == "PL_B" } }
            }
        }
        advanceUntilIdle()

        // Channel A's playlist must never leak into channel B's state; B's playlists and LM are loaded.
        assertThat(manager.accountPlaylists.value.none { it.id == "PL_A" }).isTrue()
        assertThat(manager.accountPlaylists.value.any { it.id == "PL_B" }).isTrue()
        val lmLocalId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default.limitedParallelism(1)) {
            kotlinx.coroutines.withTimeout(2_000L) {
                manager.playlists.first { list -> list.any { it.remotePlaylistId == "LM" } }
            }
        }.first { it.remotePlaylistId == "LM" }.id
        val detail = manager.loadDetail(lmLocalId)
        assertThat(detail?.tracks.orEmpty()).isEmpty()
        coVerify(exactly = 0) { playlistRepo.getLikedSongs() }
    }

    @Test
    fun libraryManagerColdRestartPreservesMatchingDiskCacheAndWipesOnSwitch() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val channelA = testAccount(name = "Channel A", handle = "@a", pageId = "100")
        val channelB = testAccount(name = "Channel B", handle = "@b", pageId = "200")
        val cacheDir = java.io.File(context.cacheDir, "yt_remote_playlists").apply { mkdirs() }
        val detailFile = java.io.File(cacheDir, "-42.json")
        detailFile.writeText(
            """{"id":-42,"title":"Saved Mix","subtitle":"YouTube Music • Connected account","remotePlaylistId":"PL_A","tracks":[{"name":"Cached Song","artist":"Cached Artist","url":"https://music.youtube.com/watch?v=cache000001"}],"playlistContentVersion":3,"accountScopeKey":"${channelA.channelScopeKey()}"}""",
        )

        val connectionFlow = MutableStateFlow(channelA)
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns connectionFlow
        coEvery { auth.awaitLoadedConnection() } returns channelA
        val prefs = mockk<YtMusicPreferences>(relaxed = true)
        every { prefs.hiddenLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.pinnedLibraryPlaylistIds } returns MutableStateFlow(emptySet())
        every { prefs.playlistMappings } returns MutableStateFlow(emptyMap())
        coEvery { prefs.cachedLibraryPlaylists(any()) } returns emptyList()
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val finishedA = CompletableDeferred<Unit>()
        val finishedB = CompletableDeferred<Unit>()
        coEvery { innerTube.fetchLibraryPlaylists() } coAnswers {
            emptyList<YouTubePlaylistSummary>().also {
                when (connectionFlow.value) {
                    channelA -> finishedA.complete(Unit)
                    channelB -> finishedB.complete(Unit)
                }
            }
        }
        val playlistRepo = mockk<PlaylistRepository>(relaxed = true)
        every { playlistRepo.playlists } returns MutableStateFlow(emptyList())

        YtMusicLibraryManager(
            context = context,
            auth = auth,
            preferences = prefs,
            innerTube = innerTube,
            importManager = mockk<PlaylistImportManager>(relaxed = true),
            playlistRepository = playlistRepo,
            applicationScope = backgroundScope,
        )
        advanceUntilIdle()
        finishedA.await()
        // Same-account cold restart must NOT wipe matching cached playlist detail files.
        assertThat(detailFile.exists()).isTrue()

        // Switching to a different brand channel MUST wipe outgoing disk cache.
        connectionFlow.value = channelB
        finishedB.await()
        assertThat(detailFile.exists()).isFalse()
    }

    @Test
    fun fetchPlaylistPreservesMetadataForEmptyNamedPlaylist() = runTest {
        val account = testAccount()
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns MutableStateFlow(account)
        val api = realApi(auth)

        coEvery { api.browseRoot(any(), authenticated = true, any(), any(), any()) } returns json(
            """{"header":{"musicDetailHeaderRenderer":{
                "title":{"runs":[{"text":"Road Trip"}]},
                "subtitle":{"runs":[{"text":"Test Author"}]},
                "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://example.com/trip.jpg"}]}}},
                "secondSubtitle":{"runs":[{"text":"0 songs"}]}
            }},"contents":{}}""",
        )

        val result = api.fetchPlaylist("PL_EMPTY_001")
        assertThat(result).isNotNull()
        assertThat(result?.title).isEqualTo("Road Trip")
        assertThat(result?.author).isEqualTo("Test Author")
        assertThat(result?.artworkUrl).isEqualTo("https://example.com/trip.jpg")
        assertThat(result?.tracks).isEmpty()
        assertThat(result?.isComplete).isTrue()
    }

    @Test
    fun fetchPlaylistAdoptsRefreshedCookiesForSameChannelAcrossContinuationPages() = runTest {
        val oldAccount = testAccount(name = "Channel A", pageId = "100")
        val refreshedAccount = oldAccount.copy(cookies = mapOf("SAPISID" to "rotated_sap", "SID" to "rotated_sid"))
        val connectionFlow = MutableStateFlow(oldAccount)
        val auth = mockk<YtMusicAuthManager>(relaxed = true)
        every { auth.connection } returns connectionFlow
        val api = realApi(auth)

        coEvery { api.browseRoot(any(), authenticated = true, any(), eq(oldAccount), any()) } coAnswers {
            // Simulate cookie refresh occurring during page 1 fetch before continuation page 2 runs.
            connectionFlow.value = refreshedAccount
            json(
                """{"header":{"musicDetailHeaderRenderer":{"title":{"runs":[{"text":"Long List"}]}}},
                    "contents":{"musicPlaylistShelfRenderer":{
                        "contents":[{"musicResponsiveListItemRenderer":{
                            "playlistItemData":{"videoId":"vid00000001"},
                            "flexColumns":[
                                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song 1"}]}}},
                                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist 1"}]}}}
                            ]
                        }}],
                        "continuations":[{"nextContinuationData":{"continuation":"page_2_token"}}]
                    }}}""",
            )
        }
        coEvery { api.browseContinuation("page_2_token", authenticated = true, account = any()) } coAnswers {
            val passedAccount = thirdArg<YtConnection?>()
            assertThat(passedAccount).isEqualTo(refreshedAccount)
            json(
                """{"continuationContents":{"musicPlaylistShelfContinuation":{
                    "contents":[{"musicResponsiveListItemRenderer":{
                        "playlistItemData":{"videoId":"vid00000002"},
                        "flexColumns":[
                            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song 2"}]}}},
                            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist 2"}]}}}
                        ]
                    }}]
                }}}""",
            )
        }
        val result = api.fetchPlaylistInternal(
            playlistIdOrUrl = "LM",
            account = oldAccount,
            strictAuthForLiked = true,
        )
        assertThat(result).isInstanceOf(YtFetchResult.Success::class.java)
        val tracks = (result as YtFetchResult.Success).data.tracks
        assertThat(tracks.map { it.videoId }).containsExactly("vid00000001", "vid00000002").inOrder()
    }

    @Test
    fun feedRepositoryMatchesYtAccountCacheEvenWithLastFmUsernameAndGuestStartupPreservesFeed() = runTest {
        val channelA = testAccount(name = "Channel A", handle = "@a", pageId = "100")
        val channelB = testAccount(name = "Channel B", handle = "@b", pageId = "200")
        val connectionFlow = MutableStateFlow(channelA)
        val ytAuth = mockk<YtMusicAuthManager>(relaxed = true)
        every { ytAuth.connection } returns connectionFlow
        coEvery { ytAuth.awaitLoadedConnection() } answers { connectionFlow.value }

        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val settings = mockk<SettingsPreferences>(relaxed = true)
        every { settings.settings } returns MutableStateFlow(MiscSettings(podcastsEnabled = false))
        coEvery { innerTube.fetchHomePage() } returns HomePage()
        coEvery { innerTube.fetchTasteSignals(any(), any(), any()) } returns YtMusicTasteSignals(
            recentTracks = listOf(YouTubeMusicTrack("hist0000001", "History Song", "History Artist")),
            likedTracks = listOf(YouTubeMusicTrack("like0000001", "Liked Song", "Liked Artist")),
        )

        val repo = FeedRepository(
            innerTube = innerTube,
            recommendationRepository = mockk<RecommendationRepository>(relaxed = true),
            homeRepository = mockk<HomeRepository>(relaxed = true),
            tasteProfileProvider = mockk<TasteProfileProvider>(relaxed = true),
            ytAuth = ytAuth,
            playlistRepository = mockk<PlaylistRepository>(relaxed = true),
            podcastRepository = mockk<PodcastRepository>(relaxed = true),
            settingsPreferences = settings,
            context = RuntimeEnvironment.getApplication(),
            offlineLibrary = mockk(),
            songPlayStatsDao = mockk(relaxed = true),
        )

        repo.loadFeed("lastfm_user")
        val ytOnlyCached = repo.getCachedFeedForYtAccount(channelA)
        assertThat(ytOnlyCached?.ytLikedSongs?.map { it.videoId }).containsExactly("like0000001")
        assertThat(repo.getCachedFeedForYtAccount(channelB)).isNull()
        assertThat(repo.getCachedFeedForYtAccount(YtConnection.DISCONNECTED)).isNull()
    }
}
