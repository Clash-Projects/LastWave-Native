package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TvBaseTest {
    @Test fun `a page gives the focus back to where the viewer left it`() {
        val memory = TvFocusMemory("song 4")
        // While the songs load, something else holds the focus.
        memory.reached("shuffle")
        assertThat(memory.wants("song 4")).isTrue()
        memory.reached("song 4")
        assertThat(memory.returning).isNull()
        memory.reached("song 5")
        assertThat(memory.wants("song 4")).isFalse()
        assertThat(memory.wants("song 5")).isTrue()
    }

    @Test fun `a slider through zero has its zero in the middle`() {
        assertThat(tvSliderAt(0f, -12f..12f)).isEqualTo(0.5f)
        assertThat(tvSliderAt(-12f, -12f..12f)).isEqualTo(0f)
        assertThat(tvSliderAt(12f, -12f..12f)).isEqualTo(1f)
        assertThat(tvSliderAt(0f, 12f..30f)).isEqualTo(0f)
    }

    @Test fun `only Google covers are asked for in another size`() {
        assertThat(tvCoverUrl("https://lh3.googleusercontent.com/abc=w1200-h1200-l90-rj", 320))
            .isEqualTo("https://lh3.googleusercontent.com/abc=w320-h320-l90-rj")
        assertThat(tvCoverUrl("https://i.ytimg.com/vi/abc/hq720.jpg", 320)).isEqualTo("https://i.ytimg.com/vi/abc/hq720.jpg")
        assertThat(tvCoverUrl("https://lh3.googleusercontent.com/abc", 320)).isEqualTo("https://lh3.googleusercontent.com/abc")
    }
}
