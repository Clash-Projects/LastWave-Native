package com.lastwave.wear.sync

import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.playback.WatchStreamResolver
import com.lastwave.wear.playback.WatchStreamResult
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearSyncAuditTest {
    @Test fun wearDataUriStringOmitsHostSoDataClientMatchesAllNodes() {
        val uri = wearDataUriString(WearableProtocol.PATH_SYNCED_PLAYLISTS)
        assertEquals("wear:/lastwave/data/synced_playlists", uri)
        assertFalse(uri.startsWith("wear://*"))
    }

    @Test fun streamResolverExplainsLocalAndInvalidTracksWithoutNetwork() = runTest {
        val resolver = WatchStreamResolver(OkHttpClient())
        val localResult = resolver.resolveResult("local:deadbeef")
        assertTrue(localResult is WatchStreamResult.Failure)
        assertTrue((localResult as WatchStreamResult.Failure).reason.contains("Local phone tracks", ignoreCase = true))

        val invalidResult = resolver.resolveResult("bad-id")
        assertTrue(invalidResult is WatchStreamResult.Failure)
    }
}
