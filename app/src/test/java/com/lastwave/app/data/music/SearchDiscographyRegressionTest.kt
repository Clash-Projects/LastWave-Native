package com.lastwave.app.data.music

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.search.SearchRepository
import com.lastwave.app.data.search.SearchTab
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class SearchDiscographyRegressionTest {
    private val targetId = "L3EVF5y1saw"
    private val previewIds = (1..5).map { "preview$it" }
    private val moreEndpoint = """{"browseId":"FEmusic_artist_more_tracks","params":"artist-songs"}"""

    @Test
    fun artistSongsFollowTheCarouselHeaderTitleAndAllContinuationPages() = runBlocking {
        val requests = mutableListOf<JsonObject>()
        val api = api { _, body ->
            requests += body
            when {
                body.string("browseId") == "UCartist" -> artistOverview(
                    """"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Songs",
                        "navigationEndpoint":{"browseEndpoint":$moreEndpoint}}]}}}""",
                )
                body.string("browseId") == "FEmusic_artist_more_tracks" -> songShelf(previewIds, "songs-page-2")
                body.string("continuation") == "songs-page-2" -> json("""{"continuationContents":{"musicShelfContinuation":{
                    "contents":[${row(previewIds.last())},${row(targetId)}]}}}""")
                else -> error("Unexpected browse request: $body")
            }
        }

        val page = api.fetchArtistPage("UCartist", artistNameFallback = "Kaavish", includeFullDiscography = true)

        assertThat(page?.topSongs?.map { it.videoId }).containsExactlyElementsIn(previewIds + targetId).inOrder()
        assertThat(requests[1].string("params")).isEqualTo("artist-songs")
        assertThat(requests.last().string("continuation")).isEqualTo("songs-page-2")
    }

    @Test
    fun artistSongsStillFollowTheBottomEndpoint() = runBlocking {
        val api = api { _, body ->
            if (body.string("browseId") == "UCartist") {
                artistOverview(""""title":{"runs":[{"text":"Songs"}]},"bottomEndpoint":{"browseEndpoint":$moreEndpoint}""")
            } else {
                songShelf(previewIds + targetId)
            }
        }
        assertThat(api.fetchArtistPage("UCartist")?.topSongs?.map { it.videoId })
            .containsExactlyElementsIn(previewIds + targetId).inOrder()
    }

    @Test
    fun failedFullSongBrowseKeepsThePreview() = runBlocking {
        val api = api { _, body ->
            if (body.string("browseId") == "UCartist") {
                artistOverview(""""title":{"runs":[{"text":"Songs"}]},"bottomEndpoint":{"browseEndpoint":$moreEndpoint}""")
            } else {
                throw java.io.IOException("Full list unavailable")
            }
        }
        assertThat(api.fetchArtistPage("UCartist")?.topSongs?.map { it.videoId })
            .containsExactlyElementsIn(previewIds).inOrder()
    }

    @Test
    fun releaseChecksNeverExpandSongShelves() = runBlocking {
        val api = api { _, body ->
            assertThat(body.string("browseId")).isEqualTo("UCartist")
            artistOverview(""""title":{"runs":[{"text":"Songs"}]},"bottomEndpoint":{"browseEndpoint":$moreEndpoint}""")
        }
        assertThat(api.fetchArtistPage("UCartist", releasesOnly = true)?.topSongs?.map { it.videoId })
            .containsExactlyElementsIn(previewIds).inOrder()
    }

    @Test
    fun exactVideoIdLoadsTheRequestedSongInsteadOfTextSearchResults() = runBlocking {
        assertDirectSearch(targetId)
    }

    @Test
    fun musicWatchUrlLoadsTheRequestedSongInsteadOfTextSearchResults() = runBlocking {
        assertDirectSearch("https://music.youtube.com/watch?v=$targetId")
    }

    @Test
    fun titleCaseWordSkipsDirectMetadataLookup() = runBlocking {
        assertPlainWordSearch("Radioactive")
    }

    @Test
    fun lowercaseWordSkipsDirectMetadataLookup() = runBlocking {
        assertPlainWordSearch("radioactive")
    }

    @Test
    fun uppercaseWordSkipsDirectMetadataLookup() = runBlocking {
        assertPlainWordSearch("RADIOACTIVE")
    }

    @Test
    fun mixedCaseAlphabeticIdStillLoadsDirectly() = runBlocking {
        assertDirectSearch("aBcDeFgHiJk", videoId = "aBcDeFgHiJk")
    }

    @Test
    fun watchUrlWithPlainWordIdStillLoadsDirectly() = runBlocking {
        assertDirectSearch("https://music.youtube.com/watch?v=Radioactive", videoId = "Radioactive")
    }

    @Test
    fun directSearchCacheKeepsVideoIdsCaseSensitive() = runBlocking {
        val api = api { url, body ->
            when {
                url.contains("/player?") -> json("""{"videoDetails":{"title":"Song","author":"Artist"}}""")
                url.contains("/next?") -> json("{}")
                body.string("params") != null -> songShelf(listOf("unrelated01"))
                else -> json("{}")
            }
        }
        val repository = SearchRepository(api, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true))

        assertThat(repository.search(SearchTab.TRACKS, targetId).single().videoId).isEqualTo(targetId)
        assertThat(repository.search(SearchTab.TRACKS, targetId.lowercase()).single().videoId).isEqualTo(targetId.lowercase())
    }

    @Test
    fun unavailableDirectMetadataStillFallsBackToTextSearch() = runBlocking {
        val api = api { _, body ->
            if (body.string("params") != null) songShelf(listOf(targetId)) else json("{}")
        }
        coEvery { api.fetchSongDetails(any()) } returns null

        assertThat(api.searchTracks(targetId).map { it.videoId }).containsExactly(targetId).inOrder()
        coVerify(exactly = 1) { api.fetchSongDetails(targetId) }
    }

    @Test
    fun fetchSongDetailsCancellationStopsBeforeOembed() = runBlocking {
        val oembedCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val http = okhttp3.OkHttpClient.Builder().addInterceptor {
            oembedCalls.incrementAndGet()
            throw AssertionError("oEmbed must not be requested after cancellation")
        }.build()
        val api = spyk(InnerTubeMusicApi(
            http = http,
            innerTubeXExtractor = mockk(relaxed = true),
            ytAuth = mockk(relaxed = true),
            settingsPreferences = mockk(relaxed = true),
            appContext = mockk(relaxed = true),
        ))
        try {
            coEvery { api.getWebConfig() } returns InnerTubeMusicApi.WebConfig("test-key", "test-version", null)
            every { api.context("WEB_REMIX", "test-version", null) } returns json("{}")
            coEvery { api.post(
                url = any(), body = any(), clientName = any(), clientVersion = any(), userAgent = any(),
                authenticated = any(), origin = any(), referer = any(), visitorData = any(), maxAttempts = any(),
                callTimeoutMs = any(), authenticatedAccount = any(), checkAccountMatch = any(),
            ) } throws kotlinx.coroutines.CancellationException("cancelled")

            val thrown = runCatching { api.fetchSongDetails(targetId) }.exceptionOrNull()

            assertThat(thrown).isInstanceOf(kotlinx.coroutines.CancellationException::class.java)
            assertThat(oembedCalls.get()).isEqualTo(0)
        } finally {
            api.apiScope.cancel()
            api.innerTubeClient.dispatcher.executorService.shutdownNow()
            api.innerTubeClient.connectionPool.evictAll()
        }
    }

    private suspend fun assertPlainWordSearch(query: String) {
        val api = api { _, body ->
            if (body.string("params") != null) songShelf(listOf(targetId)) else json("{}")
        }
        coEvery { api.fetchSongDetails(any()) } returns null

        assertThat(api.searchTracks(query).map { it.videoId }).containsExactly(targetId).inOrder()
        coVerify(exactly = 0) { api.fetchSongDetails(any()) }
    }

    private suspend fun assertDirectSearch(query: String, videoId: String = targetId) {
        val api = api { url, body ->
            when {
                url.contains("/player?") -> {
                    assertThat(body.string("videoId")).isEqualTo(videoId)
                    json("""{"videoDetails":{"title":"Dekho","author":"Kaavish","lengthSeconds":"240"}}""")
                }
                url.contains("/next?") -> json("{}")
                body.string("params") != null -> songShelf(listOf("unrelated01"))
                else -> json("{}")
            }
        }
        val tracks = api.searchTracks(query)
        assertThat(tracks.map { it.videoId }).containsExactly(videoId)
        assertThat(tracks.single().title).isEqualTo("Dekho")
        assertThat(tracks.single().artist).isEqualTo("Kaavish")
        coVerify(exactly = 1) { api.fetchSongDetails(videoId) }
    }

    private fun artistOverview(headingAndEndpoint: String) = json("""{
        "header":{"musicImmersiveHeaderRenderer":{"title":{"runs":[{"text":"Kaavish"}]}}},
        "contents":[{"musicCarouselShelfRenderer":{$headingAndEndpoint,
            "contents":[${previewIds.joinToString(",", transform = ::row)}]}}]
    }""")

    private fun songShelf(ids: List<String>, continuation: String? = null): JsonObject {
        val next = continuation?.let {
            ""","continuations":[{"nextContinuationData":{"continuation":"$it"}}]"""
        }.orEmpty()
        return json("""{"musicShelfRenderer":{"title":{"runs":[{"text":"Songs"}]},
            "contents":[${ids.joinToString(",", transform = ::row)}]$next}}""")
    }

    private fun row(id: String) = """{"musicResponsiveListItemRenderer":{
        "playlistItemData":{"videoId":"$id"},
        "flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"${if (id == targetId) "Dekho" else id}"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Kaavish"}]}}}
        ]
    }}"""

    private fun api(respond: (String, JsonObject) -> JsonObject): InnerTubeMusicApi {
        val api = spyk(InnerTubeMusicApi(
            http = mockk(relaxed = true),
            innerTubeXExtractor = mockk(relaxed = true),
            ytAuth = mockk(relaxed = true),
            settingsPreferences = mockk(relaxed = true),
            appContext = mockk(relaxed = true),
        ))
        coEvery { api.getWebConfig() } returns InnerTubeMusicApi.WebConfig("test-key", "test-version", null)
        every { api.context("WEB_REMIX", "test-version", null) } returns json("{}")
        coEvery { api.post(
            url = any(), body = any(), clientName = any(), clientVersion = any(), userAgent = any(),
            authenticated = any(), origin = any(), referer = any(), visitorData = any(), maxAttempts = any(),
            callTimeoutMs = any(), authenticatedAccount = any(), checkAccountMatch = any(),
        ) } answers { respond(firstArg(), secondArg()) }
        return api
    }

    private fun json(value: String): JsonObject = Json.parseToJsonElement(value).jsonObject
}
