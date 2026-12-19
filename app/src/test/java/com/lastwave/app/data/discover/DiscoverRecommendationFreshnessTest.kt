package com.lastwave.app.data.discover

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.util.normalizedDiscoveryKey
import org.junit.Test

class DiscoverRecommendationFreshnessTest {
    @Test
    fun alternateUploadsAndHeardSongsDoNotReturnAsNewDiscovery() {
        val heard = GeneratedTrack("Heard Song (Official Video)", "Artist - Topic")
        val fresh = GeneratedTrack("Fresh Song", "New Artist")
        val duplicate = GeneratedTrack("Fresh Song (Official Audio)", "New Artist")
        val tracks = freshDiscoveryTracks(listOf(heard, fresh, duplicate), setOf(normalizedDiscoveryKey("Heard Song", "Artist")))
        assertThat(tracks).containsExactly(fresh)
    }

    @Test
    fun emptyMetadataAndExplicitExclusionsCannotEnterFallbackMix() {
        val excluded = GeneratedTrack("Excluded Song", "Artist")
        val fresh = GeneratedTrack("Fresh Song", "Other Artist")
        val tracks = freshDiscoveryTracks(listOf(excluded, fresh, GeneratedTrack("", "Artist")), setOf(excluded.key))
        assertThat(tracks).containsExactly(fresh)
    }
}
