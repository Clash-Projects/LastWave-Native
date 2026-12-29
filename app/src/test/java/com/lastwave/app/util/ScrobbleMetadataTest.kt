package com.lastwave.app.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ScrobbleMetadataTest {
    @Test
    fun `official video suffix and topic suffix are stripped`() {
        assertThat(cleanScrobbleMetadata("Song (Official Video)", "Artist - Topic"))
            .isEqualTo("Song" to "Artist")
    }

    @Test
    fun `vevo suffix is stripped from the artist`() {
        assertThat(cleanScrobbleMetadata("Song", "ADELEVEVO").second).isEqualTo("ADELE")
    }

    @Test
    fun `a title that is only a suffix keeps the original`() {
        assertThat(cleanScrobbleMetadata("(Official Video)", "Artist").first).isEqualTo("(Official Video)")
    }

    @Test
    fun `remaster variants share one discovery key`() {
        val plain = normalizedDiscoveryKey("Song", "Artist")
        assertThat(normalizedDiscoveryKey("Song (Remastered 2011)", "Artist")).isEqualTo(plain)
        assertThat(normalizedDiscoveryKey("Song - 2011 Remaster", "Artist")).isEqualTo(plain)
    }

    @Test
    fun `case and repeated spaces do not change the discovery key`() {
        assertThat(normalizedDiscoveryKey("Big   Song", "Artist"))
            .isEqualTo(normalizedDiscoveryKey("big song", "Artist"))
    }

    @Test
    fun `repeated calls reuse the lazily built regexes`() {
        repeat(3) {
            assertThat(cleanScrobbleMetadata("Song (Lyrics)", "Artist").first).isEqualTo("Song")
        }
    }
}
