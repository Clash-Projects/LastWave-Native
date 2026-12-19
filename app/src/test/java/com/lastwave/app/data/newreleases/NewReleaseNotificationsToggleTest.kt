package com.lastwave.app.data.newreleases

import android.app.Application
import android.app.NotificationManager
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.music.YouTubePlaylistSummary
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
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

    @Test
    fun turningOffClearsShownAlertAndBlocksLaterPosts() {
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val releases = listOf(YouTubePlaylistSummary(id = "new", title = "New album", author = "Artist"))
        NewReleaseNotifications.createChannel(context)

        NewReleaseNotifications.show(context, releases)
        assertThat(manager.allNotifications).hasSize(1)

        NewReleaseNotifications.setUserEnabled(context, false)
        assertThat(manager.allNotifications).isEmpty()

        // A worker that passed the early check before the switch flipped must not post afterwards.
        NewReleaseNotifications.show(context, releases)
        assertThat(manager.allNotifications).isEmpty()
    }
}
