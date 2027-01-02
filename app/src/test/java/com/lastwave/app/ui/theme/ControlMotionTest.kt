package com.lastwave.app.ui.theme

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.lastwave.app.ui.settings.HapticFeedbackSetting
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.ui.player.SeekBar
import com.lastwave.app.playback.PlaybackProgressState
import kotlinx.coroutines.flow.MutableStateFlow
import com.lastwave.app.ui.player.playingRowColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.common.resistedPull
import com.lastwave.app.ui.player.PlayerProgressSlider
import com.lastwave.app.ui.settings.EqNativeSlider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ControlMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun settingsSwitchAndSteppedSliderKeepTheirActionsInBothPolicies() {
        val checked = mutableStateOf(false)
        val value = mutableStateOf(0f)
        val policy = mutableStateOf(RenderingPolicy.Normal)
        var commits = 0
        compose.setContent {
            CompositionLocalProvider(LocalIosTheme provides true, LocalRenderingPolicy provides policy.value) {
                Column {
                    ThemedSwitch(checked.value, { checked.value = it }, Modifier.testTag("switch"))
                    LiquidSlider(value.value, { value.value = it }, valueRange = -10f..10f,
                        steps = 3, onValueChangeFinished = { commits++ })
                }
            }
        }
        compose.onNodeWithTag("switch").performTouchInput { click() }.assertIsOn()
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(4.4f) }
        compose.runOnIdle {
            assertEquals(5f, value.value, 0f)
            policy.value = RenderingPolicy.Performance
        }
        compose.onNodeWithTag("switch").performClick().assertIsOff()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(-10f) }
        compose.runOnIdle {
            assertEquals(-10f, value.value, 0f)
            assertEquals(2, commits)
        }
    }

    @Test fun verticalEqualizerKeepsFrequencyLabelAndGainCommit() {
        val gain = mutableStateOf(0f)
        var commits = 0
        compose.setContent {
            EqNativeSlider(gainDb = gain.value, hz = 1000, enabled = true,
                onGainChange = { gain.value = it }, onChangeFinished = { commits++ })
        }
        compose.onNodeWithContentDescription("1000 hertz")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(-2.5f) }
        compose.runOnIdle {
            assertEquals(-2.5f, gain.value, 0.01f)
            assertEquals(1, commits)
        }
    }

    @Test fun playerDragCommitsOnceAndDisabledSeekIgnoresTouches() {
        val progress = mutableStateOf(0f)
        val enabled = mutableStateOf(true)
        var seeks = 0
        compose.setContent {
            PlayerProgressSlider(
                value = { progress.value }, onValueChange = { progress.value = it },
                onValueChangeFinished = { seeks++ }, enabled = enabled.value, valueRange = 0f..100f,
                interactionSource = remember { MutableInteractionSource() }, modifier = Modifier.fillMaxWidth(),
            )
        }
        val rail = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        rail.performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertTrue(progress.value > 75f)
            assertEquals(1, seeks)
            enabled.value = false
        }
        rail.performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(1, seeks) }
    }

    @Test fun shortListSpringsBackAndPerformanceModeDoesNotStretch() {
        val policy = mutableStateOf(RenderingPolicy.Normal)
        compose.setContent {
            CompositionLocalProvider(LocalRenderingPolicy provides policy.value) {
                LazyColumn(
                    modifier = Modifier.testTag("viewport").fillMaxWidth().height(240.dp).elasticEdges(),
                    overscrollEffect = null,
                ) { item { Text("First") } }
            }
        }
        val list = compose.onNodeWithTag("viewport")
        fun top() = compose.onNodeWithText("First").fetchSemanticsNode().boundsInRoot.top
        val resting = top()
        for (mode in RenderingPolicy.entries) {
            compose.runOnIdle { policy.value = mode }
            list.performTouchInput {
                down(Offset(center.x, height * 0.1f))
                moveBy(Offset(0f, height * 0.25f))
                moveBy(Offset(0f, height * 0.25f))
            }
            if (mode == RenderingPolicy.Normal) assertTrue(top() > resting) else assertEquals(resting, top(), 1f)
            list.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(1100)
            assertEquals(resting, top(), 1f)
        }
    }

    @Test fun endStopsAndResistanceStayBounded() {
        assertEquals(0f, sliderTravel(256f, 36f, -1f), 0f)
        assertEquals(220f, sliderTravel(256f, 36f, 1.01f), 0f)
        assertEquals(0f, sliderTravel(20f, 36f, 1f), 0f)
        assertEquals(-resistedPull(200f, 800f), resistedPull(-200f, 800f), 0f)
        assertTrue(resistedPull(800f, 800f) in 240f..280f)
        assertTrue(resistedPull(2000f, 800f) < 800f)
    }

    @Test fun newPlayerStylesCommitAccessibleProgressOnce() {
        val style = mutableStateOf(SeekbarStyle.MATERIAL_EXPRESSIVE)
        val ios = mutableStateOf(false)
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 120000L))
        val commits = mutableListOf<Long>()
        compose.setContent {
            CompositionLocalProvider(LocalIosTheme provides ios.value) {
                SeekBar(
                    progress, false, "sample", seekbarStyle = style.value,
                    fallbackDurationMs = progress.value.durationMs,
                    onSeek = { commits.add(it) },
                )
            }
        }
        for (theme in listOf(false, true)) {
            for (choice in listOf(SeekbarStyle.MATERIAL_EXPRESSIVE, SeekbarStyle.MINIMAL)) {
                compose.runOnIdle { style.value = choice; ios.value = theme; commits.clear() }
                val seek = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                seek.assertIsEnabled().performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
                compose.runOnIdle { assertEquals("iOS=$theme style=$choice", listOf(60000L), commits) }
            }
        }
    }

    @Test fun playingSongStaysVisibleEvenWhenContainerMatchesArtwork() {
        fun contrast(a: Color, b: Color) =
            (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
        for (surface in listOf(Color(0xFF344C59), Color.Black, Color(0xFF8CB56C), Color(0xFFFFF2D1))) {
            val current = playingRowColors(surface, surface.copy(alpha = 0.28f), surface, Color.White, surface)
            assertTrue(contrast(surface, current.fill) >= 1.47f)
            assertTrue(contrast(current.fill, current.ink) >= 4.49f)
        }
    }

    @Test fun lensStaysLiftedThroughCrossingAndSettlesAfterTravel() {
        assertEquals(0f, switchLift(0f, 0f, 0f), 0f)
        assertEquals(1f, switchLift(0f, 0f, 1f), 0f)
        assertEquals(1f, switchLift(0.8f, 0.4f, 0f), 0f)
        assertTrue(switchLift(1f, 0.7f, 0f) > 0.8f)
        assertEquals(0f, switchLift(1f, 1f, 0f), 0f)
        assertTrue(switchStretch(0.51f, 0.4f) > 0f)
        assertTrue(switchStretch(0.49f, 0.4f) > 0f)
        assertTrue(switchStretch(0.51f, 0.6f) < 0f)
        for (i in 0..100) {
            val p = i / 100f
            assertEquals(switchLift(p, p * 0.6f, 0.3f), switchLift(1f - p, 1f - p * 0.6f, 0.3f), 0.0001f)
        }
    }

    @Test fun reversingFromBeyondTheEndStopDoesNotStickInEitherDirection() {
        val checked = mutableStateOf(false)
        val layout = mutableStateOf(LayoutDirection.Ltr)
        val changes = mutableListOf<Boolean>()
        compose.setContent {
            CompositionLocalProvider(LocalIosTheme provides true, LocalLayoutDirection provides layout.value) {
                ThemedSwitch(checked.value, { changes.add(it); checked.value = it }, Modifier.testTag("switch"))
            }
        }
        val toggle = compose.onNodeWithTag("switch")
        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            compose.runOnIdle { layout.value = direction }
            val sign = if (direction == LayoutDirection.Ltr) 1f else -1f
            toggle.performTouchInput {
                down(center)
                moveBy(Offset(sign * 48.dp.toPx(), 0f))
                moveBy(Offset(-sign * 16.dp.toPx(), 0f))
                up()
            }.assertIsOff()
            compose.runOnIdle { assertTrue(changes.isEmpty()) }
        }
    }

    @Test fun delayedPreferenceWriteNeverReplaysATapOrCommitsACancelledDrag() {
        val stored = mutableStateOf(false)
        val changes = mutableListOf<Boolean>()
        compose.setContent {
            CompositionLocalProvider(LocalIosTheme provides true) {
                LazyColumn {
                    item { HapticFeedbackSetting(stored.value, { changes.add(it) }) }
                }
            }
        }
        val row = compose.onNode(isToggleable())
        compose.mainClock.autoAdvance = false
        try {
            row.performTouchInput { click(Offset(width - 42.dp.toPx(), center.y)) }
            compose.mainClock.advanceTimeBy(80)
            row.assertIsOn()
            row.performTouchInput { click(Offset(64.dp.toPx(), center.y)) }
            compose.mainClock.advanceTimeBy(80)
            row.assertIsOff()
            stored.value = true
            compose.mainClock.advanceTimeBy(32)
            row.assertIsOff()
            stored.value = false
            compose.mainClock.advanceTimeBy(100)
            row.performTouchInput {
                down(Offset(width - 64.dp.toPx(), center.y))
                moveBy(Offset(28.dp.toPx(), 0f))
                cancel()
            }
            compose.mainClock.advanceTimeBy(100)
            row.assertIsOff()
            row.performTouchInput {
                down(Offset(width - 64.dp.toPx(), center.y))
                moveBy(Offset(28.dp.toPx(), 0f))
                up()
            }
            compose.mainClock.advanceTimeBy(80)
            row.assertIsOn()
            assertEquals(listOf(true, false, true), changes)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
