package com.lastwave.app.ui.common

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BackDispatchGateCompositionTest {
    @Test
    fun backClosesPlayerBeforeReachingTheSameBackgroundScreen() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val playerOpen = mutableStateOf(false)
        val backEvents = mutableListOf<String>()
        var screenState: Any? = null
        val mainLooper = shadowOf(Looper.getMainLooper())

        try {
            activity.setContent {
                BackHandler(enabled = playerOpen.value) {
                    backEvents += "player"
                    playerOpen.value = false
                }
                BackDispatchGate(suppressed = playerOpen.value) {
                    val state = remember { Any() }
                    SideEffect { screenState = state }
                    BackHandler { backEvents += "background" }
                }
            }
            mainLooper.idleFor(Duration.ofMillis(200))
            val originalState = checkNotNull(screenState)
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(listOf("background"), backEvents)

            playerOpen.value = true
            mainLooper.idleFor(Duration.ofMillis(200))
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(listOf("background", "player"), backEvents)

            mainLooper.idleFor(Duration.ofMillis(200))
            assertSame(originalState, screenState)
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(listOf("background", "player", "background"), backEvents)
        } finally {
            activity.setContentView(View(activity))
            controller.pause().stop().destroy()
            mainLooper.idleFor(Duration.ofMillis(200))
        }
    }

    @Test
    fun predictiveBackBehindTheGateYieldsToPlayerAndSurvivesTheToggle() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val suppressed = mutableStateOf(false)
        val playerEnabled = mutableStateOf(false)
        val backEvents = mutableListOf<String>()
        var screenState: Any? = null
        val mainLooper = shadowOf(Looper.getMainLooper())

        try {
            activity.setContent {
                BackHandler(enabled = playerEnabled.value) {
                    backEvents += "player"
                }
                BackDispatchGate(suppressed = suppressed.value) {
                    val state = remember { Any() }
                    SideEffect { screenState = state }
                    BackHandler { backEvents += "background-back" }
                    PredictiveBackHandler { events ->
                        events.collect {}
                        backEvents += "background-predictive"
                    }
                }
            }
            mainLooper.idleFor(Duration.ofMillis(200))
            val originalState = checkNotNull(screenState)

            // Background predictive handler owns Back while the gate is open.
            activity.onBackPressedDispatcher.onBackPressed()
            mainLooper.idleFor(Duration.ofMillis(200))
            assertEquals(listOf("background-predictive"), backEvents)

            // While suppressed, the background handlers are disconnected and the player wins.
            playerEnabled.value = true
            suppressed.value = true
            mainLooper.idleFor(Duration.ofMillis(200))
            activity.onBackPressedDispatcher.onBackPressed()
            mainLooper.idleFor(Duration.ofMillis(200))
            assertEquals(listOf("background-predictive", "player"), backEvents)

            // Restoring the gate re-registers the background handlers without resetting content.
            playerEnabled.value = false
            suppressed.value = false
            mainLooper.idleFor(Duration.ofMillis(200))
            assertSame(originalState, screenState)
            activity.onBackPressedDispatcher.onBackPressed()
            mainLooper.idleFor(Duration.ofMillis(200))
            assertEquals(
                listOf("background-predictive", "player", "background-predictive"),
                backEvents,
            )
        } finally {
            activity.setContentView(View(activity))
            controller.pause().stop().destroy()
            mainLooper.idleFor(Duration.ofMillis(200))
        }
    }
}
