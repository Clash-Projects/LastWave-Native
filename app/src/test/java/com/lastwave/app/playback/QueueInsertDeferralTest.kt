package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QueueInsertDeferralTest {
    @Test
    fun `an insert waits while the first song is still resolving`() {
        assertThat(shouldDeferQueueInsert(isCasting = false, mediaItemCount = 0, playRequestActive = true)).isTrue()
    }

    @Test
    fun `an insert into a genuinely empty queue is not deferred`() {
        assertThat(shouldDeferQueueInsert(isCasting = false, mediaItemCount = 0, playRequestActive = false)).isFalse()
    }

    @Test
    fun `an insert is not deferred once the player has items`() {
        assertThat(shouldDeferQueueInsert(isCasting = false, mediaItemCount = 3, playRequestActive = true)).isFalse()
    }

    @Test
    fun `casting never defers`() {
        assertThat(shouldDeferQueueInsert(isCasting = true, mediaItemCount = 0, playRequestActive = true)).isFalse()
    }
}
