package com.lastwave.wear

import android.content.ComponentName
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lastwave.wear.playback.WearPlaybackService
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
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

    @Test fun standaloneMediaSessionPlaysLocalAudioWithoutPhone() {
        val app = compose.activity.application as WearApp
        val context = compose.activity
        app.repository.setPhoneConnected(false)
        app.repository.setOutputOnWatch(true)
        val audio = File(context.cacheDir, "wear-standalone-smoke.wav")
        writeSilentWav(audio)
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            future = MediaController.Builder(
                context,
                SessionToken(context, ComponentName(context, WearPlaybackService::class.java)),
            ).buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(audio)))
                controller.prepare()
                controller.play()
            }
            compose.waitUntil(10_000) {
                app.repository.activePlaybackState.value.isPlaying && app.repository.activePlaybackState.value.title.isBlank()
            }
            check(!app.repository.isPhoneConnected.value)
            check(app.repository.isOutputOnWatch.value)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                controller.pause()
                app.repository.setOutputOnWatch(false)
                // Media3 only lets the controller's own (main) thread release it.
                MediaController.releaseFuture(future)
            }
            audio.delete()
        }
    }

    @Test fun standaloneInvalidTrackSurfacesPlaybackErrorAndPlaylistsPersist() {
        val dataUri = com.lastwave.wear.sync.wearDataUri(WearableProtocol.PATH_SYNCED_PLAYLISTS)
        check(dataUri.scheme == "wear" && dataUri.host == null && dataUri.path == WearableProtocol.PATH_SYNCED_PLAYLISTS)

        val app = compose.activity.application as WearApp
        val context = compose.activity
        app.repository.updateSyncedPlaylists(
            listOf(WearPlaylistItem("persisted-1", "Offline Mix", trackCount = 1)),
        )
        app.repository.updatePlaylistTracks(
            "persisted-1",
            listOf(WearTrackItem("local:test-only", "Local Song", "Phone Artist")),
        )
        val reloaded = com.lastwave.wear.data.WearRepository(context)
        check(reloaded.syncedPlaylists.value.any { it.id == "persisted-1" && it.title == "Offline Mix" })
        check(reloaded.playlistTracks.value["persisted-1"]?.firstOrNull()?.id == "local:test-only")

        app.playbackController.playTracks(
            // No artist: with one it would look for the song online first.
            listOf(WearTrackItem("local:test-only", "Local Song", "")),
        )
        compose.waitUntil(10_000) {
            app.repository.playbackError.value?.contains("Local phone tracks", ignoreCase = true) == true
        }
        compose.runOnUiThread {
            app.playbackController.pause()
            app.repository.setPlaybackError(null)
            app.repository.setOutputOnWatch(false)
        }
    }

    private fun writeSilentWav(file: File) {
        val sampleRate = 22_050
        val dataSize = sampleRate * 2 * 8
        FileOutputStream(file).use { output ->
            fun int(value: Int) = output.write(byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()))
            fun short(value: Int) = output.write(byteArrayOf(value.toByte(), (value shr 8).toByte()))
            output.write("RIFF".toByteArray())
            int(36 + dataSize)
            output.write("WAVEfmt ".toByteArray())
            int(16)
            short(1)
            short(1)
            int(sampleRate)
            int(sampleRate * 2)
            short(2)
            short(16)
            output.write("data".toByteArray())
            int(dataSize)
            output.write(ByteArray(dataSize))
        }
    }
    @Test fun fakePhoneNavigationLyricsQueueAndRotaryDoNotCrash() {
        val app = compose.activity.application as WearApp
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        // Wear's first-boot overlay outlives sys.boot_completed and intercepts rotary/back input.
        check(device.wait(Until.gone(By.textStartsWith("Starting")), 90_000))
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("am start -W -n ${compose.activity.packageName}/${MainActivity::class.java.name}")
        check(device.wait(Until.hasObject(By.pkg(compose.activity.packageName)), 10_000))
        runBlocking { app.syncClient.setVisible(false) }
        val timestamp = System.currentTimeMillis()
        val cover = File(compose.activity.cacheDir, "wear-smoke-cover.png")
        android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888).also { bitmap ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            android.graphics.Canvas(bitmap).apply {
                drawColor(0xFFE0663A.toInt())
                drawCircle(230f, 120f, 110f, paint.apply { color = 0xFF6FB7C4.toInt() })
                drawCircle(90f, 250f, 80f, paint.apply { color = 0xFF3E2A78.toInt() })
            }
            FileOutputStream(cover).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.runOnUiThread {
            val phone = FakePhoneSender(app)
            phone.send(WearableProtocol.PATH_PLAYBACK_STATE, Json.encodeToString(WearPlaybackState(
                songId = "smoke-song", title = "Smoke song", artist = "LastWave test", artworkUrl = Uri.fromFile(cover).toString(),
                positionMs = 1000, durationMs = 30000, updatedAtEpochMs = timestamp)))
            phone.send(WearableProtocol.PATH_SYNCED_PLAYLISTS, Json.encodeToString(WearPlaylistsPayload(
                playlists = listOf(WearPlaylistItem("smoke-list", "Smoke playlist", trackCount = 1)))))
            // Tracks already present stop the playlist prefetch, whose send finds no phone on the
            // emulator and marks it disconnected, hiding the player controls.
            app.repository.updatePlaylistTracks("smoke-list", listOf(WearTrackItem("smoke-song", "Smoke song", "Test artist")))
            phone.send(WearableProtocol.PATH_QUEUE_STATE, Json.encodeToString(WearQueuePayload(
                tracks = listOf(WearTrackItem("smoke-song", "Smoke song", "Test artist")), currentIndex = 0)))
            phone.send(WearableProtocol.PATH_LYRICS_RESPONSE, Json.encodeToString(WearLyricsPayload(
                songId = "smoke-song", isSynced = true, totalLines = 3,
                lines = listOf(WearLyricLine(0, "Synced test line"), WearLyricLine(10000, "Next test line"), WearLyricLine(20000, "Last test line")))))
            app.repository.setPhoneConnected(true)
        }
        screenshot("wear-home")
        clickListItem("Now Playing")
        compose.onNodeWithText("Smoke song").assertExists()
        screenshot("wear-player")
        compose.onNodeWithContentDescription("Lyrics").performClick()
        compose.onNodeWithText("Synced test line").assertExists()
        screenshot("wear-lyrics")
        rotary()
        compose.runOnUiThread { app.repository.setPhoneConnected(false) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Retry connection"))
        compose.onNodeWithText("Retry connection").assertHasClickAction()
        screenshot("wear-lyrics-disconnected")
        compose.runOnUiThread { app.repository.setPhoneConnected(true) }
        back()
        compose.onNodeWithTag("now-playing").assertExists()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Playing on your phone").assertExists()
        screenshot("wear-more")
        clickListItem("Shuffle")
        // That command finds no phone on the emulator, which then counts as disconnected.
        back()
        compose.runOnUiThread { app.repository.setPhoneConnected(false) }
        compose.onNodeWithText("Play on this watch").assertHasClickAction()
        screenshot("wear-player-disconnected")
        compose.runOnUiThread { app.repository.setPhoneConnected(true) }
        back()
        clickListItem("Settings")
        compose.onNodeWithText("Crash reporting").assertHasClickAction()
        screenshot("wear-settings")
        clickListItem("App update")
        compose.runOnUiThread {
            app.updater.state.value = com.lastwave.wear.update.WearUpdateState(version = "9.0.0",
                asset = com.lastwave.wear.update.GitHubAsset("LastWave-wear-v9.0.0.apk", 9_405_629, "sha256:x", "https://github.com"))
        }
        compose.onNodeWithText("Download and install").assertHasClickAction()
        screenshot("wear-update")
        back()
        back()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Version 9.0.0 is out"))
        screenshot("wear-home-update")
        compose.runOnUiThread { app.updater.state.value = com.lastwave.wear.update.WearUpdateState() }
        clickListItem("Playlists")
        compose.onNodeWithText("Smoke playlist").assertExists()
        screenshot("wear-playlists")
        rotary()
        compose.runOnUiThread { app.repository.setPhoneConnected(false) }
        clickListItem("Smoke playlist")
        compose.onNodeWithText("Retry connection").assertHasClickAction()
        screenshot("wear-playlist-disconnected")
        back()
        back()
        compose.runOnUiThread { app.repository.setPhoneConnected(true) }
        clickListItem("Queue")
        compose.onNodeWithText("Smoke song").assertExists()
        screenshot("wear-queue")
        back()
        clickListItem("Now Playing")
        rotary()
        compose.onNodeWithTag("now-playing").assertExists()
    }

    private fun clickListItem(label: String) {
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
        val device = UiDevice.getInstance(instrumentation)
        check(device.wait(Until.hasObject(By.pkg(compose.activity.packageName)), 10_000))
        compose.waitForIdle()
        check(device.takeScreenshot(file))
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
