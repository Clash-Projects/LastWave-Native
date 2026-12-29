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
                    assertThat(xml.getAttributeFloatValue("http://schemas.android.com/apk/res/android", "scale$axis", 0f)).isEqualTo(.5f)
                }
            }
        }
    }
}
