package com.lastwave.app.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FastScrollBarTargetTest {
    @Test
    fun theBottomEndpointRequestsTheFinalItemSoTheListClampsToItsEnd() {
        assertThat(fastScrollTargetIndex(1f, 120)).isEqualTo(119)
        assertThat(fastScrollTargetIndex(1.4f, 120)).isEqualTo(119)
        assertThat(fastScrollTargetIndex(0f, 120)).isEqualTo(0)
        assertThat(fastScrollTargetIndex(-0.3f, 120)).isEqualTo(0)
    }

    @Test
    fun fractionsMapAcrossTheWholeList() {
        assertThat(fastScrollTargetIndex(0.5f, 101)).isEqualTo(50)
        assertThat(fastScrollTargetIndex(0.25f, 400)).isEqualTo(100)
        assertThat(fastScrollTargetIndex(0.999f, 120)).isEqualTo(119)
    }

    @Test
    fun shortListsStayInBounds() {
        assertThat(fastScrollTargetIndex(1f, 1)).isEqualTo(0)
        assertThat(fastScrollTargetIndex(0.5f, 2)).isEqualTo(1)
    }

    @Test
    fun progressTracksTheFirstVisibleRowWithinTheScrollRange() {
        assertThat(fastScrollProgress(0, 101, 11)).isEqualTo(0f)
        assertThat(fastScrollProgress(45, 101, 11)).isEqualTo(0.5f)
        assertThat(fastScrollProgress(90, 101, 11)).isEqualTo(1f)
        assertThat(fastScrollProgress(97, 101, 11)).isEqualTo(1f)
        assertThat(fastScrollProgress(3, 5, 5)).isEqualTo(0f)
    }
}
