package com.lastwave.app.data.jiosaavn

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JioSaavnMatchingTest {
    @Test
    fun bracketedFilmAndAlbumContextStillMatchesTheSameRecording() {
        val score = scoreJioSaavnMatch(
            wantedTitle = "Tere Ishq Mein",
            wantedArtist = "Arijit Singh",
            candidateTitle = "Tere Ishq Mein (From the Original Motion Picture)",
            candidateArtist = "Arijit Singh",
            candidateAlbum = "Tere Ishq Mein (Original Motion Picture Soundtrack)",
            expectedAlbum = "Tere Ishq Mein",
            expectedDurationSeconds = 204,
            candidateDurationSeconds = 205,
        )
        assertNotNull("Bracketed text should remain matching context", score)
    }

    @Test
    fun rejectsSameTitleWithWrongArtist() {
        val score = scoreJioSaavnMatch(
            wantedTitle = "Blinding Lights",
            wantedArtist = "The Weeknd",
            candidateTitle = "Blinding Lights",
            candidateArtist = "A Different Artist",
            candidateAlbum = "After Hours",
            expectedAlbum = "After Hours",
            expectedDurationSeconds = 200,
            candidateDurationSeconds = 201,
        )
        assertNull(score)
    }

    @Test
    fun rejectsUnrequestedAlternateRecordings() {
        listOf("Blinding Lights (Live)", "Blinding Lights (Remix)").forEach { title ->
            assertNull(
                scoreJioSaavnMatch(
                    wantedTitle = "Blinding Lights",
                    wantedArtist = "The Weeknd",
                    candidateTitle = title,
                    candidateArtist = "The Weeknd",
                    candidateAlbum = "After Hours",
                    expectedAlbum = "After Hours",
                    expectedDurationSeconds = 200,
                    candidateDurationSeconds = 200,
                ),
            )
        }
    }

    @Test
    fun rejectsFemaleVersionWhenOriginalUnforgettableWasRequested() {
        assertNull(
            scoreJioSaavnMatch(
                wantedTitle = "Unforgettable",
                wantedArtist = "French Montana Swae Lee",
                candidateTitle = "Unforgettable (Female Version)",
                candidateArtist = "French Montana Swae Lee",
                candidateAlbum = "Jungle Rules",
                expectedAlbum = "Jungle Rules",
                expectedDurationSeconds = 233,
                candidateDurationSeconds = 233,
            ),
        )
    }

    @Test
    fun acceptsRequestedLiveVersionAndRejectsDifferentRecordingLength() {
        val requestedLive = scoreJioSaavnMatch(
            wantedTitle = "Song Name Live",
            wantedArtist = "Artist",
            candidateTitle = "Song Name (Live)",
            candidateArtist = "Artist",
            candidateAlbum = "Live at Wembley",
            expectedAlbum = "Live at Wembley",
            expectedDurationSeconds = 200,
            candidateDurationSeconds = 201,
        )
        assertNotNull(requestedLive)
        assertTrue(requestedLive!! > 52.0)

        assertNull(
            scoreJioSaavnMatch(
                wantedTitle = "Song Name",
                wantedArtist = "Artist",
                candidateTitle = "Song Name",
                candidateArtist = "Artist",
                candidateAlbum = "Album",
                expectedAlbum = "Album",
                expectedDurationSeconds = 200,
                candidateDurationSeconds = 275,
            ),
        )
    }
}



class JioSaavnRelaxedMatchingRegressionTest {
    @Test
    fun toleratesModerateDurationAndMetadataDrift() {
        val score = scoreJioSaavnMatch(
            wantedTitle = "Unforgettable",
            wantedArtist = "French Montana Swae Lee",
            candidateTitle = "Unforgettable",
            candidateArtist = "French Montana, Swae Lee",
            candidateAlbum = "Jungle Rules (Deluxe)",
            expectedAlbum = "Jungle Rules",
            expectedDurationSeconds = 233,
            candidateDurationSeconds = 240,
        )
        assertNotNull("Small metadata/duration differences should not block playback", score)
    }
}

