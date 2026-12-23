package com.lastwave.app.tv

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.update.UpdateInfo
import org.junit.Test

class TvSettingsLogicTest {
    private val release = UpdateInfo(isUpdateAvailable = true, latestVersion = "5.4", currentVersion = "5.3", downloadFileName = "LastWave-tv-v5.4.apk", downloadDigest = "sha256:0")

    @Test fun `focus goes to the next item after a deletion, or back from the end`() {
        assertThat(tvNeighbour(listOf("a", "b", "c"), "b")).isEqualTo("c")
        assertThat(tvNeighbour(listOf("a", "b", "c"), "c")).isEqualTo("b")
        assertThat(tvNeighbour(listOf("a"), "a")).isNull()
        assertThat(tvNeighbour(listOf("a"), "x")).isNull()
    }

    @Test fun `bands and gains read as people say them`() {
        assertThat(listOf(63, 1000, 1600, 16000).map(::tvBandName)).containsExactly("63 Hz", "1 kHz", "1.6 kHz", "16 kHz").inOrder()
        assertThat(tvDecibels(0f)).isEqualTo("0 dB")
        assertThat(tvDecibels(3f)).startsWith("+3")
        assertThat(tvDecibels(-1.5f)).startsWith("-1")
    }

    @Test fun `an update without a checked file is not offered for install`() {
        assertThat(tvCanInstall(release)).isTrue()
        assertThat(tvCanInstall(release.copy(downloadDigest = null))).isFalse()
        assertThat(tvCanInstall(release.copy(downloadFileName = null))).isFalse()
        assertThat(tvUpdateStatus(release.copy(downloadDigest = null))).contains("not ready for TV")
    }

    @Test fun `the update page says what is going on`() {
        assertThat(tvUpdateStatus(UpdateInfo())).isEqualTo("Not checked yet.")
        assertThat(tvUpdateStatus(release.copy(isUpdateAvailable = false))).isEqualTo("You have the newest version.")
        assertThat(tvUpdateStatus(release.copy(downloadProgress = 40))).contains("40%")
        assertThat(tvUpdateStatus(release.copy(installError = "No space left"))).isEqualTo("No space left")
    }

    @Test fun `release notes lose their markup`() {
        assertThat(tvReleaseNotes("## New\n\n- **Faster** start ([#12](https://example.com/12))\n---\n<br>\nPlain")).containsExactly("New", "Faster start (#12)", "Plain").inOrder()
    }

    @Test fun `search finds a setting once, by its own name or its group's`() {
        val equalizer = tvToggle("Equalizer", true) {}
        val groups = listOf(
            TvSettingsGroup("Sound", Icons.Rounded.Search, listOf(equalizer, tvLink("Effects") {})),
            TvSettingsGroup("Playback", Icons.Rounded.Search, listOf(tvToggle("Equalizer", true) {}, tvLink("Automix") {})),
        )
        assertThat(tvFindSettings(groups, "equal").map { it.title }).containsExactly("Equalizer")
        assertThat(tvFindSettings(groups, " sound ").map { it.title }).containsExactly("Equalizer", "Effects").inOrder()
        assertThat(tvFindSettings(groups, " ")).isEmpty()
    }
}
