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
            candidateDurationSeconds = 267,
        )
        assertNotNull("Moderate metadata/duration differences should not block playback", score)
    }
}
