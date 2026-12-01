package com.lastwave.wear.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class WearArtworkCacheTest {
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
