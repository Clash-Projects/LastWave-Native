package com.lastwave.app.ui.common

import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeLeft
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TrackGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun swipeFromLeftPlaysNextExactlyOnceAndLeavesReverseGestureAlone() {
        val player = mockk<MusicPlayer>(relaxUnitFun = true)
        val song = PlayableTrack("Song", "Artist")
        compose.setContent {
            CompositionLocalProvider(LocalMusicPlayer provides player) {
                Box(Modifier.fillMaxSize().testTag("song").swipeToQueue { song })
            }
        }
        val row = compose.onNodeWithTag("song")
        row.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        verify(exactly = 0) { player.playNext(any<PlayableTrack>()) }
        row.performTouchInput { swipeRight() }
        compose.waitForIdle()
        verify(exactly = 1) { player.playNext(song) }
        verify(exactly = 0) { player.queueAfterCurrent(any()) }
    }

    @Test fun doubleTapUsesCurrentRecordingExactlyOnceAndDoesNotStartPlayback() {
        val player = mockk<MusicPlayer>(relaxUnitFun = true)
        val first = PlayableTrack("Live", "Band", videoId = "first")
        val second = first.copy(videoId = "second")
        val row = mutableStateOf<PlayableTrack?>(first)
        var singles = 0
        var holds = 0
        compose.setContent {
            val track = row.value
            CompositionLocalProvider(LocalMusicPlayer provides player) {
                Box(Modifier.fillMaxSize().testTag("track").trackClicks(
                    track = track?.let { { it } },
                    onLongClick = { holds++ },
                    onClick = { singles++ },
                ))
            }
        }
        val target = compose.onNodeWithTag("track")
        fun settle() {
            compose.mainClock.advanceTimeBy(650L)
            compose.waitForIdle()
        }
        target.performTouchInput { click() }
        settle()
        assertEquals(1, singles)

        compose.runOnIdle { row.value = second }
        target.performTouchInput { doubleClick() }
        settle()
        verify(exactly = 1) { player.playNext(second) }
        assertEquals(1, singles)

        target.performTouchInput { longClick() }
        settle()
        assertEquals(1, holds)

        // A row in selection mode has no queue action.
        compose.runOnIdle { row.value = null }
        target.performTouchInput { doubleClick() }
        settle()
        assertEquals(3, singles)
        verify(exactly = 1) { player.playNext(any<PlayableTrack>()) }
    }
}
