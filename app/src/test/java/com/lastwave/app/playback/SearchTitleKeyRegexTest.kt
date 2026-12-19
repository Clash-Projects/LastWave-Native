package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchTitleKeyRegexTest {
    private fun key(title: String) = title.lowercase()
        .replace(SEARCH_TITLE_VARIANT, " ")
        .replace(SEARCH_TITLE_NON_CHARACTER, "")

    @Test
    fun `bracketed variant tags are dropped from the key`() {
        assertThat(key("Song (Official Video)")).isEqualTo("song")
        assertThat(key("Song [Live]")).isEqualTo("song")
    }

    @Test
    fun `punctuation is removed but letters and digits stay`() {
        assertThat(key("Café – Déjà Vu!")).isEqualTo("cafédéjàvu")
        assertThat(key("Track 01")).isEqualTo("track01")
    }

    @Test
    fun `a tag-free title is unchanged apart from case and punctuation`() {
        assertThat(key("Plain Title")).isEqualTo("plaintitle")
    }
}
