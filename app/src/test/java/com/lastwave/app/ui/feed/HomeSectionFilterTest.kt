package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.DEFAULT_SECTION_ORDER
import org.junit.Test

class HomeSectionFilterTest {
    private val listedIds = setOf(
        "quick_picks",
        "infinite_radio",
        "yt:Listen again",
        "yt:Similar to",
    )

    @Test
    fun allowlistComesFromConfigurableSectionsOnly() {
        val listed = homeSectionAllowlist()
        assertThat(listed).contains("infinite_radio")
        assertThat(listed).contains("quick_tiles")
        assertThat(listed).contains("yt:Relax")
        // An old pin saved in homeSectionsOrder is not a configurable section.
        assertThat(isHomeSectionAllowed("yt:Pop", listed, showUnlistedShelves = false)).isFalse()
    }

    @Test
    fun defaultOrderStartsWithQuickDialInfiniteRadioAndQuickAccess() {
        assertThat(DEFAULT_SECTION_ORDER.take(3))
            .containsExactly("quick_dial", "infinite_radio", "quick_tiles").inOrder()
    }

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
