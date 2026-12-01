package com.lastwave.wear

import java.io.File
import androidx.test.uiautomator.UiDevice
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lastwave.core.sync.*
import com.lastwave.wear.sync.receiveWearPayload
import com.lastwave.wear.ui.MainActivity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WearSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun fakePhoneNavigationLyricsQueueAndRotaryDoNotCrash() {
        val app = compose.activity.application as WearApp
        runBlocking { app.syncClient.setVisible(false) }
        val timestamp = System.currentTimeMillis()
        compose.runOnUiThread {
            val phone = FakePhoneSender(app)
            phone.send(WearableProtocol.PATH_PLAYBACK_STATE, Json.encodeToString(WearPlaybackState(
                songId = "smoke-song", title = "Smoke song", artist = "LastWave test",
                positionMs = 1000, durationMs = 30000, updatedAtEpochMs = timestamp)))
            phone.send(WearableProtocol.PATH_SYNCED_PLAYLISTS, Json.encodeToString(WearPlaylistsPayload(
                playlists = listOf(WearPlaylistItem("smoke-list", "Smoke playlist", trackCount = 1)))))
            phone.send(WearableProtocol.PATH_QUEUE_STATE, Json.encodeToString(WearQueuePayload(
                tracks = listOf(WearTrackItem("smoke-song", "Smoke song", "Test artist")), currentIndex = 0)))
            phone.send(WearableProtocol.PATH_LYRICS_RESPONSE, Json.encodeToString(WearLyricsPayload(
                songId = "smoke-song", isSynced = true, totalLines = 3,
                lines = listOf(WearLyricLine(0, "Synced test line"), WearLyricLine(10000, "Next test line"), WearLyricLine(20000, "Last test line")))))
            app.repository.setPhoneConnected(true)
        }
        openHomeAction("Now Playing")
        compose.onNodeWithText("Smoke song").assertExists()
        screenshot("wear-player")
        compose.onNodeWithTag("now-playing-list").performScrollToNode(hasContentDescription("Lyrics"))
        compose.onNodeWithContentDescription("Lyrics").performClick()
        compose.onNodeWithText("Synced test line").assertExists()
        screenshot("wear-lyrics")
        rotary()
        back()
        back()
        openHomeAction("Playlists")
        compose.onNodeWithText("Smoke playlist").assertExists()
        rotary()
        back()
        openHomeAction("Queue")
        compose.onNodeWithText("Smoke song").assertExists()
        back()
        openHomeAction("Now Playing")
        rotary()
        compose.onNodeWithTag("now-playing-list").assertExists()
    }

    private fun openHomeAction(label: String) {
        // Lazy items outside the viewport have no node until their parent scrolls them into view.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
    }

    private fun back() {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png")
        check(UiDevice.getInstance(instrumentation).takeScreenshot(file))
    }

    private fun rotary() {
        val now = android.os.SystemClock.uptimeMillis()
        val properties = MotionEvent.PointerProperties().apply { id = 0 }
        val coordinates = MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, 64f) }
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1,
            arrayOf(properties), arrayOf(coordinates), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0)
        try {
            InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)
        } finally { event.recycle() }
        compose.waitForIdle()
    }

    private class FakePhoneSender(private val app: WearApp) {
        fun send(path: String, payload: String) = receiveWearPayload(app.repository, path, payload)
    }
}
