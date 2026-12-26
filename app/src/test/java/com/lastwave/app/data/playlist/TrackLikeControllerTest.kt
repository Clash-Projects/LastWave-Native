package com.lastwave.app.data.playlist

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.playback.PlayableTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class TrackLikeControllerTest {
    private val download = PlayableTrack(
        title = "Crawling", artist = "Linkin Park", playbackUrl = "/music/crawling.opus",
    )
    private val liked = mockk<LikedSongsManager> {
        every { likedTrackKeys } returns MutableStateFlow(setOf("crawling|linkin park", "vid:abcdefghijk"))
        coEvery { setLiked(any(), any()) } answers { secondArg() }
    }
    private val offline = mockk<LocalOfflineRepository>(relaxed = true) {
        every { likedUrls } returns MutableStateFlow(emptySet())
        every { isLiked(any()) } returns false
    }

    private val downloads = mockk<DownloadedTrackDao>(relaxed = true) {
        coEvery { findByTitleAndArtist(any(), any()) } returns null
    }

    @Test
    fun downloadedCopyOfALikedSongShowsTheHeartAndCanBeUnliked() = runTest {
        val controller = TrackLikeController(liked, offline, mockk(relaxed = true), downloads, backgroundScope)
        val keys = liked.likedTrackKeys.value
        assertThat(controller.isLiked(download, keys)).isTrue()
        assertThat(controller.isLiked(download.copy(title = "Other", videoId = "abcdefghijk"), keys)).isTrue()
        assertThat(controller.isLiked(download.copy(title = "Other"), keys)).isFalse()

        assertThat(controller.toggle(download)).isFalse()
        coVerify { liked.setLiked(any(), false) }
    }

    @Test
    fun relikingADownloadedCopyRestoresItToLikedSongs() = runTest {
        val unliked = mockk<LikedSongsManager> {
            every { likedTrackKeys } returns MutableStateFlow(emptySet())
            coEvery { setLiked(any(), any()) } answers { secondArg() }
        }
        coEvery { downloads.findByTitleAndArtist("Crawling", "Linkin Park") } returns mockk<DownloadedTrackEntity>()
        val controller = TrackLikeController(unliked, offline, mockk(relaxed = true), downloads, backgroundScope)

        assertThat(controller.toggle(download)).isTrue()
        coVerify { unliked.setLiked(any(), true) }
    }

    @Test
    fun aQuickSecondTapUndoesTheFirstOne() = runTest {
        val keys = MutableStateFlow(emptySet<String>())
        val manager = mockk<LikedSongsManager> {
            every { likedTrackKeys } returns keys
            coEvery { setLiked(any(), any()) } answers {
                secondArg<Boolean>().also { keys.value = if (it) setOf("crawling|linkin park") else emptySet() }
            }
        }
        var fileLiked = false
        val files = mockk<LocalOfflineRepository> {
            every { likedUrls } returns MutableStateFlow(emptySet())
            every { isLiked(any()) } answers { fileLiked }
            coEvery { setLiked(any(), any()) } answers { fileLiked = secondArg() }
        }
        // The first tap is still looking the download up when the second one arrives.
        coEvery { downloads.findByTitleAndArtist(any(), any()) } coAnswers { delay(100); mockk<DownloadedTrackEntity>() }
        val controller = TrackLikeController(manager, files, mockk(relaxed = true), downloads, backgroundScope)

        val first = launch { controller.setLiked(download, true) }
        val second = launch { controller.toggle(download) }
        joinAll(first, second)

        assertThat(fileLiked).isFalse()
        assertThat(keys.value).isEmpty()
    }
}
