package com.lastwave.app.tv

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import kotlinx.coroutines.delay
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
class TvFocusProbeTest {
    private val log = mutableListOf<String>()
    private lateinit var manager: FocusManager

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun probe(name: String, group: Modifier, content: @Composable () -> Unit = { Box(Modifier.size(50.dp).clickable {}) }) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val requester = FocusRequester()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var has = false
        activity.setContent {
            manager = LocalFocusManager.current
            LaunchedEffect(Unit) {
                withFrameNanos { }
                log += "$name effect-frame=${requester.requestFocus(FocusDirection.Enter)}"
                delay(100)
                log += "$name effect-delay=${requester.requestFocus(FocusDirection.Enter)}"
            }
            Box(Modifier.focusRequester(requester).onFocusChanged { has = it.hasFocus }.then(group)) { content() }
        }
        idle(500)
        log += "$name after-idle has=$has"
        log += "$name late=${requester.requestFocus(FocusDirection.Enter)} has=$has"
        idle(100)
        log += "$name move=${if (has) "-" else manager.moveFocus(FocusDirection.Enter)} next=${if (has) "-" else manager.moveFocus(FocusDirection.Next)} has=$has"
        val view = activity.window.decorView
        log += "$name view=${view.requestFocus()} has=$has found=${view.findFocus()?.javaClass?.simpleName} touch=${view.isInTouchMode} window=${view.hasWindowFocus()} size=${view.width}x${view.height}"
        Thread.sleep(150); idle(300)
        log += "$name end has=$has"
    }

    @Test fun probes() {
        probe("group", Modifier.focusGroup())
        probe("restorer", Modifier.focusRestorer().focusGroup())
        probe("button", Modifier.focusRestorer().focusGroup()) { TvButton("A", {}) }
        probe("scope", Modifier) { TvFocusScope { TvButton("A", {}) } }
        error(log.joinToString("\n"))
    }
}
