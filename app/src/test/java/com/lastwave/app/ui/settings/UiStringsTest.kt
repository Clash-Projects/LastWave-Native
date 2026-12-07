package com.lastwave.app.ui.settings

import android.app.Application
import android.content.res.Configuration
import android.view.View
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.R
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class, qualifiers = "en")
class UiStringsTest {
    private fun context(tag: String) = RuntimeEnvironment.getApplication().let { base ->
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        base.createConfigurationContext(config)
    }

    @Test fun quickActionsUseSelectedLanguage() {
        assertThat(context("en").getString(R.string.common_quick_actions)).isEqualTo("Quick Actions")
        assertThat(context("zh-CN").getString(R.string.common_quick_actions)).isEqualTo("快捷操作")
    }

    @Test fun missingArabicTextFallsBackWithoutChangingDirection() {
        val arabic = context("ar")
        assertThat(arabic.getString(R.string.common_quick_actions)).isEqualTo("Quick Actions")
        assertThat(arabic.resources.configuration.layoutDirection).isEqualTo(View.LAYOUT_DIRECTION_RTL)
    }

    @Test fun translatedCountAcceptsBothArguments() {
        val label = context("zh-CN").getString(R.string.pl_artist_album_track_count, 2, "3首歌曲")
        assertThat(label).contains("2")
        assertThat(label).contains("3首歌曲")
        assertThat(label).doesNotContain("%")
    }
}
