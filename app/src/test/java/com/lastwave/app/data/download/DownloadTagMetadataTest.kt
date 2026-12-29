package com.lastwave.app.data.download

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.ITunesSong
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test

class DownloadTagMetadataTest {

    @Test
    fun from_mapsItunesTrackNumberReleaseDateAndGenre() {
        val song = ITunesSong(
            trackId = 1L,
            trackName = "Song",
            artistName = "Artist",
            primaryGenreName = "Pop",
            releaseDate = "2019-04-12T07:00:00Z",
            trackNumber = 4,
            trackCount = 12,
        )

        val tags = DownloadTagMetadata.from(song, year = null)

        assertThat(tags.trackNumber).isEqualTo(4)
        assertThat(tags.date).isEqualTo("2019-04-12")
        assertThat(tags.genre).isEqualTo("Pop")
    }

    @Test
    fun from_ignoresGenericGenreAndNonPositiveTrackNumbers() {
        val song = ITunesSong(
            trackId = 1L,
            primaryGenreName = "Music",
            releaseDate = "",
            trackNumber = 0,
        )

        val tags = DownloadTagMetadata.from(song, year = "2016")

        assertThat(tags.trackNumber).isNull()
        assertThat(tags.genre).isNull()
        assertThat(tags.date).isEqualTo("2016")
    }

    @Test
    fun normalizeTagDate_acceptsIsoTimestampsYearsAndRejectsGarbage() {
        assertThat(normalizeTagDate("2019-04-12T07:00:00Z")).isEqualTo("2019-04-12")
        assertThat(normalizeTagDate("2019-04-12")).isEqualTo("2019-04-12")
        assertThat(normalizeTagDate("2016")).isEqualTo("2016")
        assertThat(normalizeTagDate("2016-05-01")).isEqualTo("2016-05-01")
        // An impossible month falls back to the year instead of writing a bad full date.
        assertThat(normalizeTagDate("2019-13-40T00:00:00Z")).isEqualTo("2019")
        assertThat(normalizeTagDate("2019-00-10")).isEqualTo("2019")
        // Impossible calendar days fall back to the year, while real leap days survive.
        assertThat(normalizeTagDate("2024-02-29")).isEqualTo("2024-02-29")
        assertThat(normalizeTagDate("2023-02-29")).isEqualTo("2023")
        assertThat(normalizeTagDate("2023-02-31")).isEqualTo("2023")
        assertThat(normalizeTagDate("2019-04-31T00:00:00Z")).isEqualTo("2019")
        // Only complete ISO dates or a four-digit year are accepted.
        assertThat(normalizeTagDate("2019garbage")).isNull()
        assertThat(normalizeTagDate("not a date")).isNull()
        assertThat(normalizeTagDate("   ")).isNull()
        assertThat(normalizeTagDate(null)).isNull()
    }

    @Test
    fun tagDateParts_deriveId3FramesFromNormalizedDate() {
        assertThat(tagYear("1975-10-31")).isEqualTo("1975")
        assertThat(tagDayMonth("1975-10-31")).isEqualTo("3110")
        assertThat(tagDayMonth("1975")).isNull()
        assertThat(tagYear("")).isNull()
    }

