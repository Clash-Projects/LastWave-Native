package com.lastwave.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.settings.EntryType
import com.lastwave.app.ui.settings.SettingsSearchIndex
import com.lastwave.app.ui.settings.SettingsTab
import com.lastwave.app.ui.settings.getTargetSectionIndex
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NowPlayingMediaGlassPreferenceTest {
    @get:Rule val tmpDir = TemporaryFolder()

    // One store per file: a second DataStore on the same file in one process is refused, and
    // recoverPreferences would turn that into empty prefs. Disk persistence is DataStore's own job.
    @Test fun mediaGlassTogglesWithoutChangingGlobalGlass() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tmpDir.root, "media_glass.preferences_pb") })
            val prefs = SettingsPreferences(store, mockk<Context>(relaxed = true))
            val theme = ThemePreferences(store)
            assertThat(prefs.settings.first().nowPlayingMediaGlassEnabled).isFalse()

            prefs.setNowPlayingMediaGlassEnabled(true)
            withTimeout(5_000L) { prefs.settings.first { it.nowPlayingMediaGlassEnabled } }
            assertThat(theme.prefs.first().liquidGlass).isFalse()

            theme.setLiquidGlass(true)
            prefs.setNowPlayingMediaGlassEnabled(false)
            withTimeout(5_000L) { prefs.settings.first { !it.nowPlayingMediaGlassEnabled } }
            assertThat(withTimeout(5_000L) { theme.prefs.first { it.liquidGlass } }.liquidGlass).isTrue()
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun searchFindsMediaGlassInBackgroundAndColors() {
        val entry = SettingsSearchIndex.allEntries.single { it.id == "now_playing.media_glass" }
        assertThat(entry.parentTab).isEqualTo(SettingsTab.NOW_PLAYING)
        assertThat(entry.section).isEqualTo("Background & Colors")
        assertThat(entry.type).isEqualTo(EntryType.TOGGLE)
        assertThat(getTargetSectionIndex(entry.id)).isEqualTo(0)
    }
}
