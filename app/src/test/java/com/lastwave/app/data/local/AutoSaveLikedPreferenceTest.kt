package com.lastwave.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.ui.settings.EntryType
import com.lastwave.app.ui.settings.SettingsSearchIndex
import com.lastwave.app.ui.settings.SettingsTab
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class AutoSaveLikedPreferenceTest {

    @Test
    fun miscSettings_defaultsAutoSaveOffAndMatchPlayingQuality() {
        val defaults = MiscSettings()
        assertThat(defaults.autoSaveLikedOnPlay).isFalse()
        assertThat(defaults.autoSaveLikedQuality).isEqualTo(DOWNLOAD_QUALITY_MATCH_PLAYING)
    }

    @Test
    fun settingsPreferences_persistsAutoSaveToggleAndQualityOverride() = runBlocking {
        val prefs = SettingsPreferences(MemoryPreferences(), mockk<Context>(relaxed = true))

        assertThat(prefs.settings.first().autoSaveLikedOnPlay).isFalse()
        assertThat(prefs.settings.first().autoSaveLikedQuality).isEqualTo(DOWNLOAD_QUALITY_MATCH_PLAYING)

        prefs.setAutoSaveLikedOnPlay(true)
        val enabled = withTimeout(5_000L) {
            prefs.settings.first { it.autoSaveLikedOnPlay }
        }
        assertThat(enabled.autoSaveLikedOnPlay).isTrue()

        prefs.setAutoSaveLikedQuality(LosslessMusicApi.QUALITY_CD_LOSSLESS)
        val overridden = withTimeout(5_000L) {
            prefs.settings.first { it.autoSaveLikedQuality == LosslessMusicApi.QUALITY_CD_LOSSLESS }
        }
        assertThat(overridden.autoSaveLikedQuality).isEqualTo(LosslessMusicApi.QUALITY_CD_LOSSLESS)

        prefs.setAutoSaveLikedQuality(9999)
        val sanitized = withTimeout(5_000L) {
            prefs.settings.first { it.autoSaveLikedQuality == DOWNLOAD_QUALITY_MATCH_PLAYING }
        }
        assertThat(sanitized.autoSaveLikedQuality).isEqualTo(DOWNLOAD_QUALITY_MATCH_PLAYING)
    }

    @Test
    fun settingsSearchIndex_indexesAutoSaveLikedAndQualityUnderAudio() {
        val toggleEntry = SettingsSearchIndex.allEntries.firstOrNull {
            it.id == "audio.auto_save_liked"
        }
        assertThat(toggleEntry).isNotNull()
        assertThat(toggleEntry!!.parentTab).isEqualTo(SettingsTab.AUDIO)
        assertThat(toggleEntry.type).isEqualTo(EntryType.TOGGLE)

        val qualityEntry = SettingsSearchIndex.allEntries.firstOrNull {
            it.id == "audio.auto_save_liked_quality"
        }
        assertThat(qualityEntry).isNotNull()
        assertThat(qualityEntry!!.parentTab).isEqualTo(SettingsTab.AUDIO)
        assertThat(qualityEntry.type).isEqualTo(EntryType.ACTION)
    }

    private class MemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
