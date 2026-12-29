package com.lastwave.app.data.repository

import com.lastwave.app.data.music.YouTubeMusicEntity
import com.lastwave.app.data.music.YouTubeMusicEntityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumMatchTest {
    private fun album(id: String, name: String, artist: String) =
        YouTubeMusicEntity(kind = YouTubeMusicEntityKind.ALBUM, name = name, artist = artist, browseId = id)

    @Test
    fun sameNamedAlbumByTheRequestedArtistWins() {
        val results = listOf(album("abba", "Greatest Hits", "ABBA"), album("queen", "Greatest Hits", "Queen"))
        assertEquals("queen", pickAlbumMatch(results, "Greatest Hits", "Queen")?.browseId)
    }

    @Test
    fun unrelatedFirstResultIsNeverOpened() {
        assertNull(pickAlbumMatch(listOf(album("x", "Something Else", "Queen")), "Jazz", "Queen"))
        assertNull(pickAlbumMatch(listOf(album("ta", "Pushpa - The Rise (Tamil)", "Devi Sri Prasad")), "Pushpa - The Rise (Hindi)", "Devi Sri Prasad"))
    }

    @Test
    fun sameNamedAlbumByAnotherArtistIsNeverOpened() {
        val results = listOf(album("abba", "Greatest Hits", "ABBA"))
        assertNull(pickAlbumMatch(results, "Greatest Hits", "Queen"))
        assertEquals("va", pickAlbumMatch(listOf(album("va", "Sairat", "Various Artists")), "Sairat", "Ajay Gogavale")?.browseId)
    }

    @Test
    fun soundtrackListedUnderItsComposerIsFound() {
        val results = listOf(album("ok", "Brahmastra (Original Motion Picture Soundtrack)", "Pritam"))
        assertEquals("ok", pickAlbumMatch(results, "Brahmastra", "Arijit Singh")?.browseId)
    }

    @Test
    fun symbolTitlesAreNotInterchangeable() {
        val results = listOf(album("equals", "=", "Ed Sheeran"), album("divide", "÷", "Ed Sheeran"))
        assertEquals("divide", pickAlbumMatch(results, "÷", "Ed Sheeran")?.browseId)
    }
}
