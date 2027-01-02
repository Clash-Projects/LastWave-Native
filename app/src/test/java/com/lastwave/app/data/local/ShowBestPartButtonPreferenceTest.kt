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

class ShowBestPartButtonPreferenceTest {

    @get:Rule
    val tmpDir = TemporaryFolder()

    @Test
    fun miscSettings_defaultsBestPartButtonToShown() {
        assertThat(MiscSettings().showBestPartButton).isTrue()
    }

    @Test
    fun settingsPreferences_persistsBestPartButtonToggle() = runBlocking {
        val dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tmpDir.root, "best_part_prefs.preferences_pb") },
            )
            val prefs = SettingsPreferences(dataStore, mockk<Context>(relaxed = true))

            assertThat(prefs.settings.first().showBestPartButton).isTrue()

            prefs.setShowBestPartButton(false)
            val disabled = withTimeout(5_000L) {
                prefs.settings.first { !it.showBestPartButton }
            }
            assertThat(disabled.showBestPartButton).isFalse()

            prefs.setShowBestPartButton(true)
            val enabled = withTimeout(5_000L) {
                prefs.settings.first { it.showBestPartButton }
            }
            assertThat(enabled.showBestPartButton).isTrue()
        } finally {
            dsScope.cancel()
        }
    }

    @Test
    fun settingsSearchIndex_indexesBestPartButtonUnderControlsAndLayout() {
        val entry = SettingsSearchIndex.allEntries.single {
            it.id == "now_playing.best_part_button"
        }
        assertThat(entry.parentTab).isEqualTo(SettingsTab.NOW_PLAYING)
        assertThat(entry.section).isEqualTo("Controls & Layout")
        assertThat(entry.type).isEqualTo(EntryType.TOGGLE)
        assertThat(getTargetSectionIndex(entry.id)).isEqualTo(1)
    }
}
