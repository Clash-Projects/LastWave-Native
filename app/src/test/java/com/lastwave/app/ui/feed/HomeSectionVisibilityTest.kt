package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.HomeSection
import org.junit.Test

class HomeSectionVisibilityTest {

    @Test
    fun hidingInfiniteRadioLeavesGreetingAndQuickTilesVisible() {
        val result = resolveHomeTopSectionVisibility(
            showSynthetic = true,
            hiddenSectionIds = setOf(HomeSection.INFINITE_RADIO.id),
            hasQuickPicks = true,
            hasQuickTiles = true,
            showInitialPlaceholders = false,
            hasContainerSections = false,
        )

        assertThat(result.greetingVisible).isTrue()
        assertThat(result.infiniteRadioVisible).isFalse()
        assertThat(result.quickTilesVisible).isTrue()
        assertThat(result.hasAnyFeedSections).isTrue()
    }

    @Test
    fun hidingQuickTilesLeavesInfiniteRadioAndGreetingVisible() {
        val result = resolveHomeTopSectionVisibility(
            showSynthetic = true,
            hiddenSectionIds = setOf(HomeSection.QUICK_TILES.id),
            hasQuickPicks = true,
            hasQuickTiles = true,
            showInitialPlaceholders = false,
            hasContainerSections = false,
        )

        assertThat(result.greetingVisible).isTrue()
        assertThat(result.infiniteRadioVisible).isTrue()
        assertThat(result.quickTilesVisible).isFalse()
        assertThat(result.hasAnyFeedSections).isTrue()
    }

    @Test
    fun hidingAllSectionsReportsNoFeedSectionsEvenDuringInitialPlaceholders() {
        val result = resolveHomeTopSectionVisibility(
            showSynthetic = true,
            hiddenSectionIds = setOf(
                HomeSection.HERO_GREETING.id,
                HomeSection.INFINITE_RADIO.id,
                HomeSection.QUICK_TILES.id,
            ),
            hasQuickPicks = true,
            hasQuickTiles = true,
            showInitialPlaceholders = true,
            hasContainerSections = false,
        )

        assertThat(result.greetingVisible).isFalse()
        assertThat(result.infiniteRadioVisible).isFalse()
        assertThat(result.quickTilesVisible).isFalse()
        assertThat(result.hasAnyFeedSections).isFalse()
    }

    @Test
    fun containerSectionsAloneKeepHasAnyFeedSectionsTrue() {
        val result = resolveHomeTopSectionVisibility(
            showSynthetic = true,
            hiddenSectionIds = setOf(
                HomeSection.HERO_GREETING.id,
                HomeSection.INFINITE_RADIO.id,
                HomeSection.QUICK_TILES.id,
            ),
            hasQuickPicks = false,
            hasQuickTiles = false,
            showInitialPlaceholders = false,
            hasContainerSections = true,
        )

        assertThat(result.hasAnyFeedSections).isTrue()
    }

    @Test
    fun inactiveSyntheticModeHidesTopSectionsWhileRespectingContainers() {
        val result = resolveHomeTopSectionVisibility(
            showSynthetic = false,
            hiddenSectionIds = emptySet(),
            hasQuickPicks = true,
            hasQuickTiles = true,
            showInitialPlaceholders = true,
            hasContainerSections = false,
        )

        assertThat(result.greetingVisible).isFalse()
        assertThat(result.infiniteRadioVisible).isFalse()
        assertThat(result.quickTilesVisible).isFalse()
        assertThat(result.hasAnyFeedSections).isFalse()
    }
}
