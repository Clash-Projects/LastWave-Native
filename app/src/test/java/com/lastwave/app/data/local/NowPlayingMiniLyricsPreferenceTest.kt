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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NowPlayingMiniLyricsPreferenceTest {

    @get:Rule
    val tmpDir = TemporaryFolder()

    @Test
    fun miscSettings_defaultsMiniLyricsToOptInFalse() {
        assertThat(MiscSettings().nowPlayingMiniLyricsEnabled).isFalse()
    }

    @Test
    fun settingsPreferences_persistsMiniLyricsToggle() = runBlocking {
        val dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tmpDir.root, "mini_lyrics_prefs.preferences_pb") },
            )
            val prefs = SettingsPreferences(dataStore, mockk<Context>(relaxed = true))

            assertThat(prefs.settings.first().nowPlayingMiniLyricsEnabled).isFalse()

            prefs.setNowPlayingMiniLyricsEnabled(true)
            val enabled = withTimeout(5_000L) {
                prefs.settings.first { it.nowPlayingMiniLyricsEnabled }
            }
            assertThat(enabled.nowPlayingMiniLyricsEnabled).isTrue()

            prefs.setNowPlayingMiniLyricsEnabled(false)
            val disabled = withTimeout(5_000L) {
                prefs.settings.first { !it.nowPlayingMiniLyricsEnabled }
            }
            assertThat(disabled.nowPlayingMiniLyricsEnabled).isFalse()
        } finally {
            dsScope.cancel()
        }
    }

    @Test
    fun settingsSearchIndex_indexesMiniLyricsUnderNowPlayingControls() {
        val entry = SettingsSearchIndex.allEntries.firstOrNull {
            it.id == "appearance.now_playing_mini_lyrics"
        }
        assertThat(entry).isNotNull()
        assertThat(entry!!.parentTab).isEqualTo(SettingsTab.NOW_PLAYING)
        assertThat(entry.type).isEqualTo(EntryType.TOGGLE)
        assertThat(getTargetSectionIndex(entry.id)).isEqualTo(1)
    }
}
