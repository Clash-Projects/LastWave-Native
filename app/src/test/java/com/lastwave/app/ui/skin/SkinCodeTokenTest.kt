package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinCodeTokenTest {
    @Test fun codeTokensReadPublishedTexts() {
        val code = SkinCodeState().apply { texts = mapOf("temp" to "21") }
        val text = fillSkinText("{code.temp}/{code.none}/{title}/{other.x}") { code.token(it) }
        assertThat(text).isEqualTo("21//{title}/{other.x}")
    }
}
