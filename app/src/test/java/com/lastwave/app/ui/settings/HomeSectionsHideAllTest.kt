package com.lastwave.app.ui.settings

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.HomeSection
import org.junit.Test

class HomeSectionsHideAllTest {
    private val allIds = ALL_DEFAULT_UNIVERSAL_SECTIONS.map { it.id }.toSet()

    @Test
    fun hideAllMarksEveryToggleableSectionHidden() {
        assertThat(areAllHomeSectionsHidden(allIds)).isTrue()
    }

    @Test
    fun splitHiddenSettingsReassembleIntoHideAll() {
        val nonYtHidden = allIds.filterNot { it.startsWith("yt:") }.toSet()
        val ytHiddenTitles = allIds.filter { it.startsWith("yt:") }.map { it.removePrefix("yt:") }.toSet()
        val feedHiddenIds = nonYtHidden + ytHiddenTitles.map { "yt:$it" }

        assertThat(areAllHomeSectionsHidden(nonYtHidden)).isFalse()
        assertThat(areAllHomeSectionsHidden(feedHiddenIds)).isTrue()
    }

    @Test
    fun leavingOneSectionEnabledKeepsHomeContent() {
        assertThat(areAllHomeSectionsHidden(allIds - HomeSection.QUICK_PICKS.id)).isFalse()
        assertThat(areAllHomeSectionsHidden(allIds - HomeSection.QUICK_TILES.id)).isFalse()
        assertThat(areAllHomeSectionsHidden(allIds - "yt:Sleep")).isFalse()
    }

    @Test
    fun hiddenTitlesFromOlderVersionsDoNotLowerTheVisibleCount() {
        val stale = (1..100).map { "yt:Old section $it" }.toSet()
        assertThat(visibleHomeSectionCount(stale + "yt:Sleep")).isEqualTo(allIds.size - 1)
    }

    @Test
    fun hideAllSavedBeforeTheChipToggleExistedStillCountsAsHideAll() {
        assertThat(areAllHomeSectionsHidden(allIds - HOME_CHIPS_SECTION)).isTrue()
    }

    @Test
    fun emptyOrUnrelatedHiddenIdsDoNotCountAsHideAll() {
        assertThat(areAllHomeSectionsHidden(emptySet())).isFalse()
        assertThat(areAllHomeSectionsHidden(setOf("hero", "legacy_section"))).isFalse()
    }

    @Test
    fun quickAccessAndInfiniteRadioAreToggleableWhileGreetingStaysPermanent() {
        assertThat(allIds).contains(HomeSection.QUICK_TILES.id)
        assertThat(allIds).contains(HomeSection.INFINITE_RADIO.id)
        assertThat(allIds).doesNotContain(HomeSection.HERO_GREETING.id)
    }

    @Test
    fun infiniteRadioAloneKeepsHomeContent() {
        assertThat(areAllHomeSectionsHidden(allIds - HomeSection.INFINITE_RADIO.id)).isFalse()
        assertThat(areAllHomeSectionsHidden(allIds)).isTrue()
    }

    @Test
    fun hiddenHomeSkipsDefaultPagingButKeepsChipPaging() {
        assertThat(shouldRequestNextHomePage(nearListEnd = true, prefetchMusic = false, allSectionsHidden = true, isChipActive = false)).isFalse()
        assertThat(shouldRequestNextHomePage(nearListEnd = true, prefetchMusic = false, allSectionsHidden = true, isChipActive = true)).isTrue()
        assertThat(shouldRequestNextHomePage(nearListEnd = false, prefetchMusic = true, allSectionsHidden = true, isChipActive = true)).isTrue()
        assertThat(shouldRequestNextHomePage(nearListEnd = true, prefetchMusic = false, allSectionsHidden = false, isChipActive = false)).isTrue()
        assertThat(shouldRequestNextHomePage(nearListEnd = false, prefetchMusic = false, allSectionsHidden = false, isChipActive = false)).isFalse()
    }
}
