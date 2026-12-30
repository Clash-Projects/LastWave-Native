package com.lastwave.app.ui.theme

import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.ui.settings.filledSettingsSymbol
import com.lastwave.app.ui.shell.flatNavigation
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.navigation.previewEntryId
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.common.previewBlurStep
import com.lastwave.app.ui.shell.navigationStyle
import com.lastwave.app.ui.shell.NavigationStyle
import com.lastwave.app.ui.shell.compactTabsWidth
import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.data.local.SettingsPreferences
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.darkColorScheme
import com.lastwave.app.data.local.AppIcon
import com.lastwave.app.data.local.AppIconManager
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
            assertThat(prefs.prefs.first().predictiveBackBlur).isFalse()
            prefs.setPredictiveBackBlur(true)
            assertThat(prefs.prefs.first().predictiveBackGestures).isTrue()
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

    @Test fun performanceModePreservesAppearanceOnDiskAndRestoresEffects() = runBlocking {
        val original = withPreferences { prefs ->
            assertThat(prefs.prefs.first().performanceMode).isFalse()
            prefs.setIosTheme(true)
            prefs.setLiquidGlass(true)
            prefs.setLiquidTabsNavBar(true)
            prefs.setMd3NavBar(true)
            prefs.setPredictiveBackBlur(true)
            val saved = prefs.prefs.first()
            prefs.setPerformanceMode(true)
            saved
        }
        withPreferences { prefs ->
            val state = prefs.prefs.first()
            assertThat(state).isEqualTo(original.copy(performanceMode = true))
            val policy = RenderingPolicy.forMode(state.performanceMode)
            assertThat(policy.liveGlass || policy.animatedArt || policy.decorativeMotion).isFalse()
            prefs.setPerformanceMode(false)
        }
        withPreferences { prefs ->
            val state = prefs.prefs.first()
            assertThat(state).isEqualTo(original)
            val policy = RenderingPolicy.forMode(state.performanceMode)
            assertThat(policy.liveGlass && policy.animatedArt && policy.decorativeMotion).isTrue()
        }
        val entry = FuzzyMatcher.search("Performance Mode", SettingsSearchIndex.allEntries).first().entry
        assertThat(entry.id).isEqualTo("appearance.performance_mode")
        assertThat(getTargetSectionIndex(entry.id)).isEqualTo(0)
    }

    @Test fun iosUsesTheFlatBarOnlyWithAllThreeStyleSwitchesOff() {
        for (mask in 0..7) {
            val material = mask and 1 != 0
            val tabs = mask and 2 != 0
            val glass = mask and 4 != 0
            assertThat(flatNavigation(true, material, tabs, glass)).isEqualTo(mask == 0)
            assertThat(flatNavigation(false, material, tabs, glass)).isEqualTo(!material)
            assertThat(navigationStyle(material, tabs, glass).liquid).isEqualTo(tabs || glass)
        }
    }

    @Test fun settingsOnlySymbolsAreDistinctAndKeepBrandFallback() {
        val names = listOf("Group", "Computer", "Extension", "Hub", "Devices", "Storefront", "GraphicEq", "Backup")
        val glyphs = names.mapNotNull(::filledSettingsSymbol)
        assertThat(glyphs.distinct()).hasSize(names.size)
        assertThat(filledSettingsSymbol("Group")).isNotEqualTo(cupertinoSymbol("Group"))
        assertThat(filledSettingsSymbol("LastWave")).isNull()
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
        assertThat(cupertinoSymbol("SkipNext")).isEqualTo(R.drawable.ic_cupertino_play_forward)
        assertThat(cupertinoSymbol("SkipPrevious")).isEqualTo(R.drawable.ic_cupertino_play_back)
        assertThat(cupertinoSymbol("HiResLossless")).isNull()
    }

    @Test fun iosUsesSeparateReadingAndRoundedRolesWithoutReplacingCustomFonts() {
        val font = AppFont.GOOGLE_SANS_FLEX
        assertThat(AppFont.fromId("ios_style")).isEqualTo(AppFont.IOS_STYLE)
        val mixed = appTypography(AppFont.IOS_STYLE, false)
        assertThat(mixed.bodyMedium.fontFamily).isNotEqualTo(iosTypography(false).bodyMedium.fontFamily)
        assertThat(mixed.headlineMedium.fontFamily).isEqualTo(mixed.bodyLarge.fontFamily)
        assertThat(mixed.labelSmall.fontFamily).isEqualTo(mixed.titleLarge.fontFamily)
        assertThat(iosPageHeaders(false).headlineLarge.fontFamily).isNotEqualTo(mixed.bodyLarge.fontFamily)
        assertThat(iosPageHeaders(true).headlineLarge.fontWeight?.weight).isEqualTo(880)
        val material = appTypography(font, bold = false)
        val ios = appTypography(font, bold = false, iosTheme = true)
        assertThat(ios.headlineLarge.fontWeight?.weight).isEqualTo(760)
        assertThat(ios.headlineLarge.fontSize).isEqualTo(32.sp)
        assertThat(ios.headlineMedium.fontWeight?.weight).isEqualTo(720)
        assertThat(ios.titleMedium.fontFamily).isEqualTo(ios.bodyMedium.fontFamily)
        assertThat(ios.headlineLarge.fontFamily).isNotEqualTo(ios.bodyMedium.fontFamily)
        assertThat(ios.labelLarge.fontFamily).isEqualTo(ios.bodyMedium.fontFamily)
        assertThat(appTypography(font, bold = true, iosTheme = true).headlineLarge.fontWeight?.weight).isEqualTo(880)
        assertThat(appTypography(font, bold = false, iosTheme = false)).isSameInstanceAs(material)
        for (custom in listOf(AppFont.SYSTEM, AppFont.INTER)) {
            assertThat(appTypography(custom, false, iosTheme = true)).isSameInstanceAs(appTypography(custom, false))
        }
    }

    @Test fun backBlurFollowsDragAndClearsOnCancellationAndCommit() {
        val blur = SettingsSearchIndex.allEntries.single { it.id == "appearance.predictive_back_blur" }
        assertThat(getTargetSectionIndex(blur.id)).isEqualTo(3)
        assertThat(SettingsSearchIndex.allEntries.any { it.id == "appearance.predictive_back" }).isFalse()
        val gesture = listOf(0f, 0.5f, 1f, 0.5f, 0f).map { com.lastwave.app.ui.common.backBlurStep(it, 0f) }
        assertThat(gesture).containsExactly(0, 12, 24, 12, 0).inOrder()
        assertThat(com.lastwave.app.ui.common.backBlurStep(0.8f, 1f)).isEqualTo(0)
    }

    @Test fun surfacesRetainPrimaryAndRespectAmoled() {
        val base = lightColorScheme(primary = Color.Magenta)
        assertThat(base.iosSurfaces(false, true).primary).isEqualTo(base.primary)
        assertThat(base.iosSurfaces(true, false).onSurface).isNotEqualTo(base.iosSurfaces(false, false).onSurface)
        assertThat(base.iosSurfaces(false, false).surfaceContainerLow).isEqualTo(Color.White)
        assertThat(base.iosSurfaces(true, true).surface).isEqualTo(Color.Black)
        assertThat(base.iosSurfaces(false, true).surface).isNotEqualTo(Color.Black)
    }

    @Test fun amoledUsesReleaseSurfaceTonesWithoutLiftingTheSettingsRows() {
        for (glass in listOf(false, true)) {
            val base = Md3SchemeBuilder.buildDarkScheme("#C55631", false, glass, true)
            val oled = Md3SchemeBuilder.buildDarkScheme("#C55631", true, glass, true)
            assertThat(oled.primary).isEqualTo(base.primary)
            assertThat(oled.background).isEqualTo(Color.Black)
            assertThat(oled.surface).isEqualTo(Color.Black)
            assertThat(oled.segmentSurface).isEqualTo(Md3SchemeBuilder.applyAmoledTheme(base).surfaceContainer)
            assertThat(oled.segmentSurface.luminance()).isLessThan(base.surfaceContainer.luminance())
            assertThat(oled.segmentSurface).isNotEqualTo(Color.Black)
            assertThat(oled.surfaceContainerHigh.luminance()).isGreaterThan(oled.surfaceContainerLow.luminance())
            assertThat((oled.onSurface.luminance() + 0.05f) / (oled.surfaceContainerHigh.luminance() + 0.05f))
                .isGreaterThan(4.5f)
            val signature = Md3SchemeBuilder.buildLastWaveDarkScheme(true, glass, true)
            assertThat(signature.segmentSurface).isEqualTo(signature.surfaceContainer)
        }
    }

    @Test fun settingsFilesHaveTheirOwnSearchDestination() {
        assertThat(getTargetSectionIndex("settings.share")).isEqualTo(1)
        assertThat(getTargetSectionIndex("settings.import")).isEqualTo(1)
        assertThat(getTargetSectionIndex("backup.create")).isEqualTo(2)
        assertThat(getTargetSectionIndex("backup.restore")).isEqualTo(2)
    }

    @Test fun pressExpandsTheLensAndDirectionChangesItsAspect() {
        assertThat(lensScaleX(0f, 1f)).isEqualTo(1f)
        assertThat(lensScaleY(0f, 1f)).isEqualTo(1f)
        assertThat(lensScaleX(1f, 0f)).isWithin(0.01f).of(1.45f)
        assertThat(lensScaleY(1f, 0f)).isWithin(0.01f).of(1.52f)
        assertThat(lensScaleX(1f, 1f)).isGreaterThan(lensScaleX(1f, -1f))
        assertThat(lensScaleY(1f, 1f)).isLessThan(lensScaleY(1f, -1f))
    }

    @Test fun selectorsSeparateFloatingRowsInBothThemesAndBlackLevels() {
        val light = lightColorScheme()
        val dark = androidx.compose.material3.darkColorScheme()
        for (scheme in listOf(light, dark, Md3SchemeBuilder.applyAmoledTheme(dark), light.iosSurfaces(false, false),
            dark.iosSurfaces(true, false), dark.iosSurfaces(true, true))) {
            val panel = if (scheme.background == Color.Black) scheme.oledPanel else scheme.surfaceContainerLow
            assertThat(scheme.floatingSegment).isNotEqualTo(panel)
            val ink = scheme.onSurface.luminance()
            val fill = scheme.floatingSegment.luminance()
            assertThat((maxOf(ink, fill) + 0.05f) / (minOf(ink, fill) + 0.05f)).isGreaterThan(4.5f)
        }
    }

    @Test fun widgetTargetsTheActivityForEachLauncherAlias() {
        for (icon in AppIcon.entries) {
            assertThat(AppIconManager.launchActivity(icon).name)
                .isEqualTo(icon.componentName.replace("MainActivity", "MainShellActivity"))
        }
    }

    @Test fun compactTabsKeepTheirOwnGeometryAndAllCombinationsRemainSelectable() {
        assertThat(navigationStyle(false, false, false)).isEqualTo(NavigationStyle.DEFAULT)
        assertThat(navigationStyle(true, false, false)).isEqualTo(NavigationStyle.MATERIAL)
        assertThat(navigationStyle(false, true, false)).isEqualTo(NavigationStyle.LIQUID)
        assertThat(navigationStyle(true, true, false)).isEqualTo(NavigationStyle.COMPACT_LIQUID)
        assertThat(navigationStyle(false, false, true)).isEqualTo(NavigationStyle.LIQUID)
        assertThat(navigationStyle(true, false, true)).isEqualTo(NavigationStyle.COMPACT_LIQUID)
        assertThat(compactTabsWidth(600.dp, 3)).isEqualTo(304.dp)
        assertThat(compactTabsWidth(280.dp, 3)).isEqualTo(280.dp)
    }

    @Test fun songTipIsCappedAcrossRecreationAndDismissStopsFutureOffers() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(files.root, "tips.preferences_pb") }
            fun reopened() = SettingsPreferences(store, io.mockk.mockk<android.content.Context>(relaxed = true))
            repeat(5) { assertThat(reopened().claimPlayNextTip()).isTrue() }
            assertThat(reopened().claimPlayNextTip()).isFalse()
            val fresh = PreferenceDataStoreFactory.create(scope = scope) { File(files.root, "dismiss.preferences_pb") }
            val prefs = SettingsPreferences(fresh, io.mockk.mockk<android.content.Context>(relaxed = true))
            assertThat(prefs.claimPlayNextTip()).isTrue()
            prefs.dismissPlayNextTip()
            assertThat(prefs.claimPlayNextTip()).isFalse()
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun localFontPlaybackAndNavigationSurviveReopening() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(files.root, "new.preferences_pb") }
            val theme = ThemePreferences(store)
            theme.setLiquidTabsNavBar(true)
            theme.setMd3NavBar(true)
            val prefs = SettingsPreferences(store, io.mockk.mockk<android.content.Context>(relaxed = true))
            prefs.setAppFont(AppFont.LOCAL)
            prefs.setNowPlayingDesign(NowPlayingDesign.IOS)
            val saved = SettingsPreferences(store, io.mockk.mockk<android.content.Context>(relaxed = true)).settings.first()
            assertThat(saved.appFont).isEqualTo(AppFont.LOCAL)
            assertThat(saved.nowPlayingDesign.resolved(false)).isEqualTo(NowPlayingDesign.CLASSIC)
            assertThat(saved.nowPlayingDesign.resolved(true)).isEqualTo(NowPlayingDesign.IOS)
            assertThat(NowPlayingDesign.fromId("classic").resolved(true)).isEqualTo(NowPlayingDesign.CLASSIC)
            assertThat(theme.prefs.first().md3NavBar).isTrue()
            assertThat(theme.prefs.first().liquidTabsNavBar).isTrue()
            theme.setLiquidTabsNavBar(false)
            assertThat(theme.prefs.first().md3NavBar).isTrue()
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun destinationIsThePreviousEntryEvenWithRepeatedRoutesAndClearsOnCancel() {
        assertThat(previewEntryId("two", "one", "album", 0.6f)).isEqualTo("one")
        assertThat(previewEntryId("two", "two", "album", 0.6f)).isNull()
        assertThat(previewEntryId("two", "one", "album", 0f)).isNull()
        assertThat(previewEntryId("two", "one", Screen.MainShell.route, 0.6f)).isNull()
        assertThat(previewEntryId("two", "one", Screen.Settings.route, 0.6f)).isNull()
        assertThat(listOf(0f, .25f, .5f, .25f, 0f, 1f).map(::previewBlurStep))
            .containsExactly(0, 12, 24, 12, 0, 0).inOrder()
    }

    @Test fun switchStretchesOnContactAndAtMidpointAndSettlesAtRest() {
        assertThat(liquidAmount(0f, 0f)).isEqualTo(0f)
        assertThat(liquidAmount(0f, 1f)).isEqualTo(1f)
        assertThat(liquidAmount(0.5f, 0f)).isEqualTo(1f)
        assertThat(liquidAmount(1f, 0f)).isEqualTo(0f)
        assertThat(liquidAmount(1.02f, -0.1f)).isEqualTo(0f)
    }

    @Test fun fiveSeekbarsPersistWithoutReinterpretingLegacyWavy() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(files.root, "seekbar.preferences_pb") }
            fun reopen() = SettingsPreferences(store, io.mockk.mockk<android.content.Context>(relaxed = true))
            assertThat(reopen().settings.first().seekbarStyle).isEqualTo(SeekbarStyle.DEFAULT)
            assertThat(SeekbarStyle.fromId(null, true)).isEqualTo(SeekbarStyle.WAVY)
            assertThat(SeekbarStyle.entries.map { it.id }).containsExactly(
                "default", "wavy", "waveform", "material_expressive", "minimal",
            )
            for (style in SeekbarStyle.entries) {
                reopen().setSeekbarStyle(style)
                val state = reopen().settings.first()
                assertThat(state.seekbarStyle).isEqualTo(style)
                assertThat(state.wavySeekbarEnabled).isEqualTo(style == SeekbarStyle.WAVY)
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun radioTintPreservesSemanticColorsAndBlackInBothThemes() {
        for (seed in listOf(Color.Green, Color.Magenta)) for (ios in listOf(false, true)) {
            val dark = darkColorScheme(primary = seed)
            val light = lightColorScheme(primary = seed)
            val black = Md3SchemeBuilder.applyAmoledTheme(dark)
            for (base in listOf(dark, light, black)) {
                val night = base !== light
                val original = if (ios && base !== black) base.iosSurfaces(night, false) else base
                val tones = RadioSurfaces(original, night)
                val result = tones.scheme
                assertThat(result.primary).isEqualTo(seed)
                assertThat(result.errorContainer).isEqualTo(original.errorContainer)
                assertThat(result.surfaceContainerLow).isEqualTo(tones.midpoint)
                if (base === black) {
                    assertThat(result.background).isEqualTo(Color.Black)
                    assertThat(result.surfaceContainer.luminance()).isLessThan(0.015f)
                }
                for (fill in listOf(tones.start, tones.end(), result.surfaceContainer, result.floatingSegment)) {
                    val a = fill.luminance()
                    val b = result.onSurface.luminance()
                    assertThat((maxOf(a,b) + 0.05f) / (minOf(a,b) + 0.05f)).isGreaterThan(4.5f)
                }
            }
        }
    }
}
