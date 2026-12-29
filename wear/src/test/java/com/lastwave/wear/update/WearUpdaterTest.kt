package com.lastwave.wear.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearUpdaterTest {
    private fun asset(name: String, digest: String? = "sha256:x") = GitHubAsset(name, 1L, digest, "https://github.com/$name")

    // The file names of release 5.5.0, with the watch one last.
    private val release = listOf(
        "LastWave-tv-v5.5.0.apk", "LastWave-v5.5.0-android7.apk", "LastWave-v5.5.0-universal-uncompressed.apk",
        "LastWave-v5.5.0-universal.apk", "LastWave-v5.5.0-vivo-origin.apk", "LastWave-wear-v5.5.0-vivo-origin.apk",
        "LastWave-wear-v5.5.0.apk", "SHA256SUMS.txt",
    ).map { asset(it) }

    @Test fun theWatchOnlyEverTakesItsOwnFile() {
        assertEquals("LastWave-wear-v5.5.0.apk", release.forWatch("com.lastwave.app")?.name)
        assertEquals("LastWave-wear-v5.5.0-vivo-origin.apk", release.forWatch("com.tencent.qqmusic")?.name)
        assertNull(release.filterNot { "wear" in it.name }.forWatch("com.lastwave.app"))
    }

    @Test fun aFileThatCannotBeCheckedIsNotOffered() {
        assertNull(listOf(asset("LastWave-wear-v6.0.0.apk", digest = null)).forWatch("com.lastwave.app"))
        assertNull(listOf(asset("LastWave-wear-v6.0.0.apk").copy(url = "http://github.com/x")).forWatch("com.lastwave.app"))
    }
}
