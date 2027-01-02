package com.lastwave.app.ui.common

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BackPreviewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun backDragRevealsDestinationCancellationRestoresAndCommitPopsOnce() {
        var visible = false
        var pops = 0
        compose.setContent {
            CompositionLocalProvider(LocalPredictiveBackBlur provides true) {
                PredictiveBackScreen(
                    backgroundColor = Color.Transparent,
                    onBack = { pops++ },
                    preview = {
                        check(LocalBackPreview.current)
                        DisposableEffect(Unit) {
                            visible = true
                            onDispose { visible = false }
                        }
                        Box(Modifier.fillMaxSize())
                    },
                ) {
                    check(!LocalBackPreview.current)
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        val dispatcher = compose.activity.onBackPressedDispatcher
        fun drag() {
            compose.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(80f, 100f, .6f, BackEventCompat.EDGE_LEFT))
            }
            compose.waitForIdle()
            assertThat(visible).isTrue()
        }
        drag()
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        assertThat(visible).isFalse()
        assertThat(pops).isEqualTo(0)
        drag()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        assertThat(visible).isFalse()
        assertThat(pops).isEqualTo(1)
    }
}
