package com.lastwave.app.ui.player

import android.content.Context
import org.junit.BeforeClass
import org.junit.AfterClass
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.MainShellActivity
import com.lastwave.app.R
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Focused screenshot test for the merged FullPlayer Queue header + unified glass surface. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class QueueHeaderScreenshotTest {
    companion object {
        // A fresh emulator opens the system battery dialog over the first activity.
        // Skip only this one-time prompt for the fixture, restoring its prior state.
        private val prefs get() = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("battery_optimization", Context.MODE_PRIVATE)
        private var previouslyAsked: Boolean? = null

        @JvmStatic @BeforeClass fun prepareFixture() {
            previouslyAsked = if (prefs.contains("asked")) prefs.getBoolean("asked", false) else null
            prefs.edit().putBoolean("asked", true).commit()
        }

        @JvmStatic @AfterClass fun restoreFixture() {
            val previous = previouslyAsked
            if (previous == null) prefs.edit().remove("asked").commit()
            else prefs.edit().putBoolean("asked", previous).commit()
        }
    }

    @get:Rule val compose = createAndroidComposeRule<MainShellActivity>()

    @Test fun captureBothThemes() {
        compose.waitForIdle()
        capture(ios = false, name = "queue_header_material_dark.png")
        capture(ios = true, name = "queue_header_ios_dark.png")
    }

    private fun capture(ios: Boolean, name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = context.getExternalFilesDir("queue-screenshots")!!.apply { mkdirs() }
        val cover = File(context.cacheDir, "queue-fixture-cover.png").also { file ->
            val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply {
                shader = LinearGradient(0f, 0f, 256f, 256f, 0xFF6A4A3A.toInt(), 0xFF202A38.toInt(), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, 256f, 256f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        // The regression occurred when a middle row was aligned to the top of the viewport.
        val tracks = List(15) { PlayableTrack("Earlier $it", "Artist") } + listOf(
            PlayableTrack("popipo00", "Akiba"),
            PlayableTrack("Black Opium", "Damn Whøre"),
            PlayableTrack("Fire in Your Eyes", "Didiace"),
            PlayableTrack("#Healingheart", "latex fruit"),
            PlayableTrack("Rise Up", "Mellowdy"),
            PlayableTrack("8888EACH DIVINITY", "Yabujin", isExplicit = true),
            PlayableTrack("Higher Intelligence", "Derek Carr"),
            PlayableTrack("every waking moment", "Dazegxd & Dirty Bird"),
            PlayableTrack("Asleep", "Open Ocean"),
        ) + List(12) { PlayableTrack("Later $it", "Artist") }
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 210_000L))
        compose.runOnUiThread {
            compose.activity.setContent {
                val playerViewModel: PlayerViewModel = hiltViewModel()
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(
                        LocalIosTheme provides ios,
                        LocalIsDarkTheme provides true,
                        LocalLiquidGlass provides true,
                        LocalPlayerViewModel provides playerViewModel,
                        LocalAddToPlaylist provides {},
                    ) {
                        FullPlayer(
                            state = MusicPlayerState(
                                current = tracks[15].copy(artworkUrl = "file://${cover.absolutePath}"),
                                queue = tracks,
                                currentIndex = 15,
                                sourceLabel = "Shuffle library",
                                durationMs = 210_000L,
                            ),
                            progressState = progress,
                            player = compose.activity.musicPlayer.get(),
                            lyricsState = LyricsUiState.Empty,
                            currentTab = FullPlayerTab.QUEUE,
                            onTabChange = {},
                            onRetryLyrics = {},
                            onCollapse = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // Save the frame even if a following geometry/semantics assertion fails.
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(output, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onAllNodesWithText("Up next").assertCountEquals(1)
        compose.onNodeWithContentDescription(context.getString(R.string.player_back_to_player)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.queue_save_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.player_playing_queue)).assertDoesNotExist()
        compose.onNodeWithText("popipo00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Earlier 14", substring = true).assertDoesNotExist()
    }
}
