package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinConditionTest {
    private val state = mapOf("liked" to "true", "playing" to "false", "\$mode" to "Night")

    private fun holds(raw: String) = SkinCondition.parse(raw)?.holds(state::get)

    @Test fun readsStateSettingsAndNegation() {
        assertThat(holds("liked")).isTrue()
        assertThat(holds("!liked")).isFalse()
        assertThat(holds("!playing")).isTrue()
        assertThat(holds("unknown")).isFalse()
        assertThat(holds("\$mode=night")).isTrue()
        assertThat(holds("\$mode != night")).isFalse()
        assertThat(holds("a b")).isNull()
    }
}
