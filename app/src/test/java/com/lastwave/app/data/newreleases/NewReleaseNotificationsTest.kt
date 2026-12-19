package com.lastwave.app.data.newreleases

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.ytmusic.YtConnection
import org.junit.Test

class NewReleaseNotificationsTest {
    @Test
    fun accountChannelAndMarketHaveSeparateNotificationBaselines() {
        val account = YtConnection(cookies = mapOf("SID" to "session"), accountName = "Artist fan", channelHandle = "@fan")
        val audience = releaseNotificationAudience(account, "en" to "US")

        assertThat(audience).isNotEqualTo(releaseNotificationAudience(YtConnection.DISCONNECTED, "en" to "US"))
        assertThat(audience).isNotEqualTo(releaseNotificationAudience(account.copy(channelHandle = "@other"), "en" to "US"))
        assertThat(audience).isNotEqualTo(releaseNotificationAudience(account.copy(authUserIndex = 1), "en" to "US"))
        assertThat(audience).isNotEqualTo(releaseNotificationAudience(account, "hi" to "IN"))
        assertThat(audience).isEqualTo(releaseNotificationAudience(account.copy(cookies = mapOf("SID" to "refreshed")), "en" to "US"))
    }

    @Test
    fun firstCheckSeedsBaselineWithoutAnnouncingOldReleases() {
        val snapshot = releaseNotificationSnapshot(listOf(release("old")), null)

        assertThat(snapshot.unseen).isEmpty()
        assertThat(snapshot.seenIds).containsExactly("old")
    }

    @Test
    fun notifiesOnlyNewIdsAndIgnoresDuplicatesAndMalformedItems() {
        val snapshot = releaseNotificationSnapshot(
            listOf(release("old"), release("new"), release("new"), release("")),
            listOf("old", "off-shelf"),
        )

        assertThat(snapshot.unseen.map { it.id }).containsExactly("new")
        assertThat(snapshot.seenIds).containsExactly("old", "new", "off-shelf").inOrder()
    }

    @Test
    fun releaseReturningToShelfDoesNotNotifyAgain() {
        val first = releaseNotificationSnapshot(listOf(release("second")), listOf("first"))
        val returned = releaseNotificationSnapshot(listOf(release("first")), first.seenIds)

        assertThat(returned.unseen).isEmpty()
    }

    @Test
    fun boundsPersistedHistoryAndKeepsCurrentShelf() {
        val snapshot = releaseNotificationSnapshot(
            listOf(release("latest")),
            List(1_200) { "old-$it" },
        )

        assertThat(snapshot.seenIds).hasSize(1_000)
        assertThat(snapshot.seenIds.first()).isEqualTo("latest")
    }

    private fun release(id: String) = YouTubePlaylistSummary(id = id, title = "Release $id", author = "Artist")
}
