package com.lastwave.app.data.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * A rejected Last.fm key used to be retried forever: one diagnostics export held
 * 268 requests, every one a 403. The state is kept per key so a different key
 * clears it without anyone having to remember to reset anything.
 */
class LastFmKeyHealthTest {

    private val health = LastFmKeyHealth()

    @Test
    fun startsAccepted() {
        assertThat(health.rejectedKey.value).isNull()
        assertThat(health.isRejected("abc123")).isFalse()
    }

    @Test
    fun theRejectedKeyIsRemembered() {
        health.markRejected("badkey")

        assertThat(health.rejectedKey.value).isEqualTo("badkey")
        assertThat(health.isRejected("badkey")).isTrue()
    }

    @Test
    fun aDifferentKeyIsNotBlocked() {
        health.markRejected("badkey")

        // Pasting a new key must not need a reset first.
        assertThat(health.isRejected("goodkey")).isFalse()
    }

    @Test
    fun blankKeysAreNeverRecorded() {
        health.markRejected("")

        assertThat(health.rejectedKey.value).isNull()
        assertThat(health.isRejected("")).isFalse()
    }

    @Test
    fun clearForgetsTheRejection() {
        health.markRejected("badkey")

        health.clear()

        assertThat(health.rejectedKey.value).isNull()
        assertThat(health.isRejected("badkey")).isFalse()
    }

    @Test
    fun keyLevelErrorCodesAreTheOnesLastFmUsesForAKey() {
        // 10 invalid key, 26 suspended, 4 authentication failed, 13 bad signature.
        assertThat(LastFmKeyHealth.KEY_ERROR_CODES).containsExactly(4, 10, 13, 26)
    }
}
