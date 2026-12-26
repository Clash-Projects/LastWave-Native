package com.lastwave.app.skincode

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinAction
import org.junit.Test
import java.nio.ByteBuffer

class SkinCodeFrameTest {
    private val memory = ByteBuffer.allocate(SkinCodeFrame.PIXELS_AT)

    @Test fun textsAndActionRoundTrip() {
        SkinCodeFrame.write(memory, SkinCodeOutput(mapOf("temp" to "21\u00b0", "line" to "a\nb"), tap = 7, action = "next"))
        assertThat(SkinCodeFrame.read(memory)).isEqualTo(SkinCodeOutput(mapOf("temp" to "21\u00b0", "line" to "a b"), 7, "next"))
    }

    @Test fun hostileMemoryIsCappedAndCleaned() {
        val text = (listOf("Bad=x", "ok=\u0007bell", "long=" + "x".repeat(500), "=x", "a.b=x") + (1..40).map { "n$it=v" })
            .joinToString("\n").toByteArray()
        memory.position(8)
        memory.put(text)
        memory.putInt(4, Int.MAX_VALUE)
        val output = SkinCodeFrame.read(memory)
        assertThat(output.texts["ok"]).isEqualTo("bell")
        assertThat(output.texts["long"]).hasLength(SkinCodeFrame.MAX_TEXT)
        assertThat(output.texts.keys).containsNoneOf("Bad", "", "a.b")
        assertThat(output.texts.size).isAtMost(SkinCodeFrame.MAX_TEXTS)
        memory.putInt(4, -5)
        assertThat(SkinCodeFrame.read(memory).texts).isEmpty()
    }

    @Test fun picturesAreCapped() {
        assertThat(SkinCodeFrame.fit(0, 100)).isNull()
        assertThat(SkinCodeFrame.fit(300, 200)).isEqualTo(IntSize(300, 200))
        assertThat(SkinCodeFrame.fit(2160, 1080)).isEqualTo(IntSize(720, 360))
        assertThat(SkinCodeFrame.fit(100_000, 1)).isEqualTo(IntSize(720, 1))
    }

    @Test fun isolatedUids() {
        assertThat(isIsolatedUid(99_123)).isTrue()
        assertThat(isIsolatedUid(1_099_000)).isTrue()
        assertThat(isIsolatedUid(10_234)).isFalse()
        assertThat(isIsolatedUid(1_010_234)).isFalse()
    }

    @Test fun actionsNeedAFreshTapAndRunOnce() {
        val grant = SkinTapGrant()
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), 0, "next"), 0)).isNull()
        val tap = grant.tap(1_000)
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), tap + 1, "next"), 1_100)).isNull()
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), tap, "NEXT"), 1_100)).isEqualTo(SkinAction.NEXT)
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), tap, "next"), 1_200)).isNull()
        val late = grant.tap(5_000)
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), late, "next"), 6_500)).isNull()
        val unknown = grant.tap(7_000)
        assertThat(grant.redeem(SkinCodeOutput(emptyMap(), unknown, "open_url"), 7_100)).isNull()
    }
}
