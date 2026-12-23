package com.lastwave.app.tv

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import org.junit.Test
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.ThemeMode
import com.lastwave.app.data.repository.ThemeUiState
import com.lastwave.app.ui.theme.LastWaveTheme
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
class TvFocusProbeTest {
    private val log = mutableListOf<String>()

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun probe(name: String, content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val seen = mutableListOf<String>()
        activity.setContent { Box(Modifier.onFocusChanged { seen += it.toString() }) { content() } }
        repeat(8) { idle(100); Thread.sleep(60) }
        idle(100)
        log += "$name $seen"
    }

    private val theme = Md3SchemeBuilder.buildLastWaveDarkScheme(amoled = false).let {
        ThemeUiState(
            darkColorScheme = it, lightColorScheme = it, themeMode = ThemeMode.DARK, colorScheme = it, amoled = false,
            mode = AccentMode.MANUAL, accentColorHex = "#C9FB00", isLastWaveTheme = true,
        )
    }

    @Test fun probes() {
        probe("scope") { TvFocusScope { TvButton("A", {}) } }
        probe("scope-full") { TvFocusScope(true) { TvButton("A", {}) } }
        probe("shell-nomenu") { TvShell("x", null, false, {}) { TvFocusScope { TvButton("A", {}) } } }
        probe("shell-menu") { TvShell("x", null, true, {}) { TvFocusScope { TvButton("A", {}) } } }
        probe("shell-menu-here") { TvShell(com.lastwave.app.ui.navigation.Screen.MainShell.route, null, true, {}) { TvFocusScope { TvButton("A", {}) } } }
        probe("theme") { LastWaveTheme(theme) { TvFocusScope { TvButton("A", {}) } } }
        probe("surface") { Surface(Modifier.fillMaxSize()) { TvFocusScope { TvButton("A", {}) } } }
        probe("theme-surface-shell") { LastWaveTheme(theme) { Surface(Modifier.fillMaxSize()) { TvShell("x", null, false, {}) { TvFocusScope { TvButton("A", {}) } } } } }
        error(log.joinToString("\n"))
    }
}
