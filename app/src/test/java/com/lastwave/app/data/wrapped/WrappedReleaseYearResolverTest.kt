package com.lastwave.app.data.wrapped

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.model.AlbumPageData
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicEntity
import com.lastwave.app.data.music.YouTubeMusicEntityKind
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.ITunesSong
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.playback.PlayableTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WrappedReleaseYearResolverTest {

    private fun testContext(dir: File): Context = mockk<Context>(relaxed = true).also {
        every { it.filesDir } returns dir
    }

    private fun noOpInnerTube(): InnerTubeMusicApi = mockk<InnerTubeMusicApi>().also { yt ->
        every { yt.peekCachedTrackByVideoId(any()) } returns null
        coEvery { yt.fetchWatchTrackMetadata(any()) } returns null
        coEvery { yt.searchSongs(any(), any(), any()) } returns emptyList()
        coEvery { yt.searchAlbums(any(), any()) } returns emptyList()
        coEvery { yt.fetchAlbumPage(any(), any(), any()) } returns null
    }

    @Test
    fun rejectsMalformedFuturePostListenAndNumericTitleYears() {
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("1985-04-12", 2026)).isEqualTo(1985)
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("1942", 2026)).isEqualTo(1942)
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("2025-11-01T00:00:00Z", 2026)).isEqualTo(2025)

        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("2027", 2026)).isNull()
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("2025", 2026, earliestListenedYear = 2024)).isNull()
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("0000", 2026)).isNull()
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("-1990", 2026)).isNull()
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("1800", 2026)).isNull()
        assertThat(WrappedReleaseYearResolver.parseValidatedReleaseYear("unknown date", 2026)).isNull()
    }

    @Test
    fun resolvesRecordingYearBeforeAlbumFallbackAndReusesPersistentCacheWithVersionIsolation() = runTest {
        val dir = Files.createTempDirectory("ry_cache_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()

        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        val mbidOrig = "11111111-1111-1111-1111-111111111111"
        val mbidLive = "22222222-2222-2222-2222-222222222222"

        // 1985 studio original remastered in 2024 retains 1985 recording original release date
        coEvery { lbClient.lookupMusicBrainzRecordingRelease(mbidOrig) } returns ListenBrainzClient.MusicBrainzRecordingRelease(
            recordingMbid = mbidOrig,
            title = "Running Up That Hill",
            firstReleaseDate = "1985-08-05",
            earliestNonCompilationDate = "1985",
        )
        // Live recording released in 2024 stays distinct from original in both resolution & cache
        coEvery { lbClient.lookupMusicBrainzRecordingRelease(mbidLive) } returns ListenBrainzClient.MusicBrainzRecordingRelease(
            recordingMbid = mbidLive,
            title = "Running Up That Hill (Live)",
            firstReleaseDate = "2024-06-01",
            earliestNonCompilationDate = "2024",
        )
        coEvery { lbClient.lookupListenBrainzRecordingMbid(any(), any(), any()) } returns null
        coEvery { lbClient.searchMusicBrainzRecordingRelease(any(), any()) } returns null

        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        // Compilation album from iTunes receives LOW confidence (excluded from calculation)
        coEvery { itunes.searchBestMatch("Dreams", "Fleetwood Mac", any(), any(), any()) } returns ITunesSong(
            trackId = 1L,
            trackName = "Dreams",
            artistName = "Fleetwood Mac",
            collectionName = "Greatest Hits (Deluxe Edition)",
            releaseDate = "2018-01-01T00:00:00Z",
        )

        val tracks = listOf(
            MusicAgeTrackInput("running up that hill|kate bush", "Running Up That Hill", "Kate Bush", "", mbidOrig, 10, 2_000_000L),
            MusicAgeTrackInput("running up that hill (live)|kate bush", "Running Up That Hill (Live)", "Kate Bush", "", mbidLive, 5, 1_000_000L),
            MusicAgeTrackInput("dreams|fleetwood mac", "Dreams", "Fleetwood Mac", "", null, 4, 800_000L),
        )

        val yt = noOpInnerTube()
        val resolver1 = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res1 = resolver1.resolveAll(2026, tracks, enrichmentBudgetMs = 5_000L, nowMs = 1_780_000_000_000L)

        val origMeta = res1.metadataByTrackKey.getValue("running up that hill|kate bush")
        assertThat(origMeta.releaseYear).isEqualTo(1985)
        assertThat(origMeta.confidence).isEqualTo(ReleaseYearConfidence.HIGH)
        assertThat(origMeta.provenance).isEqualTo(ReleaseYearProvenance.RECORDING_ORIGINAL)

        val liveMeta = res1.metadataByTrackKey.getValue("running up that hill (live)|kate bush")
        assertThat(liveMeta.releaseYear).isEqualTo(2024)
        assertThat(liveMeta.confidence).isEqualTo(ReleaseYearConfidence.HIGH)

        val compMeta = res1.metadataByTrackKey.getValue("dreams|fleetwood mac")
        assertThat(compMeta.releaseYear).isEqualTo(2018)
        assertThat(compMeta.confidence).isEqualTo(ReleaseYearConfidence.LOW)
        assertThat(compMeta.provenance).isEqualTo(ReleaseYearProvenance.ALBUM_FALLBACK)
        assertThat(compMeta.isEligibleForMusicAge).isFalse()

        // Cold resolver instance hits persistent JSON cache without repeating remote requests
        val resolver2 = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res2 = resolver2.resolveAll(2026, tracks, enrichmentBudgetMs = 5_000L, nowMs = 1_780_000_060_000L)
        assertThat(res2.cacheHits).isEqualTo(3)
        assertThat(res2.remoteResolutions).isEqualTo(0)
        coVerify(exactly = 1) { lbClient.lookupMusicBrainzRecordingRelease(mbidOrig) }
    }

    @Test
    fun preservesPartialTimeoutResultsSkipsTransientFailureCachingAndPropagatesCancellation() = runTest {
        val dir = Files.createTempDirectory("ry_timeout_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        val itunes = mockk<ITunesSearchClient>(relaxed = true)

        coEvery { lbClient.searchMusicBrainzRecordingRelease("Fast Song", "Artist A") } returns
            ListenBrainzClient.MusicBrainzRecordingRelease("mb-1", "Fast Song", "2019", null)
        coEvery { lbClient.searchMusicBrainzRecordingRelease("Slow Song", "Artist B") } coAnswers {
            delay(500L)
            ListenBrainzClient.MusicBrainzRecordingRelease("mb-2", "Slow Song", "2010", null)
        }
        coEvery { lbClient.searchMusicBrainzRecordingRelease("Offline Song", "Artist C") } returns
            ListenBrainzClient.MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)

        val tracks = listOf(
            MusicAgeTrackInput("fast song|artist a", "Fast Song", "Artist A", playCount = 10, totalDurationMs = 2_000_000L),
            MusicAgeTrackInput("slow song|artist b", "Slow Song", "Artist B", playCount = 1, totalDurationMs = 100_000L),
        )
        val resolver = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, noOpInnerTube()).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val partial = resolver.resolveAll(2026, tracks, enrichmentBudgetMs = 150L, nowMs = 1_780_000_000_000L)
        assertThat(partial.metadataByTrackKey["fast song|artist a"]?.releaseYear).isEqualTo(2019)
        assertThat(partial.metadataByTrackKey["slow song|artist b"]).isNull()

        // Transient failure must not be cached as UNRESOLVED
        val offlineTrack = listOf(MusicAgeTrackInput("offline song|artist c", "Offline Song", "Artist C", playCount = 2, totalDurationMs = 200_000L))
        val offlineRes = resolver.resolveAll(2026, offlineTrack, enrichmentBudgetMs = 2_000L, nowMs = 1_780_000_000_000L)
        assertThat(offlineRes.metadataByTrackKey["offline song|artist c"]).isNull()

        // CancellationException propagates cleanly
        coEvery { lbClient.lookupListenBrainzRecordingMbid("Cancelled Song", "Artist D", any()) } throws CancellationException("User cancelled")
        var caughtCancel = false
        try {
            resolver.resolveAll(
                2026,
                listOf(MusicAgeTrackInput("cancelled song|artist d", "Cancelled Song", "Artist D", playCount = 2, totalDurationMs = 200_000L)),
                enrichmentBudgetMs = 2_000L,
            )
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertThat(caughtCancel).isTrue()
    }

    @Test
    fun groupsTracksByYtMusicAlbumReusesSingleBrowseAndSeparatesSameTitleByDifferentArtists() = runTest {
        val dir = Files.createTempDirectory("yt_album_group_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        coEvery { lbClient.lookupListenBrainzRecordingMbid(any(), any(), any()) } returns null
        coEvery { lbClient.searchMusicBrainzRecordingRelease(any(), any()) } returns null
        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        coEvery { itunes.searchBestMatch(any(), any(), any(), any(), any()) } returns null

        val yt = noOpInnerTube()
        coEvery { yt.searchAlbums("After Hours The Weeknd", any()) } returns listOf(
            YouTubeMusicEntity(YouTubeMusicEntityKind.ALBUM, "After Hours", "The Weeknd", browseId = "MPRE_AH_WEEKND"),
        )
        coEvery { yt.fetchAlbumPage("MPRE_AH_WEEKND", any(), any()) } returns AlbumPageData(
            title = "After Hours",
            artist = "The Weeknd",
            browseId = "MPRE_AH_WEEKND",
            releaseYear = "2020",
            releaseType = "Album",
            tracks = listOf(
                PlayableTrack("Blinding Lights", "The Weeknd", "After Hours", videoId = "vid-bl"),
                PlayableTrack("Save Your Tears", "The Weeknd", "After Hours", videoId = "vid-syt"),
            ),
        )

        // Identical album title by a different artist must stay isolated and resolve its own release year.
        coEvery { yt.searchAlbums("After Hours Timeflies", any()) } returns listOf(
            YouTubeMusicEntity(YouTubeMusicEntityKind.ALBUM, "After Hours", "Timeflies", browseId = "MPRE_AH_TF"),
        )
        coEvery { yt.fetchAlbumPage("MPRE_AH_TF", any(), any()) } returns AlbumPageData(
            title = "After Hours",
            artist = "Timeflies",
            browseId = "MPRE_AH_TF",
            releaseYear = "2014",
            releaseType = "Album",
            tracks = listOf(PlayableTrack("All the Way", "Timeflies", "After Hours", videoId = "vid-tf")),
        )

        // Imported scrobble without videoId or album resolves official single via strict searchSongs + fetchAlbumPage.
        coEvery { yt.searchSongs("Espresso Sabrina Carpenter", any(), any()) } returns listOf(
            YouTubeMusicTrack(
                videoId = "vid-esp",
                title = "Espresso",
                artist = "Sabrina Carpenter",
                album = "Espresso",
                albumBrowseId = "MPRE_ESP_SINGLE",
            ),
        )
        coEvery { yt.fetchAlbumPage("MPRE_ESP_SINGLE", any(), any()) } returns AlbumPageData(
            title = "Espresso",
            artist = "Sabrina Carpenter",
            browseId = "MPRE_ESP_SINGLE",
            releaseYear = "2024",
            releaseType = "Single",
            tracks = listOf(PlayableTrack("Espresso", "Sabrina Carpenter", "Espresso", videoId = "vid-esp")),
        )

        val tracks = listOf(
            MusicAgeTrackInput("blinding lights|the weeknd", "Blinding Lights", "The Weeknd", "After Hours", playCount = 12, totalDurationMs = 2_400_000L),
            MusicAgeTrackInput("save your tears|the weeknd", "Save Your Tears", "The Weeknd", "After Hours", playCount = 10, totalDurationMs = 2_000_000L),
            MusicAgeTrackInput("all the way|timeflies", "All the Way", "Timeflies", "After Hours", playCount = 4, totalDurationMs = 800_000L),
            MusicAgeTrackInput("espresso|sabrina carpenter", "Espresso", "Sabrina Carpenter", "", playCount = 8, totalDurationMs = 1_500_000L),
        )

        val resolver1 = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res1 = resolver1.resolveAll(2026, tracks, enrichmentBudgetMs = 5_000L, nowMs = 1_780_000_000_000L)

        assertThat(res1.metadataByTrackKey["blinding lights|the weeknd"]?.releaseYear).isEqualTo(2020)
        assertThat(res1.metadataByTrackKey["blinding lights|the weeknd"]?.confidence).isEqualTo(ReleaseYearConfidence.MEDIUM)
        assertThat(res1.metadataByTrackKey["blinding lights|the weeknd"]?.source).isEqualTo(ReleaseYearSource.YTMUSIC_ALBUM)
        assertThat(res1.metadataByTrackKey["save your tears|the weeknd"]?.releaseYear).isEqualTo(2020)
        assertThat(res1.metadataByTrackKey["all the way|timeflies"]?.releaseYear).isEqualTo(2014)

        val singleMeta = res1.metadataByTrackKey.getValue("espresso|sabrina carpenter")
        assertThat(singleMeta.releaseYear).isEqualTo(2024)
        assertThat(singleMeta.source).isEqualTo(ReleaseYearSource.YTMUSIC_SINGLE)
        assertThat(singleMeta.confidence).isEqualTo(ReleaseYearConfidence.MEDIUM)
        assertThat(singleMeta.provenance).isEqualTo(ReleaseYearProvenance.TRACK_METADATA)

        assertThat(res1.uniqueAlbumsQueried).isEqualTo(3)
        assertThat(res1.albumMetadataReuseCount).isEqualTo(1)
        coVerify(exactly = 1) { yt.fetchAlbumPage("MPRE_AH_WEEKND", any(), any()) }

        // Cold instance reuses persistent cache with zero extra album fetches
        val resolver2 = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res2 = resolver2.resolveAll(2026, tracks, enrichmentBudgetMs = 5_000L, nowMs = 1_780_000_060_000L)
        assertThat(res2.cacheHits).isEqualTo(4)
        coVerify(exactly = 1) { yt.fetchAlbumPage("MPRE_AH_WEEKND", any(), any()) }
    }

    @Test
    fun routesYtMusicCompilationAndReissueAlbumsToMusicBrainzVerificationAndExcludesWhenUnverified() = runTest {
        val dir = Files.createTempDirectory("yt_comp_verify_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        coEvery { lbClient.lookupListenBrainzRecordingMbid(any(), any(), any()) } returns null
        coEvery { lbClient.searchMusicBrainzRecordingRelease("Dreams", "Fleetwood Mac") } returns
            ListenBrainzClient.MusicBrainzRecordingRelease("mb-dreams", "Dreams", "1977", "1977")
        coEvery { lbClient.searchMusicBrainzRecordingRelease("Silver Springs", "Fleetwood Mac") } returns null
        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        coEvery { itunes.searchBestMatch(any(), any(), any(), any(), any()) } returns null

        val yt = noOpInnerTube()
        coEvery { yt.searchAlbums("Greatest Hits 2018 Remaster Fleetwood Mac", any()) } returns listOf(
            YouTubeMusicEntity(
                YouTubeMusicEntityKind.ALBUM,
                "Greatest Hits (2018 Remaster)",
                "Fleetwood Mac",
                browseId = "MPRE_FM_GH",
            ),
        )
        coEvery { yt.fetchAlbumPage("MPRE_FM_GH", any(), any()) } returns AlbumPageData(
            title = "Greatest Hits (2018 Remaster)",
            artist = "Fleetwood Mac",
            browseId = "MPRE_FM_GH",
            releaseYear = "2018",
            releaseType = "Album",
            tracks = listOf(
                PlayableTrack("Dreams", "Fleetwood Mac", "Greatest Hits (2018 Remaster)"),
                PlayableTrack("Silver Springs", "Fleetwood Mac", "Greatest Hits (2018 Remaster)"),
            ),
        )

        val tracks = listOf(
            MusicAgeTrackInput("dreams|fleetwood mac", "Dreams", "Fleetwood Mac", "Greatest Hits 2018 Remaster", playCount = 10, totalDurationMs = 2_000_000L),
            MusicAgeTrackInput("silver springs|fleetwood mac", "Silver Springs", "Fleetwood Mac", "Greatest Hits 2018 Remaster", playCount = 8, totalDurationMs = 1_600_000L),
        )

        val resolver = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res = resolver.resolveAll(2026, tracks, enrichmentBudgetMs = 5_000L, nowMs = 1_780_000_000_000L)

        // Track verified by MusicBrainz keeps true original recording year 1977, never 2018 remaster year
        val dreams = res.metadataByTrackKey.getValue("dreams|fleetwood mac")
        assertThat(dreams.releaseYear).isEqualTo(1977)
        assertThat(dreams.source).isEqualTo(ReleaseYearSource.MUSICBRAINZ_SEARCH)
        assertThat(dreams.confidence).isEqualTo(ReleaseYearConfidence.MEDIUM)

        // Track unverified by MB/iTunes falls back only as LOW/ALBUM_FALLBACK so it is excluded from Music Age
        val silver = res.metadataByTrackKey.getValue("silver springs|fleetwood mac")
        assertThat(silver.releaseYear).isEqualTo(2018)
        assertThat(silver.confidence).isEqualTo(ReleaseYearConfidence.LOW)
        assertThat(silver.isEligibleForMusicAge).isFalse()

        coVerify(exactly = 1) { yt.fetchAlbumPage("MPRE_FM_GH", any(), any()) }
    }

    @Test
    fun nonStarvingBudgetPreservesYtMusicResultsEvenWhenMusicBrainzIsSlowAndRejectsTitleNumbers() = runTest {
        val dir = Files.createTempDirectory("yt_budget_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        coEvery { lbClient.lookupListenBrainzRecordingMbid(any(), any(), any()) } returns null
        coEvery { lbClient.searchMusicBrainzRecordingRelease("1999", "Prince") } coAnswers {
            delay(400L)
            null
        }
        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        coEvery { itunes.searchBestMatch(any(), any(), any(), any(), any()) } returns null

        val yt = noOpInnerTube()
        // Track with videoId resolves via /next -> fetchAlbumPage quickly
        coEvery { yt.fetchWatchTrackMetadata("vid-clocks") } returns YouTubeMusicTrack(
            videoId = "vid-clocks",
            title = "Clocks",
            artist = "Coldplay",
            album = "A Rush of Blood to the Head",
            albumBrowseId = "MPRE_AROBTTH",
        )
        coEvery { yt.fetchAlbumPage("MPRE_AROBTTH", any(), any()) } returns AlbumPageData(
            title = "A Rush of Blood to the Head",
            artist = "Coldplay",
            browseId = "MPRE_AROBTTH",
            releaseYear = "2002",
            releaseType = "Album",
            tracks = listOf(PlayableTrack("Clocks", "Coldplay", "A Rush of Blood to the Head", videoId = "vid-clocks")),
        )
        // Standard YouTube video result without album/MPRE* must never fabricate year from song title "1999"
        coEvery { yt.searchSongs("1999 Prince", any(), any()) } returns listOf(
            YouTubeMusicTrack("vid-1999-yt", "1999", "Prince", album = null, albumBrowseId = null),
        )

        val tracks = listOf(
            MusicAgeTrackInput("1999|prince", "1999", "Prince", playCount = 20, totalDurationMs = 4_000_000L),
            MusicAgeTrackInput("clocks|coldplay", "Clocks", "Coldplay", playCount = 5, totalDurationMs = 1_000_000L, videoId = "vid-clocks"),
        )

        val resolver = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res = resolver.resolveAll(2026, tracks, enrichmentBudgetMs = 200L, nowMs = 1_780_000_000_000L)

        assertThat(res.metadataByTrackKey["clocks|coldplay"]?.releaseYear).isEqualTo(2002)
        assertThat(res.metadataByTrackKey["clocks|coldplay"]?.source).isEqualTo(ReleaseYearSource.YTMUSIC_ALBUM)
        assertThat(res.metadataByTrackKey["1999|prince"]).isNull()
    }

    @Test
    fun slowSongLookupDoesNotBlockAFastSongsReleaseYear() = runTest {
        val dir = Files.createTempDirectory("yt_slow_song_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        coEvery { lbClient.lookupListenBrainzRecordingMbid(any(), any(), any()) } returns null
        coEvery { lbClient.searchMusicBrainzRecordingRelease(any(), any()) } returns null
        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        coEvery { itunes.searchBestMatch(any(), any(), any(), any(), any()) } returns null

        val yt = noOpInnerTube()
        coEvery { yt.searchAlbums("After Hours The Weeknd", any()) } returns listOf(
            YouTubeMusicEntity(YouTubeMusicEntityKind.ALBUM, "After Hours", "The Weeknd", browseId = "MPRE_AH_WEEKND"),
        )
        coEvery { yt.fetchAlbumPage("MPRE_AH_WEEKND", any(), any()) } returns AlbumPageData(
            title = "After Hours",
            artist = "The Weeknd",
            browseId = "MPRE_AH_WEEKND",
            releaseYear = "2020",
            releaseType = "Album",
            tracks = listOf(PlayableTrack("Blinding Lights", "The Weeknd", "After Hours", videoId = "vid-bl")),
        )
        // This song's lookup never answers within the budget.
        coEvery { yt.searchSongs("Slow Song Slow Artist", any(), any()) } coAnswers {
            delay(60_000L)
            emptyList()
        }

        val tracks = listOf(
            MusicAgeTrackInput("blinding lights|the weeknd", "Blinding Lights", "The Weeknd", "After Hours", playCount = 12, totalDurationMs = 2_400_000L),
            MusicAgeTrackInput("slow song|slow artist", "Slow Song", "Slow Artist", "", playCount = 6, totalDurationMs = 1_200_000L),
        )
        val resolver = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, yt).apply { workDispatcher = StandardTestDispatcher(testScheduler) }
        val res = resolver.resolveAll(2026, tracks, enrichmentBudgetMs = 2_000L, nowMs = 1_780_000_000_000L)

        assertThat(res.metadataByTrackKey["blinding lights|the weeknd"]?.releaseYear).isEqualTo(2020)
    }
    @Test
    fun resolveAllRunsMatchingOnWorkDispatcherNotCallerThread() = runTest {
        // Regression for LASTWAVE-ANDROID-3: matching must never run on the caller's (main) thread.
        val dir = Files.createTempDirectory("ry_dispatcher_test").toFile()
        val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
        coEvery { extraPrefs.current(any()) } returns ScrobblerAccount()
        val lbClient = mockk<ListenBrainzClient>(relaxed = true)
        val itunes = mockk<ITunesSearchClient>(relaxed = true)
        val workerThreadName = "wrapped-release-year-worker"
        val callingThreads = mutableListOf<String>()
        coEvery { lbClient.searchMusicBrainzRecordingRelease(any(), any()) } coAnswers {
            // Coroutine debug mode (on in tests) appends " @coroutine#N" to the thread name.
            synchronized(callingThreads) { callingThreads += Thread.currentThread().name.substringBefore(" @") }
            ListenBrainzClient.MusicBrainzRecordingRelease("mb-1", "Song", "2015", null)
        }
        val worker = Executors.newSingleThreadExecutor { r -> Thread(r, workerThreadName) }.asCoroutineDispatcher()
        try {
            val resolver = WrappedReleaseYearResolver(testContext(dir), lbClient, extraPrefs, itunes, noOpInnerTube())
                .apply { workDispatcher = worker }
            val callerThread = Thread.currentThread().name
            val result = resolver.resolveAll(
                2026,
                listOf(MusicAgeTrackInput("song|artist", "Song", "Artist", playCount = 5, totalDurationMs = 1_000_000L)),
                enrichmentBudgetMs = 5_000L,
                nowMs = 1_780_000_000_000L,
            )
            assertThat(result.metadataByTrackKey["song|artist"]?.releaseYear).isEqualTo(2015)
            assertThat(callingThreads).isNotEmpty()
            assertThat(callingThreads.toSet()).containsExactly(workerThreadName)
            assertThat(callerThread).isNotEqualTo(workerThreadName)
        } finally {
            worker.close()
        }
    }
}
