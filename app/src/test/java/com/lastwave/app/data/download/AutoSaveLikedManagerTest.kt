package com.lastwave.app.data.download

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_MATCH_PLAYING
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.QualitySwitch
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSaveLikedManagerTest {

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var mainDispatcher: kotlinx.coroutines.test.TestDispatcher

    private val playerState = MutableStateFlow(MusicPlayerState())
    private val likedTrackKeys = MutableStateFlow<Set<String>>(emptySet())
    private val settingsFlow = MutableStateFlow(MiscSettings(autoSaveLikedOnPlay = false))

    private val musicPlayer = mockk<MusicPlayer>()
    private val trackLikeController = mockk<TrackLikeController>()
    private val trackDownloadManager = mockk<TrackDownloadManager>()
    private val settingsPreferences = mockk<SettingsPreferences>()

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        mainDispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)

        every { musicPlayer.stateWithoutProgress } returns playerState
        every { trackLikeController.likedTrackKeys } returns likedTrackKeys
        every { trackLikeController.isLiked(any(), any()) } answers {
            val track = firstArg<PlayableTrack>()
            val keys = secondArg<Set<String>>()
            likeKeyFor(track) in keys
        }
        every { settingsPreferences.settings } returns settingsFlow
        every { trackDownloadManager.isDownloading(any(), any()) } returns false
        coEvery { trackDownloadManager.isTrackDownloaded(any(), any()) } returns false
        every {
            trackDownloadManager.downloadTrack(
                title = any(),
                artist = any(),
                album = any(),
                artworkUrl = any(),
                year = any(),
                videoId = any(),
                durationMs = any(),
                qualityOverride = any(),
            )
        } just runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun disabledSetting_doesNotDownloadLikedPlayingTrack() = runTest(mainDispatcher) {
        val track = song(id = "vid1")
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = false)
        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS)

        createManager(backgroundScope).start()
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun enabledSetting_unlikedTrack_doesNotDownload() = runTest(mainDispatcher) {
        val track = song(id = "vid1")
        likedTrackKeys.value = emptySet()
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)
        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_MP3_320)

        createManager(backgroundScope).start()
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun enabledSetting_likedTrack_waitsSettleDelayThenDownloadsWithMetadata() = runTest(mainDispatcher) {
        val track = song(
            id = "dQw4w9WgXcQ",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            artworkUrl = "https://example.test/art.jpg",
            durationMs = null,
        )
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)
        playerState.value = playingState(
            track = track,
            qualityTier = LosslessMusicApi.QUALITY_HI_RES_96,
            durationMs = 243_000L,
        )

        createManager(backgroundScope).start()
        advanceTimeBy(SETTLE_DELAY_MS - 1L)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }

        advanceTimeBy(1L)
        runCurrent()

        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = "Midnight City",
                artist = "M83",
                album = "Hurry Up, We're Dreaming",
                artworkUrl = "https://example.test/art.jpg",
                year = null,
                videoId = "dQw4w9WgXcQ",
                durationMs = 243_000L,
                qualityOverride = LosslessMusicApi.QUALITY_HI_RES_96,
            )
        }
    }

    @Test
    fun explicitAutoSaveQualityOverride_winsOverPlayingQuality() = runTest(mainDispatcher) {
        val track = song(id = "overrideVid")
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(
            autoSaveLikedOnPlay = true,
            autoSaveLikedQuality = LosslessMusicApi.QUALITY_CD_LOSSLESS,
        )
        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_MAX_HI_RES)

        createManager(backgroundScope).start()
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                year = null,
                videoId = track.videoId,
                durationMs = track.durationMs,
                qualityOverride = LosslessMusicApi.QUALITY_CD_LOSSLESS,
            )
        }
    }

    @Test
    fun matchPlayingQualitySetting_tracksEachPlayingTier() {
        val tiers = listOf(
            LosslessMusicApi.QUALITY_YOUTUBE,
            LosslessMusicApi.QUALITY_DATA_SAVER,
            LosslessMusicApi.QUALITY_MP3_320,
            LosslessMusicApi.QUALITY_CD_LOSSLESS,
            LosslessMusicApi.QUALITY_HI_RES_96,
            LosslessMusicApi.QUALITY_MAX_HI_RES,
            LosslessMusicApi.QUALITY_DOLBY_ATMOS,
        )

        tiers.forEachIndexed { idx, expectedQuality ->
            val scheduler = TestCoroutineScheduler()
            val dispatcher = UnconfinedTestDispatcher(scheduler)
            Dispatchers.setMain(dispatcher)
            try {
                runTest(dispatcher) {
                    val track = song(id = "vidTier$idx", title = "Song $idx")
                    likedTrackKeys.value = setOf(likeKeyFor(track))
                    settingsFlow.value = MiscSettings(
                        autoSaveLikedOnPlay = true,
                        autoSaveLikedQuality = DOWNLOAD_QUALITY_MATCH_PLAYING,
                    )
                    playerState.value = playingState(track, currentIndex = idx, qualityTier = expectedQuality)

                    createManager(backgroundScope).start()
                    advanceTimeBy(SETTLE_DELAY_MS)
                    runCurrent()

                    verify(timeout = 2_000, exactly = 1) {
                        trackDownloadManager.downloadTrack(
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            artworkUrl = track.artworkUrl,
                            year = null,
                            videoId = track.videoId,
                            durationMs = track.durationMs,
                            qualityOverride = expectedQuality,
                        )
                    }
                }
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun quickSkipBeforeSettle_cancelsPreviousTrackDownload() = runTest(mainDispatcher) {
        val first = song(id = "quick1", title = "Quick Skip")
        val second = song(id = "settled2", title = "Settled Song")
        likedTrackKeys.value = setOf(likeKeyFor(first), likeKeyFor(second))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)

        createManager(backgroundScope).start()
        playerState.value = playingState(first, currentIndex = 0, qualityTier = LosslessMusicApi.QUALITY_YOUTUBE)
        advanceTimeBy(1_000L)
        runCurrent()

        playerState.value = playingState(second, currentIndex = 1, qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS)
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(
                title = first.title,
                artist = any(),
                album = any(),
                artworkUrl = any(),
                year = any(),
                videoId = any(),
                durationMs = any(),
                qualityOverride = any(),
            )
        }
        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = second.title,
                artist = second.artist,
                album = second.album,
                artworkUrl = second.artworkUrl,
                year = null,
                videoId = second.videoId,
                durationMs = second.durationMs,
                qualityOverride = LosslessMusicApi.QUALITY_CD_LOSSLESS,
            )
        }
    }

    @Test
    fun qualityUpgradeBeforeSettle_downloadsSettledUpgradedQualityOnce() = runTest(mainDispatcher) {
        val track = song(id = "upgradeVid")
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)

        createManager(backgroundScope).start()
        playerState.value = playingState(track, currentIndex = 0, qualityTier = LosslessMusicApi.QUALITY_YOUTUBE)
            .copy(qualitySwitch = QualitySwitch(upgrade = true, title = "Upgrading to Hi-Res"))
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }

        playerState.value = playingState(track, currentIndex = 0, qualityTier = LosslessMusicApi.QUALITY_MAX_HI_RES)
            .copy(qualitySwitch = null)
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                year = null,
                videoId = track.videoId,
                durationMs = track.durationMs,
                qualityOverride = LosslessMusicApi.QUALITY_MAX_HI_RES,
            )
        }
    }

    @Test
    fun alreadyDownloadingOrAlreadyDownloaded_skipsDownload() = runTest(mainDispatcher) {
        val downloadingTrack = song(id = "dlActive", title = "Active Download")
        val downloadedTrack = song(id = "dlDone", title = "Finished Download")
        likedTrackKeys.value = setOf(likeKeyFor(downloadingTrack), likeKeyFor(downloadedTrack))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)

        every { trackDownloadManager.isDownloading(downloadingTrack.title, downloadingTrack.artist) } returns true
        coEvery { trackDownloadManager.isTrackDownloaded(downloadedTrack.title, downloadedTrack.artist) } returns true

        createManager(backgroundScope).start()

        playerState.value = playingState(downloadingTrack, currentIndex = 0, qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS)
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        // The check runs on a real IO thread, and the next song cancels one that has not started.
        verify(timeout = 2_000, atLeast = 1) {
            trackDownloadManager.isDownloading(downloadingTrack.title, downloadingTrack.artist)
        }

        playerState.value = playingState(downloadedTrack, currentIndex = 1, qualityTier = LosslessMusicApi.QUALITY_CD_LOSSLESS)
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()
        awaitPendingSettled(backgroundScope)

        io.mockk.coVerify(timeout = 2_000, atLeast = 1) {
            trackDownloadManager.isTrackDownloaded(downloadedTrack.title, downloadedTrack.artist)
        }
        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun ineligibleTracks_areSkipped() {
        val ineligible = listOf(
            song(id = "pod1", title = "Episode 1", mediaType = MediaType.PODCAST_EPISODE),
            song(id = "pod2", title = "Episode 2", showId = "MPSPPL123"),
            song(id = "pod3", title = "Episode 3", artist = "Podcast"),
            song(id = "loc1", title = "Local File", playbackUrl = "/storage/emulated/0/Music/a.flac"),
            song(id = "loc2", title = "Content Uri", playbackUrl = "content://media/external/audio/1"),
            song(id = "loc3", title = "File Uri", playbackUrl = "file:///sdcard/Music/b.mp3"),
            song(id = "blank", title = "   "),
        )
        ineligible.forEach { track ->
            assertThat(AutoSaveLikedManager.isEligibleForAutoSave(track)).isFalse()
        }
    }

    @Test
    fun castingAndPendingQualityUpgrade_waitUntilLocalAndSettled() = runTest(mainDispatcher) {
        val track = song(id = "upgradePendingVid")
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)

        createManager(backgroundScope).start()

        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_YOUTUBE)
            .copy(isCasting = true)
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_YOUTUBE)
            .copy(isQualityUpgradePending = true)
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        verify(exactly = 0) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }

        playerState.value = playingState(track, qualityTier = LosslessMusicApi.QUALITY_MAX_HI_RES)
            .copy(isQualityUpgradePending = false)
        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                year = null,
                videoId = track.videoId,
                durationMs = track.durationMs,
                qualityOverride = LosslessMusicApi.QUALITY_MAX_HI_RES,
            )
        }
    }

    @Test
    fun pauseAndResumeInSameSession_doesNotDuplicateDownload() = runTest(mainDispatcher) {
        val track = song(id = "sessionVid")
        likedTrackKeys.value = setOf(likeKeyFor(track))
        settingsFlow.value = MiscSettings(autoSaveLikedOnPlay = true)
        playerState.value = playingState(track, currentIndex = 0, qualityTier = LosslessMusicApi.QUALITY_HI_RES_96)

        val manager = createManager(backgroundScope)
        manager.start()
        manager.start()

        advanceTimeBy(SETTLE_DELAY_MS)
        runCurrent()

        verify(timeout = 2_000, exactly = 1) {
            trackDownloadManager.downloadTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                year = null,
                videoId = track.videoId,
                durationMs = track.durationMs,
                qualityOverride = LosslessMusicApi.QUALITY_HI_RES_96,
            )
        }
        awaitPendingSettled(backgroundScope)

        playerState.value = playerState.value.copy(isPlaying = false)
        runCurrent()
        playerState.value = playerState.value.copy(isPlaying = true)
        advanceTimeBy(SETTLE_DELAY_MS * 2)
        runCurrent()

        verify(exactly = 1) {
            trackDownloadManager.downloadTrack(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    private fun createManager(scope: CoroutineScope) = AutoSaveLikedManager(
        musicPlayer = musicPlayer,
        trackLikeController = trackLikeController,
        trackDownloadManager = trackDownloadManager,
        settingsPreferences = settingsPreferences,
        applicationScope = scope,
        settleDelayMs = SETTLE_DELAY_MS,
    )

    private fun song(
        id: String = "video123456",
        title: String = "Test Song",
        artist: String = "Test Artist",
        album: String? = "Test Album",
        artworkUrl: String? = "https://example.test/cover.png",
        playbackUrl: String? = null,
        durationMs: Long? = 180_000L,
        mediaType: MediaType = MediaType.SONG,
        showId: String? = null,
    ) = PlayableTrack(
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        videoId = id,
        playbackUrl = playbackUrl,
        durationMs = durationMs,
        mediaType = mediaType,
        showId = showId,
    )

    private fun playingState(
        track: PlayableTrack,
        currentIndex: Int = 0,
        qualityTier: Int? = null,
        isPlaying: Boolean = true,
        isBuffering: Boolean = false,
        durationMs: Long = track.durationMs ?: 0L,
    ) = MusicPlayerState(
        current = track,
        currentIndex = currentIndex,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        durationMs = durationMs,
        playingQualityTier = qualityTier,
    )

    private fun likeKeyFor(track: PlayableTrack): String =
        "${track.artist.lowercase()}|${track.title.lowercase()}|${track.videoId.orEmpty()}"

    private fun awaitPendingSettled(scope: CoroutineScope, timeoutMs: Long = 2_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val activeChildren = scope.coroutineContext[Job]?.children?.count { it.isActive } ?: 0
            if (activeChildren <= 1) return
            Thread.yield()
        }
    }

    private companion object {
        const val SETTLE_DELAY_MS = AutoSaveLikedManager.DEFAULT_SETTLE_DELAY_MS
    }
}
