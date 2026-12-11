package com.lastwave.wear.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class WearArtworkCacheTest {
    @Test fun selectedCoversAndCurrentTrackSurviveMoreThan24ArtworkFiles() {
        val referenced = (0 until 100).mapTo(mutableSetOf()) { "playlist-$it" }.apply { add("playing") }
        val files = referenced.associateWith { 0L } + (0 until 40).associate { "spare-$it" to (it + 1L) }
        val evicted = artworkFilesToEvict(files, referenced)
        assertEquals(16, evicted.size)
        assertEquals(MAX_CACHED_ARTWORK, files.size - evicted.size)
        assertTrue(evicted.none { it in referenced })
        assertFalse("spare-39" in evicted)
        assertTrue("spare-0" in evicted)
    }

    @Test fun oldestUnreferencedFileIsEvicted() {
        val files = mapOf("playing" to 0L, "older" to 1L, "recent" to 2L)
        assertEquals(listOf("older"), artworkFilesToEvict(files, setOf("playing"), limit = 2))
    }

    @Test fun remoteReferencesDoNotConsumeLocalFileCapacity() {
        val files = mapOf("old" to 1L, "recent" to 2L)
        assertTrue(artworkFilesToEvict(files, setOf("remote-cover"), limit = 2).isEmpty())
    }

    @Test fun artworkWithinLimitIsPreserved() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(bytes, readArtwork(ByteArrayInputStream(bytes), 4))
    }
    @Test fun oversizedArtworkIsRejectedBeforeWritingToCache() {
        assertNull(readArtwork(ByteArrayInputStream(ByteArray(1025)), 1024))
    }
    @Test fun emptyArtworkIsIgnored() {
        assertNull(readArtwork(ByteArrayInputStream(byteArrayOf())))
    }
}
