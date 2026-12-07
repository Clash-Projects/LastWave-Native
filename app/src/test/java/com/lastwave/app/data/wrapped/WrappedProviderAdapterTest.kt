package com.lastwave.app.data.wrapped

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmRateGuard
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.LibreFmClient
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response as OkResponse
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response as RetrofitResponse

class WrappedProviderAdapterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun lastFmPaginatorHandlesMultiplePagesExcludesNowPlayingAndIsolatesFailures() = runTest {
        val zone = ZoneId.of("UTC")
        val t1Sec = ZonedDateTime.of(2026, 4, 1, 12, 0, 0, 0, zone).toInstant().epochSecond
        val t2Sec = t1Sec - 300L
        val period = WrappedListeningPeriod.forYear(2026, zone, (t1Sec + 600L) * 1_000L)

        val api = mockk<LastFmApiService>()
        coEvery { api.get(match { it["page"] == "1" }) } returns RetrofitResponse.success(
            """
            {
              "recenttracks": {
                "@attr": { "page": "1", "totalPages": "2" },
                "track": [
                  { "name": "Live Now", "artist": { "#text": "Artist" }, "@attr": { "nowplaying": "true" } },
                  { "name": "Track One", "artist": { "#text": "Artist A" }, "album": { "#text": "Alb" }, "date": { "uts": "$t1Sec" } }
                ]
              }
            }
            """.trimIndent().toResponseBody("application/json".toMediaType()),
        )
        coEvery { api.get(match { it["page"] == "2" }) } returns RetrofitResponse.success(
            """
            {
              "recenttracks": {
                "@attr": { "page": "2", "totalPages": "2" },
                "track": [
                  { "name": "Track Two", "artist": { "#text": "Artist B" }, "album": { "#text": "Alb 2" }, "date": { "uts": "$t2Sec" } }
                ]
              }
            }
            """.trimIndent().toResponseBody("application/json".toMediaType()),
        )

        val adapters = buildAdapters(lastFmApi = api)
        val res = adapters.fetchLastFmHistory(
            period = period,
            session = SessionData(apiKey = "k", apiSecret = "s", sessionKey = "sk", username = "tester", isLoaded = true),
        )

        assertThat(res.coverage.completeness).isEqualTo(SourceCompleteness.COMPLETE)
        assertThat(res.events).hasSize(2)
        assertThat(res.events.map { it.title }).containsExactly("Track One", "Track Two")

        // Rate-limited / failing second page degrades gracefully to PARTIAL
        val flakyApi = mockk<LastFmApiService>()
        coEvery { flakyApi.get(match { it["page"] == "1" }) } returns RetrofitResponse.success(
            """
            {
              "recenttracks": {
                "@attr": { "page": "1", "totalPages": "3" },
                "track": [
                  { "name": "Track One", "artist": { "#text": "Artist A" }, "date": { "uts": "$t1Sec" } }
                ]
              }
            }
            """.trimIndent().toResponseBody("application/json".toMediaType()),
        )
        coEvery { flakyApi.get(match { it["page"] == "2" }) } returns RetrofitResponse.error(
            500,
            "{}".toResponseBody("application/json".toMediaType()),
        )

