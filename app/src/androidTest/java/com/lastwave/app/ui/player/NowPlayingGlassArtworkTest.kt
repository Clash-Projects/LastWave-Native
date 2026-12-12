package com.lastwave.app.ui.player

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.MainShellActivity
import com.lastwave.app.data.local.NowPlayingBackgroundStyle
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Checks actual FullPlayer pixels: a successful APK cannot prove glass samples artwork. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class NowPlayingGlassArtworkTest {
    @get:Rule val compose = createAndroidComposeRule<MainShellActivity>()

    @Test fun portraitControlsRetainArtworkColours() = verifyArtwork(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    @Test fun landscapeControlsRetainArtworkColours() = verifyArtwork(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)

    private fun verifyArtwork(orientation: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = context.getExternalFilesDir("player-glass-tests")!!.apply { mkdirs() }
        val covers = listOf(0xFFFF5030.toInt(), 0xFF20DFEF.toInt()).mapIndexed { index, colour ->
            File(context.cacheDir, "glass-cover-$index.png").also { file ->
                val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(colour)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
        val cover = mutableStateOf(0)
        val style = mutableStateOf(NowPlayingBackgroundStyle.FLUID)
        val beatSync = mutableStateOf(false)
        val fullBleed = mutableStateOf(false)
        val dark = mutableStateOf(true)
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 180_000))
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.requestedOrientation = orientation
            compose.activity.setContent {
                MaterialTheme(colorScheme = if (dark.value) darkColorScheme() else lightColorScheme()) {
                    CompositionLocalProvider(LocalLiquidGlass provides true, LocalIsDarkTheme provides dark.value) {
                        FullPlayer(
                            state = MusicPlayerState(
                                current = PlayableTrack("Glass cover ${cover.value}", "Local fixture", artworkUrl = "file://${covers[cover.value].absolutePath}"),
                                durationMs = 180_000,
                            ),
                            progressState = progress,
                            player = compose.activity.musicPlayer.get(),
                            lyricsState = LyricsUiState.Empty,
                            nowPlayingBackgroundStyle = style.value,
                            fluidBeatSyncEnabled = beatSync.value,
                            canvasFullBleedEnabled = fullBleed.value,
                            currentTab = FullPlayerTab.NOW_PLAYING,
                            onTabChange = {}, onRetryLyrics = {}, onCollapse = {},
                        )
                    }
                }
            }
        }
        val next = compose.onNodeWithContentDescription("Next")
        for ((background, beats) in listOf(
            NowPlayingBackgroundStyle.STATIC_BLUR to false,
            NowPlayingBackgroundStyle.FLUID to false,
            NowPlayingBackgroundStyle.FLUID to true,
        )) {
            for (hero in listOf(false, true)) {
                for (isDark in listOf(false, true)) {
                    val samples = mutableListOf<FloatArray>()
                    for (index in covers.indices) {
                        compose.runOnUiThread {
                            style.value = background
                            beatSync.value = beats
                            fullBleed.value = hero
                            dark.value = isDark
                            cover.value = index
                        }
                        // Coil loads on a real dispatcher; then advance both artwork and palette fades.
                        SystemClock.sleep(1_000)
                        compose.mainClock.advanceTimeBy(2_000)
                        val variant = "${orientation}-${background.name}-beat$beats-hero$hero-dark$isDark-cover$index"
                        val image = next.captureToImage()
                        samples += interiorColour(image)
                        File(output, "$variant.png").outputStream().use {
                            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        // Compare with the adjacent artwork, away from the rim and white skip glyph.
                        val screen = compose.onRoot().captureToImage().toPixelMap()
                        val bounds = next.getUnclippedBoundsInRoot()
                        val density = compose.density.density
                        val x = ((bounds.left.value + (bounds.right.value - bounds.left.value) * 0.19f) * density).toInt().coerceIn(0, screen.width - 1)
                        val y = ((bounds.top.value - 8f) * density).toInt().coerceIn(0, screen.height - 1)
                        val neighbour = screen[x, y]
                        val button = samples.last()
                        assertTrue("$variant glass must not add a black fill: ${button.toList()} vs $neighbour",
                            button.max() >= maxOf(neighbour.red, neighbour.green, neighbour.blue) * 0.70f)
                    }
                    val red = samples[0]
                    val cyan = samples[1]
                    assertTrue("$background / beat=$beats / hero=$hero / dark=$isDark must adopt red artwork: ${red.toList()}", red[0] > red[1] * 1.35f)
                    assertTrue("$background / beat=$beats / hero=$hero / dark=$isDark must adopt cyan artwork: ${cyan.toList()}", cyan[1] > cyan[0] * 1.35f)
                    assertTrue("Changing artwork must visibly recolour glass", red.indices.sumOf { abs(red[it] - cyan[it]).toDouble() } > 0.20)
                }
            }
        }
    }

    private fun interiorColour(image: ImageBitmap): FloatArray {
        val pixels = image.toPixelMap()
        val colour = FloatArray(3)
        var count = 0
        for (y in (image.height * 0.40f).toInt() until (image.height * 0.60f).toInt()) {
            for (x in (image.width * 0.16f).toInt() until (image.width * 0.23f).toInt()) {
                val pixel = pixels[x, y]
                colour[0] += pixel.red
                colour[1] += pixel.green
                colour[2] += pixel.blue
                count++
            }
        }
        return colour.map { it / count }.toFloatArray()
    }
}
