package com.lastwave.app.ui.theme

import com.lastwave.app.data.local.AppFont
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Leaderboard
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
        assertThat(cupertinoSymbol(Icons.AutoMirrored.Rounded.QueueMusic.name.substringAfterLast('.'), navigationTab = true))
            .isEqualTo(R.drawable.ic_cupertino_collection)
        assertThat(cupertinoSymbol(Icons.Rounded.Leaderboard.name.substringAfterLast('.'), navigationTab = true))
            .isEqualTo(R.drawable.ic_cupertino_statistics)
        assertThat(cupertinoSymbol("SkipNext")).isEqualTo(R.drawable.ic_cupertino_next)
        assertThat(cupertinoSymbol("SkipPrevious")).isEqualTo(R.drawable.ic_cupertino_previous)
        assertThat(cupertinoSymbol("HiResLossless")).isNull()
    }

    @Test fun iosUsesSeparateReadingAndRoundedRolesWithoutReplacingCustomFonts() {
        val font = AppFont.GOOGLE_SANS_FLEX
        val material = appTypography(font, bold = false)
        val ios = appTypography(font, bold = false, iosTheme = true)
        assertThat(ios.headlineLarge.fontWeight?.weight).isEqualTo(760)
        assertThat(ios.headlineLarge.fontSize).isEqualTo(32.sp)
        assertThat(ios.headlineMedium.fontWeight?.weight).isEqualTo(720)
        assertThat(ios.titleMedium.fontFamily).isEqualTo(ios.bodyMedium.fontFamily)
        assertThat(ios.headlineLarge.fontFamily).isNotEqualTo(ios.bodyMedium.fontFamily)
        assertThat(ios.labelLarge.fontFamily).isNotEqualTo(ios.bodyMedium.fontFamily)
        assertThat(appTypography(font, bold = true, iosTheme = true).headlineLarge.fontWeight?.weight).isEqualTo(880)
        assertThat(appTypography(font, bold = false, iosTheme = false)).isSameInstanceAs(material)
        for (custom in listOf(AppFont.SYSTEM, AppFont.INTER)) {
            assertThat(appTypography(custom, false, iosTheme = true)).isSameInstanceAs(appTypography(custom, false))
        }
    }

    @Test fun surfacesRetainPrimaryAndRespectAmoled() {
        val base = lightColorScheme(primary = Color.Magenta)
        assertThat(base.iosSurfaces(false, true).primary).isEqualTo(base.primary)
        assertThat(base.iosSurfaces(true, false).onSurface).isNotEqualTo(base.iosSurfaces(false, false).onSurface)
        assertThat(base.iosSurfaces(false, false).surfaceContainerLow).isEqualTo(Color.White)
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
