package com.lastwave.app.data.localmusic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocalAudioDeletionTest {
    @Test fun denialCannotDeleteAndModernConsentCannotTriggerSecondDelete() {
        for (sdk in listOf(24, 28, 29, 30, 35)) {
            assertThat(afterConsent(false, sdk)).isEqualTo(DeleteStep.CANCEL)
            assertThat(afterConsent(true, sdk)).isEqualTo(if (sdk < 30) DeleteStep.RETRY else DeleteStep.VERIFY)
        }
    }

    @Test fun successRequiresTheRowAndTheActualFileToBeGone() {
        assertThat(deletionVerified(false, true, false)).isFalse()
        assertThat(deletionVerified(true, false, false)).isFalse()
        assertThat(deletionVerified(true, true, true)).isFalse()
        assertThat(deletionVerified(true, true, false)).isTrue()
    }
}
