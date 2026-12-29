package com.lastwave.app.ui.common

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the OnBackPressedDispatcher LIFO inversion behind issue #1032 and
 * confirms that routing background callbacks through the suppressed owner
 * created by [createSuppressedBackDispatcherOwner] prevents background screens
 * from intercepting Back while the full-screen player is expanded.
 */
class BackDispatchGateTest {

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private fun recordingCallback(
        enabled: Boolean = true,
        events: MutableList<String>,
        label: String,
    ): OnBackPressedCallback = object : OnBackPressedCallback(enabled) {
        override fun handleOnBackPressed() {
            events += label
        }
    }

    @Test
    fun withoutGate_onStopThenOnStart_invertsActivityPlayerBelowNavEntry() {
        val activityOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val navEntryOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val dispatcher = OnBackPressedDispatcher()
        val events = mutableListOf<String>()

        // Nav entry registers before player expands.
        dispatcher.addCallback(navEntryOwner, recordingCallback(events = events, label = "nav"))
        dispatcher.addCallback(activityOwner, recordingCallback(events = events, label = "player"))

        // Before backgrounding, player wins (LIFO).
        dispatcher.onBackPressed()
        assertEquals(listOf("player"), events)
        events.clear()

        // Activity stops and restarts, dispatching ON_START before NavHost moves navEntry to ON_START.
        navEntryOwner.registry.currentState = Lifecycle.State.CREATED
        activityOwner.registry.currentState = Lifecycle.State.CREATED
        activityOwner.registry.currentState = Lifecycle.State.STARTED
        navEntryOwner.registry.currentState = Lifecycle.State.STARTED

        // LIFO order is now inverted: background nav entry steals the Back press.
        dispatcher.onBackPressed()
        assertEquals(listOf("nav"), events)
    }

    @Test
    fun withSuppressedOwner_onStopThenOnStart_keepsPlayerWinningBack() {
        val activityOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val navEntryOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val realDispatcher = OnBackPressedDispatcher()
        val suppressedOwner = createSuppressedBackDispatcherOwner(activityOwner.lifecycle)
        val events = mutableListOf<String>()

        // While player is open, background screens attach to the suppressed dispatcher.
        suppressedOwner.onBackPressedDispatcher.addCallback(
            navEntryOwner,
            recordingCallback(events = events, label = "nav"),
        )
        // Player attaches to the real window dispatcher.
        realDispatcher.addCallback(
            activityOwner,
            recordingCallback(events = events, label = "player"),
        )

        // Simulate background/resume lifecycle ordering inversion.
        navEntryOwner.registry.currentState = Lifecycle.State.CREATED
        activityOwner.registry.currentState = Lifecycle.State.CREATED
        activityOwner.registry.currentState = Lifecycle.State.RESUMED
        navEntryOwner.registry.currentState = Lifecycle.State.RESUMED

        realDispatcher.onBackPressed()
        assertEquals(listOf("player"), events)
    }

    @Test
    fun suppressedOwner_blocksNavHostAndScreenCallbacksEvenWhenRegisteredAfterPlayer() {
        val activityOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val navEntryOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val realDispatcher = OnBackPressedDispatcher()
        val suppressedOwner = createSuppressedBackDispatcherOwner(activityOwner.lifecycle)
        val events = mutableListOf<String>()

        // Activity recreation with player restored open: player registers before NavHost and screen.
        realDispatcher.addCallback(
            activityOwner,
            recordingCallback(events = events, label = "player"),
        )
        suppressedOwner.onBackPressedDispatcher.addCallback(
            activityOwner,
            recordingCallback(events = events, label = "navHost"),
        )
        suppressedOwner.onBackPressedDispatcher.addCallback(
            navEntryOwner,
            recordingCallback(events = events, label = "screen"),
        )

        realDispatcher.onBackPressed()
        assertEquals(listOf("player"), events)
    }

    @Test
    fun closingPlayer_reattachesBackgroundCallbacksAndRestoresNavBack() {
        val activityOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val navEntryOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val realDispatcher = OnBackPressedDispatcher()
        val suppressedOwner = createSuppressedBackDispatcherOwner(activityOwner.lifecycle)
        val events = mutableListOf<String>()

        val navHostCallback = recordingCallback(events = events, label = "navHost")
        val screenCallback = recordingCallback(events = events, label = "screen")
        val playerCallback = recordingCallback(enabled = true, events = events, label = "player")

        // Open state: background callbacks on suppressed dispatcher, player on real dispatcher.
        realDispatcher.addCallback(activityOwner, playerCallback)
        suppressedOwner.onBackPressedDispatcher.addCallback(activityOwner, navHostCallback)
        suppressedOwner.onBackPressedDispatcher.addCallback(navEntryOwner, screenCallback)

        realDispatcher.onBackPressed()
        assertEquals(listOf("player"), events)

        // Close state: player disables, background callbacks move back to real dispatcher
        // in outer-to-inner composition order (navHost then screen).
        playerCallback.isEnabled = false
        navHostCallback.remove()
        screenCallback.remove()
        realDispatcher.addCallback(activityOwner, navHostCallback)
        realDispatcher.addCallback(navEntryOwner, screenCallback)

        assertTrue(realDispatcher.hasEnabledCallbacks())
        realDispatcher.onBackPressed()
        assertEquals(listOf("player", "screen"), events)
    }

    @Test
    fun nestedPlayerSubSheet_handlesBackBeforeCollapsingPlayer_withoutPoppingBackground() {
        val activityOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val navEntryOwner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val realDispatcher = OnBackPressedDispatcher()
        val suppressedOwner = createSuppressedBackDispatcherOwner(activityOwner.lifecycle)
        val events = mutableListOf<String>()

        val backgroundCallback = recordingCallback(events = events, label = "background")
        val playerCallback = recordingCallback(events = events, label = "player")
        val subSheetCallback = recordingCallback(events = events, label = "subSheet")

        suppressedOwner.onBackPressedDispatcher.addCallback(navEntryOwner, backgroundCallback)
        realDispatcher.addCallback(activityOwner, playerCallback)
        realDispatcher.addCallback(activityOwner, subSheetCallback)

        // First Back closes the nested player sub-sheet/tab.
        realDispatcher.onBackPressed()
        assertEquals(listOf("subSheet"), events)

        // Second Back collapses the player itself.
        subSheetCallback.isEnabled = false
        realDispatcher.onBackPressed()
        assertEquals(listOf("subSheet", "player"), events)

        // After player collapses, real dispatcher releases background callbacks back to it.
        playerCallback.isEnabled = false
        assertFalse(realDispatcher.hasEnabledCallbacks())

        backgroundCallback.remove()
        realDispatcher.addCallback(navEntryOwner, backgroundCallback)
        realDispatcher.onBackPressed()
        assertEquals(listOf("subSheet", "player", "background"), events)
    }
}
