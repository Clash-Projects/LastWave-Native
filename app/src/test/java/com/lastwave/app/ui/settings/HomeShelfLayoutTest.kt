package com.lastwave.app.ui.settings

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.DEFAULT_HIDDEN_HOME_SECTIONS
import org.junit.Test

class HomeShelfLayoutTest {
    private val allIds = ALL_DEFAULT_UNIVERSAL_SECTIONS.map { it.id }

    @Test
    fun quickAccessOnlyRejectsTheReportedFallbackTitlesWhenOtherShelvesAreHidden() {
        val hidden = allIds.toSet() - "quick_tiles"
        val reported = listOf(
            "Pop", "Bollywood & Indian", "Featured playlists for you",
            "All time pop hits", "Similar to Test artist", "Keep listening",
            "Shows for you", "Long listens", "Quick picks",
        )

        assertThat(reported.filter { isHomeShelfInLayout(it, hidden) }).isEmpty()
    }

    @Test
    fun anEnabledShelfAcceptsItsPersonalizedTitleWithOtherShelvesHidden() {
        val hidden = allIds.toSet() - "yt:Similar to"

        assertThat(isHomeShelfInLayout("Similar to Test artist", hidden)).isTrue()
        assertThat(isHomeShelfInLayout("Pop", hidden)).isFalse()
    }

    @Test
    fun pluralPlaylistTitlesRespectTheSavedToggle() {
        val hidden = setOf(HOME_OTHER_SHELVES_SECTION)
        assertThat(isHomeShelfInLayout("Featured playlists for you", hidden)).isTrue()
        assertThat(isHomeShelfInLayout("Featured playlists for you",
            hidden + "yt:Featured playlist for you")).isFalse()
    }

    @Test
    fun defaultsAndExistingVisibilityEditsKeepUnlistedLocalizedRecommendations() {
        for (hidden in listOf(DEFAULT_HIDDEN_HOME_SECTIONS, setOf("quick_picks", "yt:Relax"))) {
            for (title in listOf("Pop", "Vos favoris", "Nuevos descubrimientos")) {
                assertThat(isHomeShelfInLayout(title, hidden)).isTrue()
            }
        }
    }

    @Test
    fun individuallyHiddenLiveTitlesStayHiddenWithOtherShelvesEnabled() {
        val hidden = setOf("yt:Pop", "yt:Vos favoris")

        assertThat(isHomeShelfInLayout(" POP ", hidden)).isFalse()
        assertThat(isHomeShelfInLayout("Vos favoris", hidden)).isFalse()
        assertThat(isHomeShelfInLayout("Nuevos descubrimientos", hidden)).isTrue()
    }

    @Test
    fun blankTitlesNeverRender() {
        assertThat(isHomeShelfInLayout(" ", emptySet())).isFalse()
        assertThat(isHomeShelfInLayout(" ", setOf(HOME_OTHER_SHELVES_SECTION))).isFalse()
    }

    @Test
    fun otherShelvesAloneCountAsVisibleAndKeepHomeOutOfTheEmptyState() {
        val hidden = allIds.toSet() - HOME_OTHER_SHELVES_SECTION

        assertThat(visibleHomeSectionCount(hidden)).isEqualTo(1)
        assertThat(areAllHomeSectionsHidden(hidden)).isFalse()
        assertThat(isHomeShelfInLayout("Vos favoris", hidden)).isTrue()
        assertThat(areAllHomeSectionsHidden(allIds.toSet())).isTrue()
    }

    @Test
    fun radioAloneCountsAsVisibleAndKeepsHomeOutOfTheEmptyState() {
        val hidden = allIds.toSet() - "infinite_radio"

        assertThat(visibleHomeSectionCount(hidden)).isEqualTo(1)
        assertThat(areAllHomeSectionsHidden(hidden)).isFalse()
        assertThat(isHomeShelfInLayout("Pop", hidden)).isFalse()
    }
}
