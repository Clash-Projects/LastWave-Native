package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinTextTest {
    @Test fun fillsKnownTokensAndKeepsTheRest() {
        val text = fillSkinText("{title} {nope} {title") { if (it == "title") "a\$1 {artist}" else null }
        // A title that looks like a token or a regex group is text, not a template.
        assertThat(text).isEqualTo("a\$1 {artist} {nope} {title")
    }
}
