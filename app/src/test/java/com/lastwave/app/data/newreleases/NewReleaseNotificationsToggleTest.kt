package com.lastwave.app.data.newreleases

import android.app.Application
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class NewReleaseNotificationsToggleTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun onByDefaultAndInAppSwitchTurnsReleaseChecksOff() {
        NewReleaseNotifications.createChannel(context)
        assertThat(NewReleaseNotifications.isUserEnabled(context)).isTrue()
        assertThat(NewReleaseNotifications.enabled(context)).isTrue()

        NewReleaseNotifications.setUserEnabled(context, false)
        assertThat(NewReleaseNotifications.isUserEnabled(context)).isFalse()
        assertThat(NewReleaseNotifications.enabled(context)).isFalse()

        NewReleaseNotifications.setUserEnabled(context, true)
        assertThat(NewReleaseNotifications.enabled(context)).isTrue()
    }
}