    @Test
    fun resolveDownloadTagMetadata_usesSongGenreWithoutArtistLookup() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery {
            client.searchBestMatch("Song", "Artist", 200, null, null)
        } returns ITunesSong(
            trackId = 1L,
            primaryGenreName = "Rock",
            releaseDate = "2001-02-03T00:00:00Z",
            trackNumber = 5,
        )

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 200,
            year = null,
        )

        assertThat(tags.genre).isEqualTo("Rock")
        assertThat(tags.trackNumber).isEqualTo(5)
        assertThat(tags.date).isEqualTo("2001-02-03")
        coVerify(exactly = 0) { client.artistGenre(any()) }
    }

    @Test
    fun resolveDownloadTagMetadata_fallsBackToArtistGenreWhenSongGenreMissing() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch("Song", "Artist", any(), any(), any()) } returns ITunesSong(
            trackId = 1L,
            primaryGenreName = null,
            releaseDate = "2001-02-03T00:00:00Z",
            trackNumber = 5,
        )
        coEvery { client.artistGenre("Artist") } returns "Jazz"

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = null,
            year = null,
        )

        assertThat(tags.genre).isEqualTo("Jazz")
        assertThat(tags.trackNumber).isEqualTo(5)
    }

    @Test
    fun resolveDownloadTagMetadata_keepsYearWhenLookupFails() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch(any(), any(), any(), any(), any()) } throws IllegalStateException("offline")

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 120,
            year = "2016",
        )

        assertThat(tags.trackNumber).isNull()
        assertThat(tags.genre).isNull()
        assertThat(tags.date).isEqualTo("2016")
    }

    @Test
    fun resolveDownloadTagMetadata_timesOutToYearOnly() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch(any(), any(), any(), any(), any()) } coAnswers {
            delay(5_000)
            ITunesSong(primaryGenreName = "Pop")
        }

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 120,
            year = "2016",
            timeoutMs = 50,
        )

        assertThat(tags.trackNumber).isNull()
        assertThat(tags.genre).isNull()
        assertThat(tags.date).isEqualTo("2016")
    }

    @Test
    fun resolveDownloadTagMetadata_rethrowsOuterCancellation() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch(any(), any(), any(), any(), any()) } throws CancellationException("cancelled")

        var thrown = false
        try {
            resolveDownloadTagMetadata(
                iTunesSearchClient = client,
                title = "Song",
                artist = "Artist",
                durationSeconds = 120,
                year = "2016",
            )
        } catch (_: CancellationException) {
            thrown = true
        }

        assertThat(thrown).isTrue()
    }

    @Test
    fun resolveDownloadTagMetadata_keepsMatchedSongTagsWhenArtistGenreTimesOut() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch(any(), any(), any(), any(), any()) } returns ITunesSong(
            trackId = 1L,
            primaryGenreName = null,
            releaseDate = "2001-02-03T00:00:00Z",
            trackNumber = 5,
        )
        coEvery { client.artistGenre("Artist") } coAnswers {
            delay(5_000)
            "Jazz"
        }

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 200,
            year = "2016",
            timeoutMs = 50,
        )

        assertThat(tags.trackNumber).isEqualTo(5)
        assertThat(tags.date).isEqualTo("2001-02-03")
        assertThat(tags.genre).isNull()
    }

    @Test
    fun resolveDownloadTagMetadata_keepsMatchedSongTagsWhenArtistGenreFails() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery { client.searchBestMatch(any(), any(), any(), any(), any()) } returns ITunesSong(
            trackId = 1L,
            primaryGenreName = null,
            releaseDate = "2001-02-03T00:00:00Z",
            trackNumber = 5,
        )
        coEvery { client.artistGenre("Artist") } throws IllegalStateException("offline")

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 200,
            year = "2016",
        )

        assertThat(tags.trackNumber).isEqualTo(5)
        assertThat(tags.date).isEqualTo("2001-02-03")
        assertThat(tags.genre).isNull()
    }

    @Test
    fun resolveDownloadTagMetadata_passesTheKnownAlbumToTheLookup() = runBlocking {
        val client = mockk<ITunesSearchClient>()
        coEvery {
            client.searchBestMatch("Song", "Artist", 200, null, "Discovery")
        } returns ITunesSong(
            trackId = 1L,
            collectionName = "Discovery",
            primaryGenreName = "Electronic",
            releaseDate = "2001-02-26T00:00:00Z",
            trackNumber = 12,
        )

        val tags = resolveDownloadTagMetadata(
            iTunesSearchClient = client,
            title = "Song",
            artist = "Artist",
            durationSeconds = 200,
            year = null,
            album = "Discovery",
        )

        assertThat(tags.trackNumber).isEqualTo(12)
        assertThat(tags.date).isEqualTo("2001-02-26")
        assertThat(tags.genre).isEqualTo("Electronic")
        coVerify(exactly = 1) {
            client.searchBestMatch("Song", "Artist", 200, null, "Discovery")
        }
    }
}
