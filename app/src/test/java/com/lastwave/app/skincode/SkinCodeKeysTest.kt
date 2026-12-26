package com.lastwave.app.skincode

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinSurface
import com.lastwave.skin.api.SkinEvent
import org.junit.Test

class SkinCodeKeysTest {
    @Test fun keyNumbersMatchTheApi() {
        val api = listOf(
            SkinEvent.KEY_UP, SkinEvent.KEY_DOWN, SkinEvent.KEY_LEFT, SkinEvent.KEY_RIGHT, SkinEvent.KEY_A, SkinEvent.KEY_B,
            SkinEvent.KEY_C, SkinEvent.KEY_X, SkinEvent.KEY_Y, SkinEvent.KEY_Z, SkinEvent.KEY_L, SkinEvent.KEY_R,
            SkinEvent.KEY_START, SkinEvent.KEY_SELECT,
        )
        assertThat(api).isEqualTo(SkinSurface.Keys.indices.toList())
        assertThat(SkinSurface.Keys.indexOf("select")).isEqualTo(13)
    }

    @Test fun packsKeyAndStateIntoOneInt() {
        assertThat(SkinCodeFrame.key("up", false)).isEqualTo(0)
        assertThat(SkinCodeFrame.key("a", true)).isEqualTo(9)
        assertThat(SkinCodeFrame.key("select", true)).isEqualTo(27)
        assertThat(SkinCodeFrame.key("menu", true)).isNull()
        assertThat(SkinCodeFrame.unkey(9)).isEqualTo(4 to true)
        assertThat(SkinCodeFrame.unkey(0)).isEqualTo(0 to false)
        assertThat(SkinCodeFrame.unkey(28)).isNull()
        assertThat(SkinCodeFrame.unkey(-1)).isNull()
    }

    @Test fun frameRateIsCapped() {
        assertThat(SkinCodeFrame.fps(0, 60)).isEqualTo(30)
        assertThat(SkinCodeFrame.fps(-3, 60)).isEqualTo(30)
        assertThat(SkinCodeFrame.fps(10, 60)).isEqualTo(10)
        assertThat(SkinCodeFrame.fps(120, 60)).isEqualTo(60)
        assertThat(SkinCodeFrame.fps(45, 30)).isEqualTo(30)
    }
}
