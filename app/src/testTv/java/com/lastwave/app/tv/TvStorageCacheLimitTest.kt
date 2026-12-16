package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.CacheStoragePolicy
import org.junit.Test

class TvStorageCacheLimitTest {
    @Test
    fun `tv cache limit options include default and 256 to 2048 MB presets`() {
        assertThat(tvCacheLimitOptions).containsExactly(
            CacheStoragePolicy.DEFAULT_LIMIT_MB,
            256,
            512,
            1024,
            2048,
        ).inOrder()
    }

    @Test
    fun `all tv cache limit options stay within CacheStoragePolicy bounds`() {
        tvCacheLimitOptions.forEach { limitMb ->
            assertThat(limitMb).isAtLeast(CacheStoragePolicy.MIN_LIMIT_MB)
            assertThat(limitMb).isAtMost(CacheStoragePolicy.MAX_LIMIT_MB)
        }
    }

    @Test
    fun `tvCacheLimitLabel formats default and explicit MB values`() {
        assertThat(tvCacheLimitLabel(CacheStoragePolicy.DEFAULT_LIMIT_MB))
            .isEqualTo("Default (${CacheStoragePolicy.DEFAULT_LIMIT_MB} MB)")
        assertThat(tvCacheLimitLabel(256)).isEqualTo("256 MB")
        assertThat(tvCacheLimitLabel(2048)).isEqualTo("2048 MB")
    }

    @Test
    fun `shouldConfirmCacheLimitReduction only warns when current usage exceeds target limit`() {
        val limit256MbBytes = 256L * CacheStoragePolicy.MEGABYTE_BYTES
        assertThat(shouldConfirmCacheLimitReduction(256, limit256MbBytes - 1L)).isFalse()
        assertThat(shouldConfirmCacheLimitReduction(256, limit256MbBytes)).isFalse()
        assertThat(shouldConfirmCacheLimitReduction(256, limit256MbBytes + 1L)).isTrue()
    }
}
