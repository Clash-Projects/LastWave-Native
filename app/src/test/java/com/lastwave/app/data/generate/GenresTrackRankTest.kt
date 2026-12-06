package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class GenresTrackRankTest {
    @Test
    fun normaliseKeepsOnlyPositiveProviderRanks() {
        val tracks = GenerateJson.normalise(Json.parseToJsonElement("""[
            {"name":"String","artist":"Artist","@attr":{"rank":"2"}},
            {"name":"Number","artist":"Artist","@attr":{"rank":1}},
            {"name":"Blank","artist":"Artist","@attr":{"rank":""}},
            {"name":"Zero","artist":"Artist","@attr":{"rank":0}},
            {"name":"Negative","artist":"Artist","@attr":{"rank":-1}},
            {"name":"Malformed","artist":"Artist","@attr":"bad"}
        ]"""))
        assertThat(tracks.map { it.sourceRank }).containsExactly(2, 1, null, null, null, null).inOrder()
        assertThat(tracks.map { it.playcount }).containsExactly(null, null, null, null, null, null)
    }

    @Test
    fun mergingDuplicatesPreservesTheFirstTrackAndActualPopularitySignals() {
        val personal = GeneratedTrack("Song", "Artist", artworkUrl = "personal")
        val counted = personal.copy(artworkUrl = "public", playcount = 500, listeners = 100)
        val ranked = personal.copy(sourceRank = 2)
        val merged = listOf(personal, counted, ranked).mergeGenreTrackPopularity().single()
        assertThat(merged.artworkUrl).isEqualTo("personal")
        assertThat(merged.playcount).isEqualTo(500)
        assertThat(merged.listeners).isEqualTo(100)
        assertThat(merged.sourceRank).isEqualTo(2)
    }
}
