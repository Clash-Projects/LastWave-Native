package com.lastwave.app.data.wrapped

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmRateGuard
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.aggregateLocalStats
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
    fun listenBrainzFetchAndSaveUseCanonicalImportIdentityAndPreserveRepeatsAcrossServers() = runTest {
        val zone = ZoneId.of("UTC")
        val firstSec = ZonedDateTime.of(2026, 5, 10, 15, 0, 0, 0, zone).toInstant().epochSecond
        val timestamps = listOf(firstSec * 1_000L, (firstSec - 60L) * 1_000L)
        val period = WrappedListeningPeriod.forYear(2026, zone, (firstSec + 600L) * 1_000L)
        val account = ScrobblerAccount("tok", "MiXeDUser", " HTTPS://BRAINZ.EXAMPLE/ ")
        val accounts = listOf(account, account.copy(server = "https://other-brainz.example/"))
        val canonicalAccounts = listOf("https://brainz.example|mixeduser", "https://other-brainz.example|mixeduser")
        val seenUrls = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            seenUrls += request.url.toString()
            OkResponse.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(
                    """
                    {"payload":{"listens":[
                      {"listened_at":$firstSec,"track_metadata":{"track_name":"Repeat Song","artist_name":"Artist"}},
                      {"listened_at":${firstSec - 60L},"track_metadata":{"track_name":"Repeat Song","artist_name":"Artist"}}
                    ]}}
                    """.trimIndent().toResponseBody("application/json".toMediaType()),
                )
                .build()
        }.build()
        val dataStore = PreferenceDataStoreFactory.create { File(tempFolder.newFolder(), "prefs.preferences_pb") }
        val extraPrefs = ExtraScrobblerPreferences(dataStore)
        val batches = mutableListOf<List<ListeningHistoryEntity>>()
        val dao = mockk<ListeningHistoryDao>(relaxed = true)
        coEvery { dao.insertNewListensTransaction(capture(batches)) } answers {
            firstArg<List<ListeningHistoryEntity>>().size
        }
        val adapters = buildAdapters(
            listenBrainzClient = ListenBrainzClient(http, extraPrefs),
            extraPrefs = extraPrefs,
            historyDao = dao,
        )
        val key = listeningTrackKey("Repeat Song", "Artist")
        val fetchedIds = mutableListOf<String>()
        for ((index, currentAccount) in accounts.withIndex()) {
            val sourceAccount = canonicalAccounts[index]
            val result = adapters.fetchListenBrainzHistory(period, currentAccount, emptyList())

            assertThat(result.coverage.completeness).isEqualTo(SourceCompleteness.COMPLETE)
            assertThat(result.events.map { it.sourceAccount }).containsExactly(sourceAccount, sourceAccount)
            assertThat(result.events.map { it.listenedAtMillis }).containsExactlyElementsIn(timestamps)
            assertThat(result.events.map { it.sourceEventId }).containsExactlyElementsIn(
                timestamps.map { "lb|$sourceAccount|$it|$key" },
            )
            fetchedIds += result.events.map { it.sourceEventId }
            assertThat(adapters.saveRemoteToLocal(period, result.events)).isEqualTo(2)
        }

        assertThat(seenUrls).containsExactlyElementsIn(accounts.indices.map { index ->
            "${canonicalAccounts[index].substringBefore('|')}/1/user/MiXeDUser/listens?count=1000&max_ts=${period.effectiveEndExclusiveEpochSec}"
        }).inOrder()
        assertThat(fetchedIds.distinct()).hasSize(4)
        assertThat(batches).hasSize(2)
        for ((index, rows) in batches.withIndex()) {
            val sourceAccount = canonicalAccounts[index]
            assertThat(rows.map { it.source }).containsExactly("listenbrainz", "listenbrainz")
            assertThat(rows.map { it.sourceAccount }).containsExactly(sourceAccount, sourceAccount)
            assertThat(rows.map { it.listenedAtMillis }).containsExactlyElementsIn(timestamps)
            assertThat(rows.map { it.trackKey }).containsExactly(key, key)
            // Recent-track and export imports use this exact persisted identity convention.
            assertThat(rows.map { it.eventId }).containsExactlyElementsIn(timestamps.map {
                listeningEventId("listenbrainz", sourceAccount, it, key)
            })
        }
        assertThat(batches.flatten().map { it.eventId }.distinct()).hasSize(4)
        coVerify(exactly = 2) { dao.insertNewListensTransaction(any()) }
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
        coEvery {
            genreAgg.aggregateTopGenre(any(), any(), any(), any(), any(), any())
        } returns WrappedGenreResult("Indie", 1, 1, 1.0, WrappedGenreMethod.UNIFIED_TRACKS, WrappedGenreScope.ANNUAL)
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

        // New local plays reuse a fresh build instead of rebuilding on every open
        currentRevision = "rev-2"
        repo.loadOrBuild()
        coVerify(exactly = 1) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // An explicit refresh still rebuilds
        repo.loadOrBuild(forceRefresh = true)
        coVerify(exactly = 2) { sourceAdapters.fetchLastFmHistory(any(), any()) }

        // Switching connected account invalidates cache so prior account data is never exposed
        currentAccountSig = "lfm=bob|lb=|lf="
        repo.loadOrBuild()
        coVerify(exactly = 3) { sourceAdapters.fetchLastFmHistory(any(), any()) }
    }

    @Test
    fun takeoutHistorySuppliesVideoIdsAndProvenanceWithoutLegacyPlayStats() = runTest {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        val title = "Ｆｕｌｌｗｉｄｔｈ Song"
        val artist = "Test Artist"
        val key = listeningTrackKey(title, artist)
        val takeout = ListeningHistoryEntity(
            eventId = "takeout-1", trackKey = key, title = title, artist = artist,
            listenedAtMillis = period.startInclusiveMs + 10_000L,
            source = "google_takeout", videoId = "aB_12-cD345",
        )
        val history = listOf(
            takeout.copy(eventId = "local-1", source = "local", videoId = " "),
            takeout,
            takeout.copy(eventId = "takeout-2", videoId = "Zz_98-xY765"),
            takeout.copy(eventId = "lastfm-1", source = "lastfm", videoId = null),
            takeout.copy(eventId = "librefm-1", source = "librefm", videoId = null),
            takeout.copy(eventId = "listenbrainz-1", source = "listenbrainz", videoId = null),
            takeout.copy(eventId = "other-1", source = "other_import", videoId = null),
        )
        val load = buildAdapters(history = history).loadLocalHistory(period)
        val events = (load.localEvents + load.dbImportedListenBrainzEvents).associateBy { it.sourceEventId }

        assertThat(events["takeout-1"]?.videoId).isEqualTo("aB_12-cD345")
        assertThat(events["takeout-2"]?.videoId).isEqualTo("Zz_98-xY765")
        assertThat(events["takeout-1"]?.source).isEqualTo(WrappedSourceId.LOCAL)
        assertThat(events["takeout-1"]?.sourceAccount).isEmpty()
        assertThat(events["takeout-1"]?.importProvenance).isEqualTo("room_google_takeout")
        assertThat(events["local-1"]?.videoId).isEqualTo("aB_12-cD345")
        assertThat(events["local-1"]?.importProvenance).isEqualTo("room_local")
        assertThat(events["other-1"]?.importProvenance).isEqualTo("room_local")
        assertThat(events["lastfm-1"]?.importProvenance).isEqualTo("room_lastfm")
        assertThat(events["librefm-1"]?.importProvenance).isEqualTo("room_librefm")
        assertThat(events["listenbrainz-1"]?.importProvenance).isEqualTo("room_listenbrainz")
        assertThat(load.videoIdByTrackKey[key]).isEqualTo("aB_12-cD345")
        val normalizedKey = WrappedIdentityResolver.resolve(title, artist).metadataTrackKey
        assertThat(load.videoIdByTrackKey[normalizedKey]).isEqualTo("aB_12-cD345")
    }

    @Test
    fun historyVideoIdTakesPriorityOverLegacyStatsVideoId() = runTest {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        val row = ListeningHistoryEntity(
            eventId = "takeout", trackKey = "song|artist", title = "Song", artist = "Artist",
            listenedAtMillis = period.startInclusiveMs + 10_000L,
            source = "google_takeout", videoId = "aB_12-cD345",
        )
        val stats = SongPlayStatsEntity(
            trackKey = row.trackKey, title = row.title, artist = row.artist, videoId = "Zz_98-xY765",
        )
        val load = buildAdapters(history = listOf(row), stats = listOf(stats)).loadLocalHistory(period)
        assertThat(load.localEvents.single().videoId).isEqualTo(row.videoId)
        assertThat(load.videoIdByTrackKey[row.trackKey]).isEqualTo(row.videoId)
    }

    @Test
    fun clearCacheDoesNotWaitForInFlightRebuildOrAllowItToRepublishStaleSnapshot() = runTest {
        val dir = tempFolder.newFolder("wrapped_clear_during_build")
        val ctx = mockk<Context>(relaxed = true).also { every { it.filesDir } returns dir }
        val ts = ZonedDateTime.of(WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR, 3, 15, 12, 0, 0, 0, ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val event = RawWrappedEvent(
            source = WrappedSourceId.LOCAL, sourceEventId = "before-import", title = "Existing Song",
            artist = "Artist", listenedAtMillis = ts, measuredDurationMs = 180_000L,
        )
        val currentEvents = MutableStateFlow(listOf(event))
        val pauseNextBuild = AtomicBoolean(false)
        val buildStarted = CompletableDeferred<Unit>()
        val resumeBuild = CompletableDeferred<Unit>()
        val sourceAdapters = mockk<WrappedSourceAdapters>(relaxed = true)
        coEvery { sourceAdapters.loadConnectedAccounts() } returns WrappedSourceAdapters.ConnectedAccountsSnapshot(
            lastFmSession = SessionData(), listenBrainzAccount = ScrobblerAccount(), libreFmAccount = ScrobblerAccount(),
        )
        coEvery { sourceAdapters.loadLocalHistory(any()) } coAnswers {
            val captured = currentEvents.value
            if (pauseNextBuild.compareAndSet(true, false)) {
                buildStarted.complete(Unit)
                resumeBuild.await()
            }
            WrappedLocalLoad(captured, emptyList(), emptyMap(), emptyMap(), emptyMap(), "rev-${captured.size}")
        }
        coEvery { sourceAdapters.fetchLastFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LASTFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchListenBrainzHistory(any(), any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LISTENBRAINZ, emptyList(), WrappedSourceCoverage(WrappedSourceId.LISTENBRAINZ, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchLibreFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LIBREFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LIBREFM, SourceCompleteness.NOT_CONNECTED),
        )
        val genre = mockk<WrappedGenreAggregator>(relaxed = true)
        coEvery { genre.aggregateTopGenre(any(), any(), any(), any(), any(), any()) } returns
            WrappedGenreResult("Indie", 1, 1, 1.0, WrappedGenreMethod.UNIFIED_TRACKS, WrappedGenreScope.ANNUAL)
        val artwork = mockk<WrappedArtworkPreparer>(relaxed = true)
        coEvery { artwork.enrichSnapshotVisuals(any()) } answers { firstArg() }
        val repo = WrappedRepository(ctx, sourceAdapters, genre, artwork)
        val cache = File(dir, "wrapped_snapshot_cache_v1.json")
        assertThat(repo.loadOrBuild().totalQualifyingPlays).isEqualTo(1)
        assertThat(cache.exists()).isTrue()

        pauseNextBuild.set(true)
        val rebuilding = async { repo.loadOrBuild(forceRefresh = true) }
        buildStarted.await()
        currentEvents.value = listOf(event, event.copy(
            sourceEventId = "takeout-import", title = "Imported Song", listenedAtMillis = ts + 300_000L,
            videoId = "aB_12-cD345", importProvenance = "room_google_takeout",
        ))
        try {
            // The timeout uses a real dispatcher: invalidation must finish while the build stays paused.
            withContext(Dispatchers.Default) { withTimeout(5_000L) { repo.clearCache() } }
            assertThat(cache.exists()).isFalse()
        } finally {
            resumeBuild.complete(Unit)
        }
        assertThat(rebuilding.await().totalQualifyingPlays).isEqualTo(1)
        assertThat(cache.exists()).isFalse()

        // The original instance must not reuse stale memory; a cold instance must see only fresh disk data.
        val fresh = repo.loadOrBuild()
        assertThat(fresh.totalQualifyingPlays).isEqualTo(2)
        assertThat(fresh.topTracks.single { it.title == "Imported Song" }.videoId).isEqualTo("aB_12-cD345")
        val cold = WrappedRepository(ctx, sourceAdapters, genre, artwork).loadOrBuild()
        assertThat(cold.totalQualifyingPlays).isEqualTo(2)
        coVerify(exactly = 3) { sourceAdapters.loadLocalHistory(any()) }
    }

    @Test
    fun genreAggregatorFallsBackToITunesArtistGenreWhenTrackLookupMisses() = runTest {
        val result = buildGenreAggregator(artistGenres = mapOf("Mitraz" to "Indian Pop")).aggregateTopGenre(
            topTracks = listOf(WrappedRankedTrack(1, "gulaab|mitraz", "Gulaab", "Mitraz, Anubhav", "", 12, 2_000_000L)),
            totalQualifyingPlays = 12,
        )
        assertThat(result.topGenre).isEqualTo("Indian Pop")
        assertThat(result.weightedEventCoverage).isWithin(0.01).of(1.0)
        assertThat(result.method).isEqualTo(WrappedGenreMethod.UNIFIED_TRACKS)
        assertThat(result.scope).isEqualTo(WrappedGenreScope.ANNUAL)
    }

    @Test
    fun genreAggregatorReusesCachedStatsAndFiltersNoiseAndNormalizesEquivalents() = runTest {
        // 1. Reuses cached GenreResolver track genres without hitting network clients
        val resolver = mockk<com.lastwave.app.data.genre.GenreResolver>()
        every { resolver.peekCached(any(), any()) } returns null
        every { resolver.peekCached("Song A", "Artist One") } returns "hip hop, seen live, 2024, Artist One, my favorite"
        every { resolver.peekCached("Song B", "Artist Two") } returns "rap, 90s"
        coEvery { resolver.resolve(any(), any()) } returns ""

        val genresRepo = mockk<com.lastwave.app.data.generate.GenresRepository>()
        coEvery { genresRepo.peekCachedGenreStats(any()) } returns null
        every { genresRepo.snapshotArtistGenres() } returns mapOf("artist three" to "hip-hop")
        coEvery { genresRepo.fetchGenreStats(any()) } returns emptyList()

        val agg = buildGenreAggregator(genreResolver = resolver, genresRepository = genresRepo)
        val tracks = listOf(
            WrappedRankedTrack(1, "song a|artist one", "Song A", "Artist One", "", 4, 800_000L),
            WrappedRankedTrack(2, "song b|artist two", "Song B", "Artist Two", "", 3, 600_000L),
            WrappedRankedTrack(3, "song c|artist three", "Song C", "Artist Three", "", 3, 600_000L),
        )
        val res = agg.aggregateTopGenre(
            topTracks = tracks,
            totalQualifyingPlays = 10,
            localContributionCount = 7,
            scrobblerContributionCount = 3,
        )
        assertThat(res.topGenre).isEqualTo("Hip-Hop")
        assertThat(res.method).isEqualTo(WrappedGenreMethod.UNIFIED_TRACKS)
        assertThat(res.isApproximate).isFalse()
        assertThat(res.sourcesUsed).contains("GENRE_RESOLVER_CACHE")
        assertThat(res.sourcesUsed).contains("STATISTICS_CACHE")
        assertThat(res.localContributionCount).isEqualTo(7)
        assertThat(res.scrobblerContributionCount).isEqualTo(3)
        // Tracks with their own cached genre skip the network; Song C only has a cached artist tag, so iTunes (via GenreResolver) is still tried first.
        coVerify(exactly = 0) { resolver.resolve("Song A", any()) }
        coVerify(exactly = 0) { resolver.resolve("Song B", any()) }
        coVerify(exactly = 1) { resolver.resolve("Song C", "Artist Three") }
    }

    @Test
    fun genreAggregatorHandlesLowCoverageTopArtistsAnnualAndAllTimeStatisticsAndUnavailable() = runTest {
        // Case A: Track coverage < 15% (1 play out of 100), falls back to approximate Top Artists weighting without failing
        val genresRepoApprox = mockk<com.lastwave.app.data.generate.GenresRepository>()
        coEvery { genresRepoApprox.peekCachedGenreStats(any()) } returns null
        every { genresRepoApprox.snapshotArtistGenres() } returns mapOf(
            "artist a" to "Synthwave",
            "artist b" to "Electronic",
        )
        coEvery { genresRepoApprox.fetchGenreStats(any()) } returns emptyList()

        val approxAgg = buildGenreAggregator(genresRepository = genresRepoApprox)
        val lowCovRes = approxAgg.aggregateTopGenre(
            topTracks = listOf(WrappedRankedTrack(1, "t1|other", "T1", "Other", "", 1, 180_000L)),
            totalQualifyingPlays = 100,
            topArtists = listOf(
                WrappedRankedArtist(1, "artist a", "Artist A", 40, 8_000_000L, 40.0),
                WrappedRankedArtist(2, "artist b", "Artist B", 30, 6_000_000L, 30.0),
            ),
        )
        assertThat(lowCovRes.topGenre).isEqualTo("Synthwave")
        assertThat(lowCovRes.method).isEqualTo(WrappedGenreMethod.TOP_TRACKS_AND_ARTISTS_APPROXIMATE)
        assertThat(lowCovRes.scope).isEqualTo(WrappedGenreScope.ANNUAL)
        assertThat(lowCovRes.isApproximate).isTrue()

        // Case B: No track/artist tags at all -> reuses annual Statistics ("12month")
        val annualStatsRepo = mockk<com.lastwave.app.data.generate.GenresRepository>()
        coEvery { annualStatsRepo.peekCachedGenreStats("12month") } returns listOf(
            com.lastwave.app.data.generate.GenreStat("90s", 10L, 1.0f),
            com.lastwave.app.data.generate.GenreStat("indie rock", 8L, 0.8f),
        )
        coEvery { annualStatsRepo.peekCachedGenreStats("overall") } returns null
        every { annualStatsRepo.snapshotArtistGenres() } returns emptyMap()
        coEvery { annualStatsRepo.fetchGenreStats(any()) } returns emptyList()

        val statsAgg = buildGenreAggregator(genresRepository = annualStatsRepo)
        val annualRes = statsAgg.aggregateTopGenre(
            topTracks = listOf(WrappedRankedTrack(1, "unknown|artist", "Unknown", "Artist", "", 5, 1_000_000L)),
            totalQualifyingPlays = 5,
        )
        assertThat(annualRes.topGenre).isEqualTo("Indie Rock")
        assertThat(annualRes.method).isEqualTo(WrappedGenreMethod.STATISTICS_ANNUAL)
        assertThat(annualRes.scope).isEqualTo(WrappedGenreScope.ANNUAL)
        assertThat(annualRes.isApproximate).isTrue()

        // Case C: Only all-time Statistics ("overall") available -> marked ALL_TIME approximate
        val overallStatsRepo = mockk<com.lastwave.app.data.generate.GenresRepository>()
        coEvery { overallStatsRepo.peekCachedGenreStats(any()) } returns null
        every { overallStatsRepo.snapshotArtistGenres() } returns emptyMap()
        coEvery { overallStatsRepo.fetchGenreStats("12month") } returns emptyList()
        coEvery { overallStatsRepo.fetchGenreStats("overall") } returns listOf(
            com.lastwave.app.data.generate.GenreStat("rnb", 50L, 1.0f),
        )
        val allTimeAgg = buildGenreAggregator(genresRepository = overallStatsRepo)
        val allTimeRes = allTimeAgg.aggregateTopGenre(
            topTracks = listOf(WrappedRankedTrack(1, "unknown|artist", "Unknown", "Artist", "", 5, 1_000_000L)),
            totalQualifyingPlays = 5,
        )
        assertThat(allTimeRes.topGenre).isEqualTo("R&B")
        assertThat(allTimeRes.method).isEqualTo(WrappedGenreMethod.STATISTICS_ALL_TIME)
        assertThat(allTimeRes.scope).isEqualTo(WrappedGenreScope.ALL_TIME)
        assertThat(allTimeRes.isApproximate).isTrue()

        // Case D: Zero credible tags anywhere -> UNAVAILABLE
        val emptyAgg = buildGenreAggregator()
        val unavailRes = emptyAgg.aggregateTopGenre(
            topTracks = listOf(WrappedRankedTrack(1, "unknown|artist", "Unknown", "Artist", "", 5, 1_000_000L)),
            totalQualifyingPlays = 5,
        )
        assertThat(unavailRes.topGenre).isNull()
        assertThat(unavailRes.method).isEqualTo(WrappedGenreMethod.UNAVAILABLE)
        assertThat(unavailRes.scope).isEqualTo(WrappedGenreScope.NONE)
    }

    private fun buildGenreAggregator(
        genreResolver: com.lastwave.app.data.genre.GenreResolver = mockk<com.lastwave.app.data.genre.GenreResolver>().also {
            every { it.peekCached(any(), any()) } returns null
            coEvery { it.resolve(any(), any()) } returns ""
        },
        artistGenres: Map<String, String> = emptyMap(),
        genresRepository: com.lastwave.app.data.generate.GenresRepository = mockk<com.lastwave.app.data.generate.GenresRepository>().also {
            coEvery { it.peekCachedGenreStats(any()) } returns null
            every { it.snapshotArtistGenres() } returns emptyMap()
            coEvery { it.fetchGenreStats(any()) } returns emptyList()
        },
    ): WrappedGenreAggregator {
        val iTunes = mockk<com.lastwave.app.data.network.ITunesSearchClient>(relaxed = true).also {
            coEvery { it.searchBestMatch(any(), any(), any(), any(), any()) } returns null
            coEvery { it.artistGenre(any()) } answers { artistGenres[firstArg<String>()] }
        }
        return WrappedGenreAggregator(
            genreResolver = genreResolver,
            iTunesSearchClient = iTunes,
            genresRepository = genresRepository,
        )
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
        coEvery { sourceAdapters.fetchLastFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LASTFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchListenBrainzHistory(any(), any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LISTENBRAINZ, emptyList(), WrappedSourceCoverage(WrappedSourceId.LISTENBRAINZ, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchLibreFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LIBREFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LIBREFM, SourceCompleteness.NOT_CONNECTED),
        )

        val genreAgg = mockk<WrappedGenreAggregator>(relaxed = true)
        coEvery {
            genreAgg.aggregateTopGenre(any(), any(), any(), any(), any(), any())
        } returns WrappedGenreResult("Indie", 20, 20, 1.0, WrappedGenreMethod.UNIFIED_TRACKS, WrappedGenreScope.ANNUAL)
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

        // Obsolete algorithmVersion = 1 cached snapshot on disk invalidates automatically on next load
        val obsolete = snap3.copy(algorithmVersion = 1)
        File(dir, "wrapped_snapshot_cache_v1.json").writeText(
            kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(WrappedSnapshot.serializer(), obsolete),
        )
        val coldRepo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep, releaseYearResolver)
        val refreshed = coldRepo.loadOrBuild()
        assertThat(refreshed.algorithmVersion).isEqualTo(WrappedSnapshot.CURRENT_ALGORITHM_VERSION)
        assertThat(resolveAllCalls).isEqualTo(3)
    }

    @Test
    fun wrappedRepositoryPreparesPersistsReplaysAndPropagatesCancellationForCharacterIdentity() = runTest {
        val dir = tempFolder.newFolder("wrapped_char_identity_test")
        val ctx = mockk<Context>(relaxed = true).also { every { it.filesDir } returns dir }
        val zone = ZoneId.systemDefault()
        val ts = ZonedDateTime.of(WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR, 5, 10, 23, 0, 0, 0, zone)
            .toInstant().toEpochMilli()

        val sourceAdapters = mockk<WrappedSourceAdapters>(relaxed = true)
        coEvery { sourceAdapters.loadConnectedAccounts() } returns WrappedSourceAdapters.ConnectedAccountsSnapshot(
            lastFmSession = SessionData(),
            listenBrainzAccount = ScrobblerAccount(),
            libreFmAccount = ScrobblerAccount(),
        )
        coEvery { sourceAdapters.loadLocalHistory(any()) } returns WrappedLocalLoad(
            localEvents = listOf(
                RawWrappedEvent(WrappedSourceId.LOCAL, "ev-1", title = "Song", artist = "Artist", listenedAtMillis = ts, measuredDurationMs = 180_000L),
            ),
            dbImportedListenBrainzEvents = emptyList(),
            knownTrackDurationsMs = emptyMap(),
            artworkByTrackKey = emptyMap(),
            videoIdByTrackKey = emptyMap(),
            revisionToken = "rev-char",
        )
        coEvery { sourceAdapters.fetchLastFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LASTFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchListenBrainzHistory(any(), any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LISTENBRAINZ, emptyList(), WrappedSourceCoverage(WrappedSourceId.LISTENBRAINZ, SourceCompleteness.NOT_CONNECTED),
        )
        coEvery { sourceAdapters.fetchLibreFmHistory(any(), any()) } returns WrappedProviderFetchResult(
            WrappedSourceId.LIBREFM, emptyList(), WrappedSourceCoverage(WrappedSourceId.LIBREFM, SourceCompleteness.NOT_CONNECTED),
        )

        val genreAgg = mockk<WrappedGenreAggregator>(relaxed = true)
        coEvery { genreAgg.aggregateTopGenre(any(), any(), any(), any(), any(), any()) } returns
            WrappedGenreResult("Indie Pop", 1, 1, 1.0, WrappedGenreMethod.UNIFIED_TRACKS, WrappedGenreScope.ANNUAL)
        val artPrep = mockk<WrappedArtworkPreparer>(relaxed = true)
        coEvery { artPrep.enrichSnapshotVisuals(any()) } answers { firstArg() }

        val fixtureChar = WrappedCharacterProfile(
            id = "amelie_test",
            name = "Amélie Poulain",
            category = CharacterCategory.INTERNATIONAL_CINEMA_TV,
            appearance = CharacterAppearance("Amélie", 2001, CharacterMediaType.MOVIE, 194),
            actor = CharacterActor("Audrey Tautou", 2407),
            age = CharacterAgeRange(22, 24, CharacterAgeConfidence.CANONICAL),
            personalityTags = listOf("observant", "romantic"),
            genreAffinities = mapOf("indie pop" to 1.0),
            artwork = CharacterArtwork(profilePaths = listOf("/test_amelie.jpg")),
        )
        val bundle = WrappedCatalogBundle(
            characters = ValidatedCatalogLoad(
                catalogVersion = 1,
                tmdbImageBaseUrl = "https://image.tmdb.org/t/p/",
                totalEntries = 1,
                validatedCharacters = listOf(fixtureChar),
                excludedMissingAgeCount = 0,
                rejectedEntryCount = 0,
            ),
            editorial = WrappedEditorialCatalogDocument(
                editorialVersion = 1,
                captions = listOf(
                    WrappedEditorialCaption(
                        id = "cap_amelie",
                        layer = WrappedCaptionLayer.CHARACTER,
                        text = "Extraordinary devotion to tiny details.",
                        characterIds = listOf("amelie_test"),
                        priority = 10,
                    ),
                ),
            ),
        )
        val catRepo = mockk<WrappedCharacterCatalogRepository>()
        coEvery { catRepo.loadBundle() } returns bundle

        val charArt = mockk<WrappedCharacterArtworkResolver>()
        coEvery { charArt.resolveAndWarm(any(), any(), any(), any()) } returns WrappedCharacterArtworkResult(
            selectedUrl = "https://image.tmdb.org/t/p/w780/test_amelie.jpg",
            sourceKind = "TMDB_PROFILE",
            cacheHit = false,
        )

        val repo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep, null, catRepo, charArt)
        val snap1 = repo.loadOrBuild()
        assertThat(snap1.characterMatch?.character?.id).isEqualTo("amelie_test")
        assertThat(snap1.characterMatch?.artwork?.selectedUrl).isEqualTo("https://image.tmdb.org/t/p/w780/test_amelie.jpg")
        assertThat(snap1.editorialResult?.captionId).isEqualTo("cap_amelie")
        val stats1 = snap1.toWrappedStats()
        assertThat(stats1.verdict.characterName).isEqualTo("Amélie Poulain")
        assertThat(stats1.verdict.artworkUrl).isEqualTo("https://image.tmdb.org/t/p/w780/test_amelie.jpg")

        // Cold instance replays exact persisted character identity & artwork without re-resolving
        val coldRepo = WrappedRepository(ctx, sourceAdapters, genreAgg, artPrep, null, catRepo, charArt)
        val replayed = coldRepo.loadOrBuild()
        assertThat(replayed.characterMatch).isEqualTo(snap1.characterMatch)
        assertThat(replayed.editorialResult).isEqualTo(snap1.editorialResult)
        coVerify(exactly = 1) { catRepo.loadBundle() }

        // CancellationException from catalog repository propagates cleanly
        coEvery { catRepo.loadBundle() } throws CancellationException("Cancelled prep")
        var caughtCancel = false
        try {
            repo.loadOrBuild(forceRefresh = true)
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertThat(caughtCancel).isTrue()
    }

    private fun buildAdapters(
        history: List<ListeningHistoryEntity> = emptyList(),
        stats: List<SongPlayStatsEntity> = emptyList(),
        lastFmApi: LastFmApiService = mockk(relaxed = true),
        listenBrainzClient: ListenBrainzClient = mockk(relaxed = true),
        libreFmClient: LibreFmClient = mockk(relaxed = true),
        extraPrefs: ExtraScrobblerPreferences? = null,
        historyDao: ListeningHistoryDao = mockk(relaxed = true),
    ): WrappedSourceAdapters {
        val resolvedExtraPrefs = extraPrefs ?: mockk<ExtraScrobblerPreferences>(relaxed = true).also {
            coEvery { it.current(any()) } returns ScrobblerAccount()
        }
        coEvery { historyDao.getInRange(any(), any()) } returns history
        val statsDao = mockk<SongPlayStatsDao>(relaxed = true)
        coEvery { statsDao.getAll() } returns stats
        val sessionPrefs = mockk<SessionPreferences>(relaxed = true)
        val sessionFlow = MutableStateFlow(SessionData(isLoaded = true))
        every { sessionPrefs.session } returns sessionFlow
        val localStats = mockk<LocalStatsRepository>()
        coEvery { localStats.loadListeningSummary() } returns aggregateLocalStats(stats, history).listeningSummary
        return WrappedSourceAdapters(
            historyDao = historyDao,
            songPlayStatsDao = statsDao,
            sessionPreferences = sessionPrefs,
            lastFmApi = lastFmApi,
            rateGuard = LastFmRateGuard(),
            extraPrefs = resolvedExtraPrefs,
            listenBrainzClient = listenBrainzClient,
            libreFmClient = libreFmClient,
            localStatsRepository = localStats,
        )
    }
}
