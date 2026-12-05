package com.lastwave.app.ui.settings

import android.app.Application
import android.content.res.Resources
import android.view.View
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.R
import com.lastwave.app.ui.home.formatTimer
import com.lastwave.app.util.AppLocaleManager
import java.util.Locale
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class, qualifiers = "en")
class UiLocalizationTest {
    private val originalLocale = Locale.getDefault()
    private val base get() = RuntimeEnvironment.getApplication<Application>()

    @After fun restoreLocale() = Locale.setDefault(originalLocale)

    @Test fun settingsSearchKeepsDestinationsWhenLanguageChanges() {
        val english = AppLocaleManager.wrapWithTag(base, "en")
        val chinese = AppLocaleManager.wrapWithTag(base, "zh-CN")
        val original = SettingsSearchIndex.allEntries(english)
        val translated = SettingsSearchIndex.allEntries(chinese)
        assertThat(translated.map { it.id }).containsExactlyElementsIn(original.map { it.id }).inOrder()
        assertThat(translated.map { it.section }).containsExactlyElementsIn(original.map { it.section }).inOrder()
        assertThat(translated.first { it.id == "audio.bit_perfect" }.sectionLabel).isNotEqualTo("Output & Loudness")
        original.forEach {
            assertThat(getTargetSectionIndex(chinese, it.id)).isEqualTo(getTargetSectionIndex(english, it.id))
        }
        val target = translated.first { it.id == "audio.bit_perfect" }
        assertThat(FuzzyMatcher.search(target.title, translated).map { it.entry.id }).contains(target.id)
    }

    @Test fun arabicFallsBackToEnglishForNewResourcesAndKeepsRtl() {
        val arabic = AppLocaleManager.wrapWithTag(base, "ar")
        assertThat(arabic.getString(R.string.ui_quick_actions_c40810)).isEqualTo("Quick Actions")
        assertThat(arabic.resources.configuration.layoutDirection).isEqualTo(View.LAYOUT_DIRECTION_RTL)
    }

    @Test fun returningToSystemDoesNotKeepPreviousChineseContext() {
        val chinese = AppLocaleManager.wrapWithTag(base, "zh-CN")
        assertThat(chinese.getString(R.string.ui_quick_actions_c40810)).isEqualTo("快捷操作")
        val system = AppLocaleManager.wrapWithTag(chinese, "system")
        assertThat(system.resources.configuration.locales.toLanguageTags())
            .isEqualTo(Resources.getSystem().configuration.locales.toLanguageTags())
        assertThat(system.getString(R.string.ui_quick_actions_c40810)).isEqualTo("Quick Actions")
    }

    @Test fun listeningTimerUsesSelectedLanguage() {
        assertThat(formatTimer(AppLocaleManager.wrapWithTag(base, "en"), 3661)).isEqualTo("1h 1m 1s")
        assertThat(formatTimer(AppLocaleManager.wrapWithTag(base, "zh-CN"), 3661)).contains("小时")
    }
}