/** Every dub of a film song has the same title, singer and length on JioSaavn. */
class JioSaavnLanguageMatchingTest {
    private fun score(title: String, expectedAlbum: String?, candidateTitle: String, language: String) =
        scoreJioSaavnMatch(
            title, "Sid Sriram", candidateTitle, "Sid Sriram", "Pushpa - The Rise",
            expectedAlbum, 221, 221, language,
        )

    @Test
    fun aNamedLanguageNeverMatchesAnotherDub() {
        assertNull(score("Srivalli (Hindi)", null, "Srivalli", "tamil"))
        assertNull(score("Srivalli", "Pushpa - The Rise (Hindi)", "Srivalli", "telugu"))
        assertNull(score("Srivalli (Hindi)", null, "Srivalli (Tamil)", ""))
        assertNotNull(score("Srivalli (Tamil)", null, "Srivalli", "tamil"))
        assertNotNull(score("Srivalli", null, "Srivalli", "telugu"))
    }

    @Test
    fun onlyTheRequestedAlbumSettlesAnUnnamedLanguage() {
        fun pick(album: String?, vararg editions: Pair<String, String>) =
            editions.toList().inOneLanguage(album, { it.first }, { it.second }).map { it.first }

        val dubs = arrayOf("telugu" to "Pushpa - The Rise", "tamil" to "Pushpa - The Rise")
        assertTrue(pick("Pushpa - The Rise", *dubs).isEmpty())
        assertTrue(pick(null, *dubs).isEmpty())

        val remakes = arrayOf("marathi" to "Sairat", "hindi" to "Dhadak")
        assertTrue(pick("Sairat", *remakes) == listOf("marathi"))
        assertTrue(pick(null, "hindi" to "Brahmastra", "hindi" to "Party Hits").size == 2)
    }
}

/** A wrong JioSaavn song is worse than none: a miss just plays from YouTube. */
class JioSaavnStrictMatchingTest {
    private fun score(
        title: String,
        artist: String = "Arijit Singh",
        candidateTitle: String = title,
        candidateArtist: String = "Arijit Singh",
        duration: Int? = 262,
        candidateDuration: Int? = 262,
    ) = scoreJioSaavnMatch(title, artist, candidateTitle, candidateArtist, "", null, duration, candidateDuration)

    @Test
    fun rejectsADifferentSongThatSharesWordsAndArtist() {
        assertNull(score("Tum Hi Ho", candidateTitle = "Tum Ho"))
        assertNull(score("Tum Hi Ho", candidateTitle = "Tum Hi Ho Mashup Medley"))
    }

    @Test
    fun rejectsOnlyASharedSurname() {
        assertNull(score("Kesariya", candidateArtist = "Sukhwinder Singh"))
    }

    @Test
    fun rejectsADurationGapOverFifteenSeconds() {
        assertNull(score("Kesariya", candidateDuration = 280))
    }

    @Test
    fun acceptsFromSuffixFeatCreditsAndArtistLists() {
        assertNotNull(score("Kesariya", candidateTitle = "Kesariya (From \"Brahmastra\")"))
        assertNotNull(score("Kesariya - From \"Brahmastra\"", candidateTitle = "Kesariya"))
        assertNotNull(score("Kesariya feat. Amitabh Bhattacharya", candidateTitle = "Kesariya"))
        assertNotNull(score("Kesariya", artist = "Pritam, Arijit Singh", candidateArtist = "Arijit Singh, Amitabh Bhattacharya"))
        assertNotNull(score("Kesariya", duration = null))
    }

    @Test
    fun artistSeparatorsNeedWordBoundaries() {
        // "x" inside "Alex" must not split the name into "Ale" and "".
        assertNotNull(score("Song", artist = "Alex Warren", candidateArtist = "Alex Warren"))
    }

    @Test
    fun oneLetterTitlesAreNotInterchangeable() {
        assertNull(score("i", artist = "Kendrick Lamar", candidateTitle = "u", candidateArtist = "Kendrick Lamar", duration = null))
        assertNotNull(score("i", artist = "Kendrick Lamar", candidateTitle = "i", candidateArtist = "Kendrick Lamar", duration = null))
    }

    @Test
    fun aRequestedVersionNeverFallsBackToTheStudioCut() {
        assertNull(score("Kesariya (Live)", candidateTitle = "Kesariya"))
        assertNotNull(score("Kesariya (Live)", candidateTitle = "Kesariya - Live"))
    }
}
