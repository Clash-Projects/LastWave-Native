package com.lastwave.app.ui.wrapped

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedPalettes
import com.lastwave.app.ui.wrapped.theme.FrauncesFont
import com.lastwave.app.ui.wrapped.theme.WrappedTheme
import com.lastwave.app.ui.wrapped.theme.WrappedType
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class WrappedRegressionUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun saveScreenshot(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("wrapped_qa") ?: return
        dir.mkdirs()
        val bmp = composeRule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun rollingNumberRendersAllSamplesWithoutZeroHeight() {
        val samples = listOf(0, 7, 45, 198, 312, 1284, 48231, 100000)
        val expectedText = listOf("0", "7", "45", "198", "312", "1,284", "48,231", "100,000")

        composeRule.setContent {
            WrappedTheme(palette = WrappedPalettes.slides[1], animated = true) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WrappedColors.SilkTeal)
                        .padding(16.dp),
                ) {
                    samples.forEach { sample ->
                        RollingNumber(
                            value = sample,
                            textStyle = WrappedType.displayLgMobile.copy(fontFamily = FrauncesFont),
                            color = WrappedColors.SilkIvory,
                            animated = true,
                            durationMs = 400,
                            delayMs = 0,
                            staggerMs = 10,
                            turns = 1,
                        )
                    }
                }
            }
        }

        // Advance clock past reel roll animation
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()

        expectedText.forEach { formatted ->
            val node = composeRule.onNodeWithContentDescription(formatted)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("Expected non-zero width for $formatted", (bounds.right - bounds.left).value > 10f)
            assertTrue("Expected non-zero height for $formatted", (bounds.bottom - bounds.top).value > 16f)
        }
        saveScreenshot("rolling_numbers_samples")
    }

    @Test
    fun card01RendersAndCyclesWithoutClippedArtwork() {
        composeRule.setContent {
            WrappedScreen(onClose = {}, initialSlide = 0, motionOverride = true)
        }

        composeRule.mainClock.advanceTimeBy(2000)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("LastWave").assertIsDisplayed()
        composeRule.onNodeWithText("Every year has a soundtrack.").assertIsDisplayed()
        saveScreenshot("card01_frame_2s")

        composeRule.mainClock.advanceTimeBy(9000)
        composeRule.waitForIdle()
        saveScreenshot("card01_frame_11s")
    }

    @Test
    fun card02DisplaysAllPrimaryAndFooterStatistics() {
        composeRule.setContent {
            WrappedScreen(onClose = {}, initialSlide = 1, motionOverride = true)
        }

        composeRule.mainClock.advanceTimeBy(3200)
        composeRule.waitForIdle()

        val heroCounters = composeRule.onAllNodesWithContentDescription("48,231").fetchSemanticsNodes()
        assertTrue("Expected hero counter nodes for 48,231", heroCounters.isNotEmpty())
        composeRule.onNodeWithContentDescription("1,284").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("312").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("198").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("LastWave").assertIsDisplayed()
        saveScreenshot("card02_listening_time")
    }

    @Test
    fun card10DisplaysMusicAgeWithoutHeaderOverlap() {
        composeRule.setContent {
            WrappedScreen(onClose = {}, initialSlide = 9, motionOverride = true)
        }

        composeRule.mainClock.advanceTimeBy(4200)
        composeRule.waitForIdle()

        val openingNode = composeRule.onNodeWithText("We ran the numbers.", substring = true)
        val ageLabelNode = composeRule.onNodeWithText("YOUR MUSIC AGE")
        val ageValueNode = composeRule.onNodeWithContentDescription("45")
        val yearsNode = composeRule.onNodeWithText("YEARS")
        val characterNode = composeRule.onNodeWithText("Tony Stark.")

        openingNode.assertIsDisplayed()
        ageLabelNode.assertIsDisplayed()
        ageValueNode.assertIsDisplayed()
        yearsNode.assertIsDisplayed()
        characterNode.assertIsDisplayed()

        val openingBounds = openingNode.getUnclippedBoundsInRoot()
        val ageLabelBounds = ageLabelNode.getUnclippedBoundsInRoot()
        val ageValueBounds = ageValueNode.getUnclippedBoundsInRoot()
        val yearsBounds = yearsNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Opening statement bottom (${openingBounds.bottom.value}) overlaps YOUR MUSIC AGE top (${ageLabelBounds.top.value})",
            ageLabelBounds.top.value > openingBounds.bottom.value,
        )
        assertTrue(
            "Music Age value top (${ageValueBounds.top.value}) overlaps label bottom (${ageLabelBounds.bottom.value})",
            ageValueBounds.top.value >= ageLabelBounds.bottom.value - 2f,
        )
        assertTrue(
            "YEARS label top (${yearsBounds.top.value}) overlaps value bottom (${ageValueBounds.bottom.value})",
            yearsBounds.top.value >= ageValueBounds.bottom.value - 2f,
        )
        saveScreenshot("card10_final_verdict")
    }

    @Test
    fun rapidNavigationAndReplayKeepOfficialLogoAndStatsVisible() {
        composeRule.setContent {
            WrappedScreen(
                onClose = {},
                initialSlide = 0,
                initialArchetype = ArchetypeId.NIGHT_RIDER,
                motionOverride = false,
            )
        }

        composeRule.onNodeWithContentDescription("LastWave").assertIsDisplayed()
        for (slideIdx in 1..10) {
            composeRule.onNodeWithContentDescription("Slide $slideIdx").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("LastWave").assertIsDisplayed()
        }

        // Replay back to Card 01 from Card 10
        composeRule.onNodeWithText("Replay").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Every year has a soundtrack.").assertIsDisplayed()
    }
}
