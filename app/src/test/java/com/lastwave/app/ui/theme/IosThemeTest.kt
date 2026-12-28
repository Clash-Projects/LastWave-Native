package com.lastwave.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.R
import com.lastwave.app.data.local.ThemePreferences
import com.lastwave.app.ui.settings.FuzzyMatcher
import com.lastwave.app.ui.settings.SettingsSearchIndex
import com.lastwave.app.ui.settings.SettingsTab
import com.lastwave.app.ui.settings.getTargetSectionIndex
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IosThemeTest {
    @get:Rule val files = TemporaryFolder()

    private suspend fun <T> withPreferences(block: suspend (ThemePreferences) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        return try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(files.root, "ios.preferences_pb") }
            block(ThemePreferences(store))
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun offByDefaultAndRestoresAllMaterialPreferencesAfterReopening() = runBlocking {
        val original = withPreferences { prefs ->
            assertThat(prefs.prefs.first().iosTheme).isFalse()
            prefs.setManualAccent("#337799", "#99BBEE")
            prefs.setAmoled(true)
            prefs.setLiquidGlass(true)
            prefs.setLiquidTabsNavBar(true)
            val before = prefs.prefs.first()
            prefs.setIosTheme(true)
            assertThat(prefs.prefs.first()).isEqualTo(before.copy(iosTheme = true))
            before
        }
        withPreferences { prefs ->
            assertThat(prefs.prefs.first()).isEqualTo(original.copy(iosTheme = true))
            prefs.setIosTheme(false)
        }
        withPreferences { assertThat(it.prefs.first()).isEqualTo(original) }
    }

    @Test fun searchableInFirstAppearanceGroup() {
        val result = FuzzyMatcher.search("iOS theme", SettingsSearchIndex.allEntries).first().entry
        assertThat(result.id).isEqualTo("appearance.ios_theme")
        assertThat(result.parentTab).isEqualTo(SettingsTab.APPEARANCE)
        assertThat(getTargetSectionIndex(result.id)).isEqualTo(0)
    }

    @Test fun tabsUseCupertinoResourcesAndCustomVectorsFallThrough() {
        assertThat(cupertinoSymbol(Icons.Rounded.Home.name.substringAfterLast('.'))).isEqualTo(R.drawable.ic_cupertino_home)
        assertThat(cupertinoSymbol(Icons.AutoMirrored.Rounded.QueueMusic.name.substringAfterLast('.')))
            .isEqualTo(R.drawable.ic_cupertino_musical_notes)
        assertThat(cupertinoSymbol("HiResLossless")).isNull()
    }

    @Test fun surfacesRetainPrimaryAndRespectAmoled() {
        val base = lightColorScheme(primary = Color.Magenta)
        assertThat(base.iosSurfaces(false, true).primary).isEqualTo(base.primary)
        assertThat(base.iosSurfaces(true, true).surface).isEqualTo(Color.Black)
        assertThat(base.iosSurfaces(false, true).surface).isNotEqualTo(Color.Black)
    }

    @Test fun switchStretchesOnContactAndAtMidpointAndSettlesAtRest() {
        assertThat(liquidAmount(0f, 0f)).isEqualTo(0f)
        assertThat(liquidAmount(0f, 1f)).isEqualTo(1f)
        assertThat(liquidAmount(0.5f, 0f)).isEqualTo(1f)
        assertThat(liquidAmount(1f, 0f)).isEqualTo(0f)
        assertThat(liquidAmount(1.02f, -0.1f)).isEqualTo(0f)
    }
}
