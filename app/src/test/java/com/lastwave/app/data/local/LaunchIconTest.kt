package com.lastwave.app.data.local

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.util.TypedValue
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LaunchIconTest {
    @Test fun onlyColdLauncherCanContinueTheSystemMark() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        assertThat(com.lastwave.app.ui.common.shouldAnimateLaunch(launcher, false, true)).isTrue()
        assertThat(com.lastwave.app.ui.common.shouldAnimateLaunch(launcher, false, false)).isFalse()
        assertThat(com.lastwave.app.ui.common.shouldAnimateLaunch(launcher, true, true)).isFalse()
        val widget = AppIconManager.openIntent(RuntimeEnvironment.getApplication())
        assertThat(com.lastwave.app.ui.common.shouldAnimateLaunch(widget, false, true)).isFalse()
        assertThat(com.lastwave.app.ui.common.splashGlyphSize(600f, 600f, 144f, 34)).isEqualTo(144f)
        assertThat(com.lastwave.app.ui.common.splashGlyphSize(192f, 192f, 144f, 31)).isEqualTo(144f)
        assertThat(com.lastwave.app.ui.common.splashGlyphSize(224f, 256f, 144f, 30)).isEqualTo(112f)
    }

    @Test fun widgetAndLaunchersUseTheSingleTaskWithOneConsistentSystemSplash() {
        val app = RuntimeEnvironment.getApplication()
        val intent = AppIconManager.openIntent(app)
        assertThat(intent.component?.className).isEqualTo(AppIconManager.launchActivity(AppIconManager.currentIcon(app)).name)
        assertThat(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP).isNotEqualTo(0)
        for (icon in AppIcon.entries) {
            val component = android.content.ComponentName(app, AppIconManager.launchActivity(icon))
            val info = app.packageManager.getActivityInfo(component, 0)
            assertThat(info.launchMode).isEqualTo(ActivityInfo.LAUNCH_SINGLE_TASK)
            assertThat(info.theme).isEqualTo(icon.splashThemeRes)
            val theme = app.resources.newTheme()
            theme.applyStyle(info.theme, true)
            val value = TypedValue()
            assertThat(theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon, value, true)).isTrue()
            app.resources.getXml(value.resourceId).use { xml ->
                while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT && xml.name != "group") Unit
                for (axis in listOf("X", "Y")) {
                    val scale = xml.getAttributeFloatValue("http://schemas.android.com/apk/res/android", "scale$axis", 0f)
                    val ink = if (icon == AppIcon.DEFAULT) 88.28f else 81.32f
                    assertThat(scale * ink).isWithin(.05f).of(44.14f)
                }
            }
        }
    }
}
