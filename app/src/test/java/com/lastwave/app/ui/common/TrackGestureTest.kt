package com.lastwave.app.ui.common

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import io.mockk.mockk
import io.mockk.verify
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TrackGestureTest {
    @Test fun doubleTapUsesCurrentRecordingExactlyOnceAndDoesNotStartPlayback() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        val player = mockk<MusicPlayer>(relaxUnitFun = true)
        val first = PlayableTrack("Live", "Band", videoId = "first")
        val second = first.copy(videoId = "second")
        val row = mutableStateOf<PlayableTrack?>(first)
        var singles = 0
        var holds = 0
        try {
            activity.setContent {
                val track = row.value
                CompositionLocalProvider(LocalMusicPlayer provides player) {
                    Box(Modifier.fillMaxSize().trackClicks(
                        track = track?.let { { it } },
                        onLongClick = { holds++ },
                        onClick = { singles++ },
                    ))
                }
            }
            fun waitMs(ms: Long) = main.idleFor(Duration.ofMillis(ms))
            waitMs(300)
            val view = activity.findViewById<View>(android.R.id.content)
            fun tap(duration: Long = 40) {
                val start = SystemClock.uptimeMillis()
                fun dispatch(action: Int) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, 100f, 100f, 0)
                    view.dispatchTouchEvent(event)
                    event.recycle()
                }
                dispatch(MotionEvent.ACTION_DOWN)
                waitMs(duration)
                dispatch(MotionEvent.ACTION_UP)
            }
            tap()
            waitMs(500)
            assertEquals(1, singles)
            row.value = second
            waitMs(100)
            tap()
            waitMs(80)
            tap()
            waitMs(500)
            verify(exactly = 1) { player.playNext(second) }
            assertEquals(1, singles)
            tap(750)
            waitMs(500)
            assertEquals(1, holds)
            row.value = null
            waitMs(100)
            tap()
            waitMs(80)
            tap()
            waitMs(500)
            assertEquals(3, singles)
            verify(exactly = 1) { player.playNext(any<PlayableTrack>()) }
        } finally {
            activity.setContentView(View(activity))
            controller.pause().stop().destroy()
        }
    }
}
