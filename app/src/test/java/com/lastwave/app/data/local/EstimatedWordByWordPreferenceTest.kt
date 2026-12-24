package com.lastwave.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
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

class EstimatedWordByWordPreferenceTest {

    @get:Rule
    val tmpDir = TemporaryFolder()

    @Test
    fun miscSettings_defaultsEstimatedWordByWordTrue() {
        assertThat(MiscSettings().estimatedWordByWordLyrics).isTrue()
    }

    @Test
    fun settingsPreferences_persistsEstimatedWordByWordToggle() = runBlocking {
        val dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tmpDir.root, "estimated_wbw_prefs.preferences_pb") },
            )
            val prefs = SettingsPreferences(dataStore, mockk<Context>(relaxed = true))

            assertThat(prefs.settings.first().estimatedWordByWordLyrics).isTrue()

            prefs.setEstimatedWordByWordLyrics(false)
            val disabled = withTimeout(5_000L) {
                prefs.settings.first { !it.estimatedWordByWordLyrics }
            }
            assertThat(disabled.estimatedWordByWordLyrics).isFalse()

            prefs.setEstimatedWordByWordLyrics(true)
            val enabled = withTimeout(5_000L) {
                prefs.settings.first { it.estimatedWordByWordLyrics }
            }
            assertThat(enabled.estimatedWordByWordLyrics).isTrue()
        } finally {
            dsScope.cancel()
        }
    }
}
