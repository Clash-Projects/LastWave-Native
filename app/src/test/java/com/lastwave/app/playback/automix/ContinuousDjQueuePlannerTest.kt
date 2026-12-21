package com.lastwave.app.playback.automix

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.analysis.AcousticSignature
import com.lastwave.app.playback.automix.analysis.BeatGrid
import com.lastwave.app.playback.automix.analysis.EndingStyle
import com.lastwave.app.playback.automix.analysis.IntroStyle
import com.lastwave.app.playback.automix.analysis.WindowAnalysis
import com.lastwave.app.playback.automix.engine.ContinuousDjQueuePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinuousDjQueuePlannerTest {
    private fun track(id: String, album: String? = null, number: Int? = null) =
        PlayableTrack(title = id, artist = "Artist", album = album, videoId = id, trackNumber = number)

    private fun sig(id: String, bpm: Float, key: String): AcousticSignature {
        val window = WindowAnalysis(
            startMs = 0L,
            endMs = 40_000L,
            grid = BeatGrid(bpm = bpm, downbeatMs = 200.0, confidence = 0.9f, barConfidence = 0.8f),
            camelotKey = key,
            keyConfidence = 0.9f,
            audibleStartMs = 0L,
            audibleEndMs = 40_000L,
            ending = EndingStyle.NATURAL,
            fadeStartMs = null,
            intro = IntroStyle.BUILD,
        )
        return AcousticSignature(key = id, durationMs = 200_000L, intro = window, outro = window, vocals = null)
    }

    @Test
    fun pickBestNextIndex_prefersTempoAndHarmonicMatchOverClash() {
        val current = track("cur")
        val curSig = sig("cur", 124f, "8A")
        val bad = Triple(1, track("bad"), sig("bad", 92f, "3B"))
        val good = Triple(2, track("good"), sig("good", 125f, "9A"))
        assertEquals(2, ContinuousDjQueuePlanner.pickBestNextIndex(current, curSig, listOf(bad, good)))
    }

    @Test
    fun pickBestNextIndex_neverBreaksAlbumSequence() {
        val current = track("a", album = "LP", number = 1)
        val curSig = sig("a", 124f, "8A")
        val nextOnAlbum = Triple(1, track("b", album = "LP", number = 2), sig("b", 90f, "3B"))
        val harmonicOther = Triple(2, track("c"), sig("c", 124f, "8A"))
        assertNull(ContinuousDjQueuePlanner.pickBestNextIndex(current, curSig, listOf(nextOnAlbum, harmonicOther)))
    }
}
