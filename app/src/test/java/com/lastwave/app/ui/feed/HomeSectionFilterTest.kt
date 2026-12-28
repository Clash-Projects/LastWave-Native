package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomeSectionFilterTest {
    private val listedIds = setOf(
        "quick_picks",
        "infinite_radio",
        "yt:Listen again",
        "yt:Similar to",
    )

    @Test
    fun listedSectionsAreAllowed() {
        assertThat(isHomeSectionAllowed("quick_picks", listedIds, showUnlistedShelves = false)).isTrue()
        assertThat(isHomeSectionAllowed("yt:Listen again", listedIds, showUnlistedShelves = false)).isTrue()
        assertThat(isHomeSectionAllowed("YT:listen again", listedIds, showUnlistedShelves = false)).isTrue()
    }

    @Test
    fun unlistedShelvesOnlyRenderWhenEnabled() {
        val key = "yt:Pop"
        assertThat(isHomeSectionAllowed(key, listedIds, showUnlistedShelves = false)).isFalse()
        assertThat(isHomeSectionAllowed(key, listedIds, showUnlistedShelves = true)).isTrue()
    }

    @Test
    fun fuzzyTitlesMatchListedYouTubeSections() {
        assertThat(isListedHomeSection("yt:Similar to Drake", listedIds)).isTrue()
        assertThat(isListedHomeSection("yt:Bollywood & Indian", listedIds)).isFalse()
    }

    @Test
    fun blankKeysAreNeverAllowed() {
        assertThat(isHomeSectionAllowed("", listedIds, showUnlistedShelves = true)).isFalse()
        assertThat(isHomeSectionAllowed("   ", listedIds, showUnlistedShelves = true)).isFalse()
        assertThat(isListedHomeSection("yt:", listedIds)).isFalse()
    }
}
