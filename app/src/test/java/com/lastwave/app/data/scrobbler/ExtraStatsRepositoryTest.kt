package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.network.LastFmSigner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class ExtraStatsRepositoryTest {
    private val prefs = mockk<ExtraScrobblerPreferences> { coEvery { save(any(), any()) } just Runs }
    private val account = ScrobblerAccount("secret-session", "listener")
    private val now = System.currentTimeMillis() / 1000

    private fun repository(respond: (Request) -> Pair<Int, String>): ExtraStatsRepository {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val (code, body) = respond(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("test").body(body.toResponseBody()).build()
        }.build()
        return ExtraStatsRepository(ListenBrainzClient(http, prefs), LibreFmClient(http, prefs))
    }

    private fun Request.params(): Map<String, String> = (body as FormBody).let { form ->
        (0 until form.size).associate { form.name(it) to form.value(it) }
    }

    @Test fun libreSignedReadsParseGnuFmSingletonsAndUnsupportedAlbums() = runBlocking {
        val requests = mutableListOf<Request>()
        val repo = repository { request ->
            requests += request
            val params = request.params()
            200 to when (params["method"]) {
                "user.getRecentTracks" -> """{"recenttracks":{"track":[{"name":"Now","artist":{"#text":"Artist","mbid":""},"@attr":{"nowplaying":"true"}},{"name":"Song","artist":{"#text":"Artist","mbid":""},"album":"Album","date":{"uts":"$now"}}],"@attr":{"page":"1","totalPages":"2"}}}"""
                "user.getInfo" -> """{"user":{"name":"listener","playcount":"47"}}"""
                "user.getTopTracks" -> """{"toptracks":{"track":{"name":"Song","artist":{"name":"Artist"},"playcount":"12","image":{"#text":"https://art/large","size":"large"}},"@attr":{"total":"9"}}}"""
                "user.getTopArtists" -> """{"topartists":{"artist":{"name":"Artist","playcount":"47"},"@attr":{"total":"3"}}}"""
                "user.getTopAlbums" -> """{"error":{"#text":"Invalid Method","code":"3"}}"""
                else -> error("Unexpected method")
            }
        }
        val data = repo.fetch(ExtraService.LIBREFM, account).getOrThrow()
        assertThat(data.recent.single().timestampMillis).isEqualTo(now * 1000)
        assertThat(data.nowPlaying?.name).isEqualTo("Now")
        assertThat(data.topTracks.single().playCount).isEqualTo(12)
        assertThat(data.topTracks.single().artworkUrl).isEqualTo("https://art/large")
        assertThat(data.topArtists.single().name).isEqualTo("Artist")
        assertThat(data.topAlbums.single().name).isEqualTo("Album")
        assertThat(data.stats.scrobbles).isEqualTo(47)
        assertThat(data.stats.trackCount).isEqualTo(9)
        assertThat(data.stats.artistCount).isEqualTo(3)
        assertThat(data.totalPages).isEqualTo(2)
        assertThat(data.warning).contains("latest 100 listens")
        assertThat(requests.map { it.params()["period"] }).containsAtLeast("overall", "7day", "1month")
        requests.forEach { request ->
            val params = request.params()
            assertThat(request.url.toString()).isEqualTo("https://libre.fm/2.0/")
            assertThat(params["sk"]).isEqualTo("secret-session")
            assertThat(params["format"]).isEqualTo("json")
            assertThat(params["api_key"]).isEqualTo("0".repeat(32))
            val signingText = params.filterKeys { it !in setOf("format", "api_sig") }.toSortedMap()
                .entries.joinToString("") { it.key + it.value } + "0".repeat(32)
            assertThat(params["api_sig"]).isEqualTo(LastFmSigner.md5(signingText))
        }
    }

    @Test fun libreEmptyLeafContainersAreAnEmptyAccount() = runBlocking {
        val repo = repository { request ->
            200 to when (request.params()["method"]) {
                "user.getRecentTracks" -> """{"recenttracks":{"#text":"","user":"listener","page":"1","totalPages":"0"}}"""
                "user.getInfo" -> """{"user":{"playcount":"0"}}"""
                "user.getTopArtists" -> """{"topartists":{"#text":"","total":"0"}}"""
                "user.getTopAlbums" -> """{"topalbums":{"album":[],"@attr":{"total":"0"}}}"""
                else -> """{"toptracks":{"#text":"","total":"0"}}"""
            }
        }
        val data = repo.fetch(ExtraService.LIBREFM, account).getOrThrow()
        assertThat(data.recent).isEmpty()
        assertThat(data.topTracks).isEmpty()
        assertThat(data.topArtists).isEmpty()
        assertThat(data.topAlbums).isEmpty()
        assertThat(data.stats.scrobbles).isEqualTo(0)
        assertThat(data.warning).isNull()
    }

    @Test fun libreRecentPaginationPreservesSingletonAndPage() = runBlocking {
        val repo = repository { request ->
            assertThat(request.params()["page"]).isEqualTo("2")
            200 to """{"recenttracks":{"track":{"name":"Song","artist":"Artist","date":{"uts":"1234"}},"@attr":{"totalPages":"3"}}}"""
        }
        val page = repo.fetchRecent(ExtraService.LIBREFM, account, page = 2).getOrThrow()
        assertThat(page.page).isEqualTo(2)
        assertThat(page.totalPages).isEqualTo(3)
        assertThat(page.tracks.single().artist).isEqualTo("Artist")
    }

    private fun brainzResponse(request: Request): Pair<Int, String> = 200 to when (request.url.pathSegments.last()) {
        "listens" -> """{"payload":{"listens":[{"listened_at":$now,"track_metadata":{"track_name":"Song","artist_name":"Artist","release_name":"Album"}}]}}"""
        "recordings" -> """{"payload":{"recordings":[{"track_name":"Song","artist_name":"Artist","listen_count":12}],"total_recording_count":9}}"""
        "artists" -> """{"payload":{"artists":[{"artist_name":"Artist","listen_count":47}],"total_artist_count":3}}"""
        "releases" -> """{"payload":{"releases":[{"release_name":"Album","artist_name":"Artist","listen_count":8}],"total_release_count":4}}"""
        "listening-activity" -> """{"payload":{"listening_activity":[{"from_ts":1000,"to_ts":2000,"listen_count":45}]}}"""
        "listen-count" -> """{"payload":{"count":47}}"""
        "playing-now" -> """{"payload":{"listens":[{"track_metadata":{"track_name":"Now","artist_name":"Artist"}}]}}"""
        "validate-token" -> """{"valid":true,"user_name":"listener"}"""
        else -> error("Unexpected endpoint")
    }

    @Test fun listenBrainzMapsPayloadCountsAndEscapesUsernameOnce() = runBlocking {
        val requests = mutableListOf<Request>()
        val repo = repository { request -> requests += request; brainzResponse(request) }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account.copy(user = "a/b %")).getOrThrow()
        assertThat(data.stats.scrobbles).isEqualTo(47)
        assertThat(data.stats.trackCount).isEqualTo(9)
        assertThat(data.stats.artistCount).isEqualTo(3)
        assertThat(data.stats.albumCount).isEqualTo(4)
        assertThat(data.topTracks.single().playCount).isEqualTo(12)
        assertThat(data.topAlbums.single().playCount).isEqualTo(8)
        assertThat(data.nowPlaying?.isNowPlaying).isTrue()
        assertThat(data.nowPlaying?.timestampMillis).isNull()
        requests.forEach { request ->
            assertThat(request.url.host).isEqualTo("api.listenbrainz.org")
            assertThat(request.header("Authorization")).isEqualTo("Token secret-session")
            assertThat(request.url.queryParameter("token")).isNull()
            assertThat(request.url.encodedPath).contains("a%2Fb%20%25")
            if ("stats" in request.url.pathSegments) assertThat(request.url.queryParameter("range")).isEqualTo("all_time")
        }
    }

    @Test fun tasteSamplesSkipDashboardRequestsAndKeepDashboardCacheSeparate() = runBlocking {
        val requests = java.util.Collections.synchronizedList(mutableListOf<Request>())
        val repo = repository { request -> requests += request; brainzResponse(request) }
        val taste = repo.fetchBrainzTaste(account).getOrThrow()
        assertThat(taste.recent.single().name).isEqualTo("Song")
        assertThat(taste.topTracks.single().playCount).isEqualTo(12)
        assertThat(taste.topArtists.single().name).isEqualTo("Artist")
        assertThat(requests.map { it.url.pathSegments.last() })
            .containsExactly("listens", "recordings", "artists")
        assertThat(requests.single { it.url.pathSegments.last() == "listens" }.url.queryParameter("count"))
            .isEqualTo("100")
        assertThat(repo.fetchBrainzTaste(account).getOrThrow()).isEqualTo(taste)
        assertThat(requests).hasSize(3)
        assertThat(repo.cachedStats(ExtraService.LISTENBRAINZ, account)).isNull()

        val dashboard = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(dashboard.stats.scrobbles).isEqualTo(47)
        assertThat(requests.filter { it.url.pathSegments.last() == "listens" }
            .map { it.url.queryParameter("count") }).containsExactly("100", "1000").inOrder()
        val requestCount = requests.size
        assertThat(repo.fetchBrainzTaste(account).getOrThrow()).isEqualTo(dashboard)
        assertThat(requests).hasSize(requestCount)
    }

    @Test fun tasteRetainsRankingsWhenRecentListensFail() = runBlocking {
        val repo = repository { request ->
            if (request.url.pathSegments.last() == "listens") 401 to "" else brainzResponse(request)
        }
        val taste = repo.fetchBrainzTaste(account).getOrThrow()
        assertThat(taste.recent).isEmpty()
        assertThat(taste.topTracks.single().name).isEqualTo("Song")
        assertThat(taste.topArtists.single().name).isEqualTo("Artist")
    }

    @Test fun transientListenBrainzFailuresRetryAutomatically() = runBlocking {
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val repo = repository { request ->
            if (request.url.pathSegments.last() == "listens" && attempts.incrementAndGet() == 1) 503 to ""
            else brainzResponse(request)
        }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(data.recent.single().name).isEqualTo("Song")
        assertThat(attempts.get()).isEqualTo(2)
    }

    @Test fun leavingOneScreenDoesNotCancelAnotherScreensSharedStatsRequest() = runBlocking {
        withTimeout(5_000L) {
            val started = CompletableDeferred<Unit>()
            val release = java.util.concurrent.CountDownLatch(1)
            val requests = java.util.concurrent.atomic.AtomicInteger()
            val repo = repository { request ->
                if (request.url.pathSegments.last() == "listens") {
                    requests.incrementAndGet()
                    started.complete(Unit)
                    release.await(3, java.util.concurrent.TimeUnit.SECONDS)
                }
                brainzResponse(request)
            }
            val firstScreen = async { repo.fetch(ExtraService.LISTENBRAINZ, account) }
            started.await()
            val secondScreen = async { repo.fetch(ExtraService.LISTENBRAINZ, account) }
            yield()
            firstScreen.cancelAndJoin()
            release.countDown()
            assertThat(secondScreen.await().getOrThrow().recent.single().name).isEqualTo("Song")
            assertThat(requests.get()).isEqualTo(1)
        }
    }

    @Test fun failedRefreshKeepsSavedStats() = runBlocking {
        var offline = false
        val repo = repository { request -> if (offline) 401 to "" else brainzResponse(request) }
        val first = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        offline = true
        val refreshed = repo.fetchFresh(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(refreshed.recent).isEqualTo(first.recent)
        assertThat(refreshed.stats).isEqualTo(first.stats)
        assertThat(refreshed.warning).contains("saved")
    }

    @Test fun listenBrainz204UsesListensForRankingsAndTrueRollingPeriods() = runBlocking {
        val old = now - 40 * 86_400
        val middle = now - 15 * 86_400
        val repo = repository { request ->
            when (request.url.pathSegments.last()) {
                "recordings", "artists", "releases", "listening-activity" -> 204 to ""
                "listens" -> 200 to """{"payload":{"listens":[{"listened_at":$now,"track_metadata":{"track_name":"Song","artist_name":"Artist","release_name":"Album"}},{"listened_at":$middle,"track_metadata":{"track_name":"Song","artist_name":"Artist","release_name":"Album"}},{"listened_at":$old,"track_metadata":{"track_name":"Old","artist_name":"Other"}}]}}"""
                "playing-now" -> 200 to """{"payload":{"listens":[]}}"""
                "listen-count" -> 200 to """{"payload":{"count":3}}"""
                else -> error("Unexpected endpoint")
            }
        }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(data.recent).hasSize(3)
        assertThat(data.topTracks.first().playCount).isEqualTo(2)
        assertThat(data.topArtists.first().playCount).isEqualTo(2)
        assertThat(data.topAlbums.single().playCount).isEqualTo(2)
        assertThat(data.topTracks7Days.single().playCount).isEqualTo(1)
        assertThat(data.topTracks30Days.single().playCount).isEqualTo(2)
        assertThat(data.stats.scrobbles).isEqualTo(3)
        assertThat(data.warning).isNull()
    }

    @Test fun listenBrainzResolvesLegacyMissingUsernameFromToken() = runBlocking {
        val requests = mutableListOf<Request>()
        val repo = repository { request -> requests += request; brainzResponse(request) }
        assertThat(repo.fetchRecent(ExtraService.LISTENBRAINZ, account.copy(user = "")).isSuccess).isTrue()
        assertThat(requests.first().url.encodedPath).isEqualTo("/1/validate-token")
        assertThat(requests.last().url.encodedPath).isEqualTo("/1/user/listener/listens")
    }

    @Test fun customListenBrainzBasePathAndUsernameUseTheirOwnServer() = runBlocking {
        val repo = repository { request ->
            assertThat(request.url.host).isEqualTo("brainz.example")
            assertThat(request.url.encodedPath).isEqualTo("/prefix/1/user/a%2Fb/listens")
            assertThat(request.url.queryParameter("count")).isEqualTo("1000")
            200 to """{"payload":{"listens":[]}}"""
        }
        assertThat(repo.fetchRecent(ExtraService.LISTENBRAINZ,
            account.copy(user = "a/b", server = "https://brainz.example/prefix/")).getOrThrow().tracks).isEmpty()
    }
    @Test fun listenBrainzTokenWithoutUsernameCannotBeSaved() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test")
                .body("""{"valid":true}""".toResponseBody()).build()
        }.build()
        assertThat(ListenBrainzClient(http, prefs).connect("token", "")).isNotNull()
        coVerify(exactly = 0) { prefs.save(any(), any()) }
    }

    @Test fun malformedRecentResponsesAreFailuresWithoutSecrets() = runBlocking {
        for (service in ExtraService.entries) {
            for (response in listOf(200 to "{}", 200 to "not-json", 200 to """{"payload":{"listens":{}},"recenttracks":{}}""", 503 to "secret-session")) {
                val result = repository { response }.fetch(service, account)
                assertThat(result.isFailure).isTrue()
                assertThat(result.exceptionOrNull()?.message).doesNotContain("secret-session")
            }
        }
    }

    @Test fun malformedOptionalStatsDoNotDiscardRecentListens() = runBlocking {
        val repo = repository { request ->
            if (request.url.pathSegments.last() == "recordings") 200 to """{"payload":{}}""" else brainzResponse(request)
        }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(data.recent).hasSize(1)
        assertThat(data.topTracks.single().playCount).isEqualTo(1)
        assertThat(data.warning).contains("unavailable")
    }

    @Test fun fallbackTotalsCountEveryDistinctListenBeyondTheFirstHundred() = runBlocking {
        val listens = (0 until 150).joinToString(",") { i -> """{"listened_at":${now - i},"track_metadata":{"track_name":"Song $i","artist_name":"Artist $i","release_name":"Album $i"}}""" }
        val repo = repository { request ->
            when (request.url.pathSegments.last()) {
                "recordings", "artists", "releases", "listening-activity" -> 204 to ""
                "listens" -> 200 to """{"payload":{"listens":[$listens]}}"""
                "playing-now" -> 200 to """{"payload":{"listens":[]}}"""
                "listen-count" -> 200 to """{"payload":{"count":150}}"""
                else -> error("Unexpected endpoint")
            }
        }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(data.stats.trackCount).isEqualTo(150)
        assertThat(data.stats.artistCount).isEqualTo(150)
        assertThat(data.stats.albumCount).isEqualTo(150)
    }
    @Test fun listenBrainzRecentPaginationUsesExclusiveOldestTimestamp() = runBlocking {
        val requests = mutableListOf<Request>()
        val listens = (0 until 1000).joinToString(",") { i -> """{"listened_at":${now - i},"track_metadata":{"track_name":"Song $i","artist_name":"Artist"}}""" }
        val repo = repository { request ->
            requests += request
            200 to if (request.url.queryParameter("max_ts") == null) """{"payload":{"listens":[$listens]}}""" else """{"payload":{"listens":[]}}"""
        }
        val first = repo.fetchRecent(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(first.totalPages).isEqualTo(2)
        assertThat(first.cursor).isEqualTo(now - 999)
        val second = repo.fetchRecent(ExtraService.LISTENBRAINZ, account, 2, first.cursor).getOrThrow()
        assertThat(requests.last().url.queryParameter("max_ts")).isEqualTo((now - 999).toString())
        assertThat(requests.last().url.queryParameter("min_ts")).isNull()
        assertThat(second.totalPages).isEqualTo(2)
    }

    @Test fun listenBrainzPreservesAlbumDurationCaaArtAndTopArtistsWithRange() = runBlocking {
        val mbid = "11111111-1111-1111-1111-111111111111"
        val caa = "22222222-2222-2222-2222-222222222222"
        val repo = repository { request ->
            200 to when (request.url.pathSegments.last()) {
                "listens" -> """{"payload":{"listens":[{"listened_at":$now,"track_metadata":{"track_name":"Song","artist_name":"Artist","release_name":"Discovery","additional_info":{"duration_ms":245000},"mbid_mapping":{"caa_release_mbid":"$caa","artist_mbids":["$mbid"]}}}]}}"""
                "artists" -> """{"payload":{"artists":[{"artist_name":"Artist","artist_mbids":["$mbid"],"listen_count":19}],"total_artist_count":1}}"""
                "recordings" -> """{"payload":{"recordings":[{"track_name":"Song","artist_name":"Artist","release_name":"Discovery","caa_release_mbid":"$caa","listen_count":19}],"total_recording_count":1}}"""
                "releases" -> """{"payload":{"releases":[{"release_name":"Discovery","artist_name":"Artist","caa_release_mbid":"$caa","listen_count":19}],"total_release_count":1}}"""
                "listening-activity" -> """{"payload":{"listening_activity":[{"from_ts":1000,"to_ts":2000,"listen_count":19}]}}"""
                "listen-count" -> """{"payload":{"count":19}}"""
                "playing-now" -> """{"payload":{"listens":[]}}"""
                else -> error("Unexpected endpoint")
            }
        }
        val data = repo.fetch(ExtraService.LISTENBRAINZ, account).getOrThrow()
        assertThat(data.recent.single().album).isEqualTo("Discovery")
        assertThat(data.recent.single().durationMs).isEqualTo(245_000L)
        assertThat(data.recent.single().artworkUrl).contains(caa)
        assertThat(data.topAlbums.single().artworkUrl).contains(caa)
        assertThat(data.topArtists.single().mbid).isEqualTo(mbid)
        val rangedArtists = repo.fetchBrainzTopArtists(account, range = "week")
        assertThat(rangedArtists.single().mbid).isEqualTo(mbid)
    }
    @Test fun generatorReadsListenBrainzPeriodRecordings() = runBlocking<Unit> {
        val repo = repository { request ->
            assertThat(request.url.encodedPath).isEqualTo("/1/stats/user/listener/recordings")
            assertThat(request.url.queryParameter("range")).isEqualTo("quarter")
            assertThat(request.url.queryParameter("count")).isEqualTo("35")
            brainzResponse(request)
        }
        val tracks = repo.fetchBrainzTopTracks(account, "quarter", 35)
        assertThat(tracks.single().name).isEqualTo("Song")
        assertThat(tracks.single().playCount).isEqualTo(12)
    }

    @Test fun generatorFallsBackToDatedListensWhenRankingsAreNotReady() = runBlocking<Unit> {
        val old = now - 40 * 86_400
        val repo = repository { request ->
            if (request.url.pathSegments.last() == "recordings") 204 to ""
            else 200 to """{"payload":{"listens":[{"listened_at":$now,"track_metadata":{"track_name":"Recent","artist_name":"Artist"}},{"listened_at":$old,"track_metadata":{"track_name":"Old","artist_name":"Artist"}}]}}"""
        }
        assertThat(repo.fetchBrainzTopTracks(account, "month", 35).map { it.name }).containsExactly("Recent")
    }

}
