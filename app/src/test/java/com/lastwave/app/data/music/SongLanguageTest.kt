package com.lastwave.app.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongLanguageTest {
    @Test
    fun dubbedVersionsConflictOnlyWhenBothSidesNameTheirLanguage() {
        assertTrue(SongLanguage.conflict("Peelings (Hindi)", "Peelings (Tamil)"))
        assertTrue(SongLanguage.conflict("Srivalli (Hindi Version)", "Srivalli Pushpa - Telugu"))
        assertTrue(SongLanguage.conflict("Zingaat (Marathi)", "Zingaat (Hindi)"))
        assertFalse(SongLanguage.conflict("Peelings", "Peelings (Tamil)"))
        assertFalse(SongLanguage.conflict("Kesariya (Hindi)", "Kesariya"))
        assertFalse(SongLanguage.conflict("Song (Bangla)", "Song (Bengali)"))
    }

    @Test
    fun devanagariIsHindiOrMarathiUntilANameSettlesIt() {
        assertFalse(SongLanguage.conflict("झिंगाट", "Zingaat (Marathi)"))
        assertFalse(SongLanguage.conflict("झिंगाट", "Zingaat (Hindi)"))
        assertTrue(SongLanguage.conflict("झिंगाट", "Zingaat (Tamil)"))
        assertEquals(setOf("marathi"), SongLanguage.of("झिंगाट (Marathi)"))
        assertTrue(SongLanguage.conflict("ஸ்ரீவல்லி", "శ్రీవల్లి"))
    }

    @Test
    fun theRequestedLanguageOutranksItsDubs() {
        fun dub(id: String, album: String) = YouTubeMusicTrack(id, "Srivalli", "Sid Sriram", album)
        val dubs = listOf(
            dub("te", "Pushpa - The Rise"), dub("ta", "Pushpa - The Rise (Tamil)"), dub("hi", "Pushpa - The Rise (Hindi)"),
        )
        fun best(title: String) = dubs.maxByOrNull { TextMatch.matchScore(it, title, "Sid Sriram") }?.videoId
        assertEquals("hi", best("Srivalli (Hindi)"))
        assertEquals("ta", best("Srivalli (Tamil Version)"))
        assertEquals("te", best("Srivalli"))
    }

    @Test
    fun aSharedSurnameIsNotTheSameArtist() {
        assertFalse(meaningfulArtistMatch("Sukhwinder Singh", "Arijit Singh"))
        assertFalse(meaningfulArtistMatch("Kishore Kumar", "Kumar Sanu"))
        assertFalse(candidateSharesArtist(YouTubeMusicTrack("v", "Kesariya", "Sukhwinder Singh"), "Arijit Singh"))
        assertTrue(candidateSharesArtist(YouTubeMusicTrack("v", "Arijit Singh - Kesariya", "Label"), "Pritam, Arijit Singh"))
    }

    @Test
    fun creditsWrittenDifferentlyStillMatch() {
        assertTrue(meaningfulArtistMatch("Arijit Singh & Amitabh Bhattacharya", "Pritam, Arijit Singh"))
        assertTrue(meaningfulArtistMatch("Ajay Gogavale, Atul Gogavale", "Ajay-Atul"))
        assertTrue(meaningfulArtistMatch("AR Rahman", "A. R. Rahman"))
        assertTrue(meaningfulArtistMatch("Sunidhi Chouhan", "Sunidhi Chauhan"))
        assertTrue(meaningfulArtistMatch("The Weeknd, Michael McDonald & Justice", "Justice, The Weeknd & Grand Theft Auto VI"))
    }
}
