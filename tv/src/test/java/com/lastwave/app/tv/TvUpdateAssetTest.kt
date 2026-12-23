package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.update.AppUpdateManager
import com.lastwave.app.data.update.ReleaseAsset
import com.lastwave.app.data.update.UpdateInfo
import org.junit.Test

class TvUpdateAssetTest {
    private val phone = ReleaseAsset("LastWave-v5.3.1-universal.apk", "https://example.com/phone")
    private val tv = ReleaseAsset("LastWave-tv-v5.3.1.apk", "https://example.com/tv")

    @Test fun tvSelectsOnlyTvAsset() {
        assertThat(AppUpdateManager.selectBestAsset(listOf(phone, tv), false, 34, isTv = true)).isEqualTo(tv)
    }

    @Test fun tvDoesNotFallBackToPhoneWhenReleaseHasNoTvAsset() {
        assertThat(AppUpdateManager.selectBestAsset(listOf(phone), false, 34, isTv = true)).isNull()
    }

    @Test fun phoneSelectionIsUnchangedWithTvAssetListedFirst() {
        assertThat(AppUpdateManager.selectBestAsset(listOf(tv, phone), false, 34)).isEqualTo(phone)
        assertThat(AppUpdateManager.selectBestAsset(listOf(tv), false, 34)).isNull()
    }

    @Test fun looksAgainAfterHalfADayOrSoonWhenTheFirstLookFailed() {
        val hour = 3_600_000L
        val known = UpdateInfo(latestVersion = "5.5.0")
        assertThat(tvUpdateCheckDue(known, 11 * hour)).isFalse()
        assertThat(tvUpdateCheckDue(known, 12 * hour)).isTrue()
        assertThat(tvUpdateCheckDue(UpdateInfo(), 61_000L)).isTrue()
        assertThat(tvUpdateCheckDue(known.copy(downloadProgress = 10), 20 * hour)).isFalse()
    }

    @Test fun releaseMatrixTvNameIsRecognized() {
        val alternate = tv.copy(name = "LastWave-v5.3.1-tv.apk")
        assertThat(AppUpdateManager.selectBestAsset(listOf(phone, alternate), false, 34, isTv = true)).isEqualTo(alternate)
    }

    @Test fun blankUrlsAndNonApksAreIgnoredForTv() {
        val invalid = listOf(tv.copy(downloadUrl = ""), tv.copy(name = "LastWave-tv-SHA256SUMS.txt"))
        assertThat(AppUpdateManager.selectBestAsset(invalid, false, 34, isTv = true)).isNull()
    }
}