        val partialRes = buildAdapters(lastFmApi = flakyApi).fetchLastFmHistory(
            period = period,
            session = SessionData(apiKey = "k", apiSecret = "s", sessionKey = "sk", username = "tester", isLoaded = true),
        )
        assertThat(partialRes.coverage.completeness).isEqualTo(SourceCompleteness.PARTIAL)
        assertThat(partialRes.events).hasSize(1)
    }

    @Test
    fun listenBrainzHandlesPageBoundarySharedTimestampOverlapAndCachedFallback() = runTest {
        val zone = ZoneId.of("UTC")
        val boundarySec = ZonedDateTime.of(2026, 5, 10, 15, 0, 0, 0, zone).toInstant().epochSecond
        val period = WrappedListeningPeriod.forYear(2026, zone, (boundarySec + 600L) * 1_000L)

        val seenUrls = mutableListOf<String>()
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            seenUrls += req.url.toString()
            val maxTs = req.url.queryParameter("max_ts")?.toLongOrNull() ?: Long.MAX_VALUE
            val bodyJson = if (maxTs > boundarySec + 1L) {
                val items = (0 until 100).joinToString(",") { idx ->
                    val ts = if (idx == 99) boundarySec else boundarySec + (100 - idx)
                    """{"listened_at":$ts,"track_metadata":{"track_name":"Song A","artist_name":"Art A","additional_info":{"duration_ms":205000}}}"""
                }
                """{"payload":{"listens":[$items]}}"""
            } else {
                """
                {"payload":{"listens":[
                  {"listened_at":$boundarySec,"track_metadata":{"track_name":"Song A","artist_name":"Art A"}},
                  {"listened_at":$boundarySec,"track_metadata":{"track_name":"Song B","artist_name":"Art B"}}
                ]}}
                """.trimIndent()
            }
            OkResponse.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(bodyJson.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val dataStore = PreferenceDataStoreFactory.create { File(tempFolder.newFolder(), "prefs.preferences_pb") }
        val extraPrefs = ExtraScrobblerPreferences(dataStore)
        val lbClient = ListenBrainzClient(http, extraPrefs)
        val adapters = buildAdapters(listenBrainzClient = lbClient, extraPrefs = extraPrefs)

        val res = adapters.fetchListenBrainzHistory(
            period = period,
            account = ScrobblerAccount(credential = "tok", user = "lbuser"),
            cachedDbEvents = emptyList(),
        )

        assertThat(seenUrls.size).isEqualTo(2)
        assertThat(res.coverage.completeness).isEqualTo(SourceCompleteness.COMPLETE)
        // Both Song A and Song B at shared boundarySec preserved, boundary Song A duplicate collapsed
        assertThat(res.events.any { it.title == "Song B" }).isTrue()
        assertThat(res.events.count { it.listenedAtMillis == boundarySec * 1_000L }).isEqualTo(2)
        assertThat(res.events.all { it.measuredDurationMs == 0L }).isTrue() // Remote track duration is NOT measured local duration

        // Offline fallback with cached DB events returns CACHED instead of failing
        val offlineClient = ListenBrainzClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                OkResponse.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Down")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }.build(),
            extraPrefs,
        )
        val cachedEvent = RawWrappedEvent(
            source = WrappedSourceId.LISTENBRAINZ,
            sourceEventId = "lb-db-1",
            sourceAccount = "lbuser",
            title = "Cached Song",
            artist = "Artist",
            listenedAtMillis = period.startInclusiveMs + 5_000L,
            trackDurationMs = 190_000L,
        )
        val offlineRes = buildAdapters(listenBrainzClient = offlineClient, extraPrefs = extraPrefs)
            .fetchListenBrainzHistory(period, ScrobblerAccount("tok", "lbuser"), listOf(cachedEvent))

        assertThat(offlineRes.coverage.completeness).isEqualTo(SourceCompleteness.CACHED)
        assertThat(offlineRes.events).hasSize(1)
    }

    @Test
    fun libreFmUnavailableEndpointDegradesCleanlyAndDoesNotPropagateFailure() = runTest {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), ZonedDateTime.of(2026, 8, 1, 0, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli())
        val dataStore = PreferenceDataStoreFactory.create { File(tempFolder.newFolder(), "lf.preferences_pb") }
        val extraPrefs = ExtraScrobblerPreferences(dataStore)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            OkResponse.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(404)
                .message("Not Supported")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val lfClient = LibreFmClient(http, extraPrefs)
        val adapters = buildAdapters(libreFmClient = lfClient, extraPrefs = extraPrefs)

        val res = adapters.fetchLibreFmHistory(period, ScrobblerAccount("sk", "lfu"))
        assertThat(res.coverage.completeness).isEqualTo(SourceCompleteness.UNAVAILABLE)
        assertThat(res.events).isEmpty()
    }

    @Test(expected = CancellationException::class)
    fun lastFmAdapterPropagatesCancellationCleanly() = runTest {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        val api = mockk<LastFmApiService>()
        coEvery { api.get(any()) } throws CancellationException("cancelled")

        buildAdapters(lastFmApi = api).fetchLastFmHistory(
            period = period,
            session = SessionData(apiKey = "k", apiSecret = "s", sessionKey = "sk", username = "u", isLoaded = true),
        )
    }

    @Test
    fun repositoryReusesSnapshotCacheAndInvalidatesOnRevisionOrAccountChange() = runTest {
        val dir = tempFolder.newFolder("wrapped_cache")
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.filesDir } returns dir

        val zone = ZoneId.systemDefault()
        val ts = ZonedDateTime.of(WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR, 3, 15, 14, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val event1 = RawWrappedEvent(
            source = WrappedSourceId.LOCAL,
            sourceEventId = "ev-1",
            title = "Song One",
            artist = "Artist One",
            listenedAtMillis = ts,
            measuredDurationMs = 180_000L,
        )
        var currentRevision = "rev-1"
        var currentAccountSig = "lfm=alice|lb=|lf="

        val sourceAdapters = mockk<WrappedSourceAdapters>(relaxed = true)
        coEvery { sourceAdapters.loadConnectedAccounts() } answers {
            WrappedSourceAdapters.ConnectedAccountsSnapshot(
                lastFmSession = SessionData(username = if ("alice" in currentAccountSig) "alice" else "bob", apiKey = "k", apiSecret = "s", isLoaded = true),
                listenBrainzAccount = ScrobblerAccount(),
                libreFmAccount = ScrobblerAccount(),
            )
        }
        coEvery { sourceAdapters.loadLocalHistory(any()) } answers {
            WrappedLocalLoad(
                localEvents = listOf(event1),
                dbImportedListenBrainzEvents = emptyList(),
                knownTrackDurationsMs = emptyMap(),
                artworkByTrackKey = emptyMap(),
                videoIdByTrackKey = emptyMap(),
                revisionToken = currentRevision,
            )
        }
        coEvery { sourceAdapters.fetchLastFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LASTFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.COMPLETE),
        )
        coEvery { sourceAdapters.fetchListenBrainzHistory(any(), any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LISTENBRAINZ, emptyList(), WrappedSourceCoverage(WrappedSourceId.LISTENBRAINZ, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchLibreFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LIBREFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LIBREFM, SourceCompleteness.NOT_CONNECTED),
        )

        val genreAgg = mockk<WrappedGenreAggregator>(relaxed = true)
        coEvery { genreAgg.aggregateTopGenre(any(), any(), any(), any()) } returns WrappedGenreResult("Indie", 1, 1, 1.0)
        val artPrep = mockk<WrappedArtworkPreparer>(relaxed = true)
        coEvery { artPrep.enrichSnapshotVisuals(any()) } answers { firstArg() }

        val repo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep)

        // First load populates disk + memory cache with a snapshot-persisted Card 03 caption
        val snap1 = repo.loadOrBuild()
        assertThat(snap1.totalQualifyingPlays).isEqualTo(1)
        assertThat(WrappedListeningAggregator.TOP_SONG_CAPTIONS).contains(snap1.topSongCaption)
        coVerify(exactly = 1) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // Second load (and cold disk cache read) preserves exact persisted caption without re-fetching
        val snap2 = repo.loadOrBuild()
        assertThat(snap2.totalQualifyingPlays).isEqualTo(1)
        assertThat(snap2.topSongCaption).isEqualTo(snap1.topSongCaption)
        coVerify(exactly = 1) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // Cold instance reading disk cache still preserves caption identically
        val coldRepo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep)
        val coldSnap = coldRepo.loadOrBuild()
        assertThat(coldSnap.topSongCaption).isEqualTo(snap1.topSongCaption)
        coVerify(exactly = 1) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // Changing local data revision invalidates cache cleanly
        currentRevision = "rev-2"
        repo.loadOrBuild()
        coVerify(exactly = 2) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // Switching connected account invalidates cache so prior account data is never exposed
        currentAccountSig = "lfm=bob|lb=|lf="
        repo.loadOrBuild()
        coVerify(exactly = 3) { sourceAdapters.fetchLastFmHistory(any(), any()) }
    }

    @Test
    fun genreAggregatorFallsBackToArtistTagsWithMbidWhenTrackLookupMisses() = runTest {
        val genreResolver = mockk<com.lastwave.app.data.genre.GenreResolver>(relaxed = true)
        coEvery { genreResolver.resolve(any(), any()) } returns ""

        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        coEvery {
            lbClient.artistTagsBatch(any(), any(), any())
        } returns mapOf("mitraz" to listOf("indie pop", "indian pop"))

        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()

        val lastFmApi = mockk<LastFmApiService>(relaxed = true)
        val sessionPrefs = mockk<SessionPreferences>(relaxed = true)
        every { sessionPrefs.session } returns MutableStateFlow(SessionData(isLoaded = true))
        val iTunes = mockk<com.lastwave.app.data.network.ITunesSearchClient>(relaxed = true)

        val agg = WrappedGenreAggregator(genreResolver, lbClient, extraPrefs, lastFmApi, sessionPrefs, iTunes)
        val tracks = listOf(
            WrappedRankedTrack(1, "gulaab|mitraz", "Gulaab", "Mitraz, Anubhav", "", 12, 2_000_000L),
        )
        val result = agg.aggregateTopGenre(
            topTracks = tracks,
            totalQualifyingPlays = 12,
            artistMbidByKey = mapOf("mitraz" to "mbid-mitraz"),
        )
        assertThat(result.topGenre).isEqualTo("Indian Pop")
        assertThat(result.weightedEventCoverage).isWithin(0.01).of(1.0)
        coVerify {
            lbClient.artistTagsBatch(
                match { pairs -> pairs.any { it.first == "Mitraz" && it.second == "mbid-mitraz" } },
                any(),
                any(),
            )
        }
    }

    @Test
    fun cachedInsufficientMusicAgeSnapshotRefreshesWhenNewReleaseYearCacheBecomesAvailable() = runTest {
        val dir = tempFolder.newFolder("wrapped_age_refresh_test")
        val ctx = mockk<Context>(relaxed = true).also {
            every { it.filesDir } returns dir
        }
        val zone = ZoneId.systemDefault()
        val baseTs = ZonedDateTime.of(WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR, 3, 15, 12, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val accounts = WrappedSourceAdapters.ConnectedAccountsSnapshot(
            lastFmSession = SessionData(),
            listenBrainzAccount = ScrobblerAccount(),
            libreFmAccount = ScrobblerAccount(),
        )
        val localEvents = (1..20).flatMap { idx ->
            (0..2).map { rep ->
                RawWrappedEvent(
                    source = WrappedSourceId.LOCAL,
                    sourceEventId = "ev-$idx-$rep",
                    title = "Song $idx",
                    artist = "Artist $idx",
                    album = "Album $idx",
                    listenedAtMillis = baseTs + ((idx * 3 + rep) * 240_000L),
                    measuredDurationMs = 200_000L,
                )
            }
        }
        val sourceAdapters = mockk<WrappedSourceAdapters>(relaxed = true)
        coEvery { sourceAdapters.loadConnectedAccounts() } returns accounts
        coEvery { sourceAdapters.loadLocalHistory(any()) } returns WrappedLocalLoad(
            localEvents = localEvents,
            dbImportedListenBrainzEvents = emptyList(),
            knownTrackDurationsMs = emptyMap(),
            artworkByTrackKey = emptyMap(),
            videoIdByTrackKey = emptyMap(),
            revisionToken = "rev-1",
        )

        val genreAgg = mockk<WrappedGenreAggregator>(relaxed = true)
        coEvery { genreAgg.aggregateTopGenre(any(), any(), any(), any()) } returns WrappedGenreResult("Indie", 20, 20, 1.0)
        val artPrep = mockk<WrappedArtworkPreparer>(relaxed = true)
        coEvery { artPrep.enrichSnapshotVisuals(any()) } answers { firstArg() }

        var cacheRev = 0L
        var resolveAllCalls = 0
        val releaseYearResolver = mockk<WrappedReleaseYearResolver>(relaxed = true)
        coEvery { releaseYearResolver.currentCacheRevision() } answers { cacheRev }
        coEvery { releaseYearResolver.resolveAll(any(), any(), any(), any()) } answers {
            resolveAllCalls++
            val tracks = secondArg<List<MusicAgeTrackInput>>()
            val map = if (cacheRev == 0L) {
                emptyMap()
            } else {
                tracks.associate { t ->
                    t.canonicalTrackKey to WrappedTrackReleaseMetadata(
                        canonicalTrackKey = t.canonicalTrackKey,
                        releaseYear = 2005,
                        source = ReleaseYearSource.YTMUSIC_ALBUM,
                        provenance = ReleaseYearProvenance.RELEASE_GROUP_ORIGINAL,
                        confidence = ReleaseYearConfidence.MEDIUM,
                    )
                }
            }
            WrappedReleaseResolutionSummary(
                metadataByTrackKey = map,
                cacheHits = 0,
                remoteResolutions = map.size,
                enrichmentDurationMs = 10L,
                ytMusicResolutions = map.size,
                cacheRevision = cacheRev,
            )
        }

        val repo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep, releaseYearResolver)
        val snap1 = repo.loadOrBuild()
        assertThat(snap1.musicAgeResult).isInstanceOf(WrappedMusicAgeResult.InsufficientReleaseYearMetadata::class.java)
        assertThat(resolveAllCalls).isEqualTo(1)

        // With unchanged release-year cache revision, cached insufficient snapshot is reused cleanly
        val snap2 = repo.loadOrBuild()
        assertThat(snap2.musicAgeResult).isInstanceOf(WrappedMusicAgeResult.InsufficientReleaseYearMetadata::class.java)
        assertThat(resolveAllCalls).isEqualTo(1)

        // When release-year cache gains entries, repository invalidates stale insufficient snapshot and recomputes
        cacheRev = 1L
        val snap3 = repo.loadOrBuild()
        assertThat(snap3.musicAgeResult).isInstanceOf(WrappedMusicAgeResult.Available::class.java)
        assertThat(resolveAllCalls).isEqualTo(2)
    }

    private fun buildAdapters(
        history: List<ListeningHistoryEntity> = emptyList(),
        stats: List<SongPlayStatsEntity> = emptyList(),
        lastFmApi: LastFmApiService = mockk(relaxed = true),
        listenBrainzClient: ListenBrainzClient = mockk(relaxed = true),
        libreFmClient: LibreFmClient = mockk(relaxed = true),
        extraPrefs: ExtraScrobblerPreferences? = null,
    ): WrappedSourceAdapters {
        val resolvedExtraPrefs = extraPrefs ?: mockk<ExtraScrobblerPreferences>(relaxed = true).also {
            coEvery { it.current(any()) } returns ScrobblerAccount()
        }
        val historyDao = mockk<ListeningHistoryDao>(relaxed = true)
        coEvery { historyDao.getInRange(any(), any()) } returns history
        val statsDao = mockk<SongPlayStatsDao>(relaxed = true)
        coEvery { statsDao.getAll() } returns stats
        val sessionPrefs = mockk<SessionPreferences>(relaxed = true)
        val sessionFlow = MutableStateFlow(SessionData(isLoaded = true))
        every { sessionPrefs.session } returns sessionFlow
        return WrappedSourceAdapters(
            historyDao = historyDao,
            songPlayStatsDao = statsDao,
            sessionPreferences = sessionPrefs,
            lastFmApi = lastFmApi,
            rateGuard = LastFmRateGuard(),
            extraPrefs = resolvedExtraPrefs,
            listenBrainzClient = listenBrainzClient,
            libreFmClient = libreFmClient,
        )
    }
}
