package com.lastwave.app.playback.auto

import android.support.v4.media.MediaBrowserCompat.MediaItem
import androidx.media.MediaBrowserServiceCompat
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class AndroidAutoBrowserTest {
    private val songs = listOf(mockk<MediaItem>())

    private fun result() = mockk<MediaBrowserServiceCompat.Result<List<MediaItem>>>(relaxed = true)

    @Test
    fun aListAskedForTwiceIsNeverAnsweredEmpty() = runTest(UnconfinedTestDispatcher()) {
        val browser = AndroidAutoBrowser(backgroundScope) {}
        val first = result()
        val second = result()
        browser.load("car|downloads|0", first) { CompletableDeferred<List<MediaItem>>().await() }
        browser.load("car|downloads|0", second) { songs }
        verify(exactly = 1) { first.sendResult(songs) }
        verify(exactly = 1) { second.sendResult(songs) }
        verify(exactly = 0) { first.sendResult(emptyList()) }
    }

    @Test
    fun aClosedListGetsNoLateAnswer() = runTest(UnconfinedTestDispatcher()) {
        val browser = AndroidAutoBrowser(backgroundScope) {}
        val closed = result()
        val loading = CompletableDeferred<List<MediaItem>>()
        browser.load("car|downloads|0", closed) { loading.await() }
        browser.unsubscribe("car|downloads|")
        loading.complete(songs)
        verify(exactly = 0) { closed.sendResult(any()) }
    }

    @Test
    fun aFailedListIsAnsweredEmptySoTheCarStopsWaiting() = runTest(UnconfinedTestDispatcher()) {
        val failed = result()
        AndroidAutoBrowser(backgroundScope) {}.load("car|home|0", failed) { error("no connection") }
        verify(exactly = 1) { failed.sendResult(emptyList()) }
    }
}
