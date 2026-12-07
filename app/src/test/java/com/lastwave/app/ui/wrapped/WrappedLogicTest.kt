package com.lastwave.app.ui.wrapped

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedPalettes
import com.lastwave.app.ui.wrapped.slides.computeRotationSafeDiscSidePx
import org.junit.Test
import kotlin.math.hypot

class WrappedLogicTest {

    @Test
    fun mockDataMatchesApprovedPrototypeCatalog() {
        val stats = WrappedMockData.stats
        assertThat(stats.year).isEqualTo(2026)
        assertThat(stats.minutes).isEqualTo(48231)
        assertThat(WrappedMockData.formatCount(stats.minutes)).isEqualTo("48,231")
        assertThat(stats.songs).hasSize(5)
        assertThat(stats.artists).hasSize(5)
        assertThat(stats.archetypes.keys).containsExactly(ArchetypeId.NIGHT_RIDER, ArchetypeId.SUN_BRINGER)
        assertThat(WrappedMockData.slideTitles).hasSize(10)
        assertThat(stats.verdict.musicAge).isEqualTo(45)
        assertThat(stats.verdict.characterName).isEqualTo("Tony Stark.")
    }

    @Test
    fun paletteSwitchesCards08And09ByArchetypeOnly() {
        assertThat(WrappedPalettes.forSlide(7, ArchetypeId.NIGHT_RIDER).id).isEqualTo("lunar-obsidian")
        assertThat(WrappedPalettes.forSlide(7, ArchetypeId.SUN_BRINGER).id).isEqualTo("solar-flare")

        assertThat(WrappedPalettes.forSlide(8, ArchetypeId.NIGHT_RIDER).id).isEqualTo("glass-archive")
        assertThat(WrappedPalettes.forSlide(8, ArchetypeId.SUN_BRINGER).id).isEqualTo("glass-archive-solar")

        // Non-archetype cards remain identical across variants
        for (idx in listOf(0, 1, 2, 3, 4, 5, 6, 9)) {
            assertThat(WrappedPalettes.forSlide(idx, ArchetypeId.NIGHT_RIDER))
                .isEqualTo(WrappedPalettes.forSlide(idx, ArchetypeId.SUN_BRINGER))
        }
    }

    @Test
    fun clockHandAngleMapsPeakHoursAccurately() {
        assertThat(WrappedMockData.computeClockHandAngleDeg(0)).isEqualTo(0f)
        assertThat(WrappedMockData.computeClockHandAngleDeg(6)).isEqualTo(90f)
        assertThat(WrappedMockData.computeClockHandAngleDeg(12)).isEqualTo(180f)
        assertThat(WrappedMockData.computeClockHandAngleDeg(18)).isEqualTo(-90f)
        assertThat(WrappedMockData.computeClockHandAngleDeg(23)).isEqualTo(-15f)
    }

    @Test
    fun celestialRotationSafeSizeCoversFarthestCorners() {
        val side = computeRotationSafeDiscSidePx(1080f, 2400f)
        val diag = hypot(1080f, 2400f)
        assertThat(side).isGreaterThan(diag)
        // Minimum floor prevents degenerate 0px geometry before first layout
        assertThat(computeRotationSafeDiscSidePx(0f, 0f)).isGreaterThan(640f)
    }
}
