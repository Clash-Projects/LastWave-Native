package com.lastwave.app.data.music

import org.junit.Assert.*
import org.junit.Test

class YtPremiumStreamsTest {
    @Test fun premiumLogoWinsOverUpsellAndUnknownStaysNull() {
        assertEquals(true, YtPremiumDetector.detectFromJson("""{"iconType":"MUSIC_PREMIUM_LOGO","x":"PApremium_upsell"}"""))
        assertEquals(false, YtPremiumDetector.detectFromJson("""{"panelId":"PApremium_upsell"}"""))
        assertNull(YtPremiumDetector.detectFromJson("""{"contents":[]}"""))
        assertNull(YtPremiumDetector.detectFromJson(""))
    }

    @Test fun missesInARowSwitchPremiumOffAndAHitResetsThem() {
        val state = YtPremiumState(nowMs = { 0L })
        state.publish("acct", true)
        repeat(YtPremiumState.MISS_LIMIT - 1) { state.recordMiss("acct") }
        state.recordHit("acct")
        repeat(YtPremiumState.MISS_LIMIT - 1) { state.recordMiss("acct") }
        assertTrue(state.isPremium("acct"))
        state.recordMiss("acct")
        assertFalse(state.isPremium("acct"))
    }

    @Test fun statusIsPerAccountAndGoesStaleAfterTtl() {
        var now = 0L
        val state = YtPremiumState(nowMs = { now })
        assertTrue(state.isStale("acct"))
        state.publish("acct", true)
        assertFalse(state.isStale("acct"))
        assertFalse(state.isPremium("other"))
        now = YtPremiumState.TTL_MS
        assertTrue(state.isStale("acct"))
    }
}
