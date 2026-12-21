package com.lastwave.app.playback.automix.engine

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.analysis.AcousticSignature
import com.lastwave.app.playback.automix.analysis.AutoMixCamelotClassifier
import com.lastwave.app.playback.automix.analysis.HarmonicCompatibilityTier
import com.lastwave.app.playback.automix.api.CamelotKey
import kotlin.math.abs

/**
 * Scores candidate upcoming tracks for continuous DJ set flow using BPM proximity,
 * Camelot harmonic compatibility, and ending-to-intro contour. Never breaks
 * consecutive album tracks.
 */
object ContinuousDjQueuePlanner {
    private const val MIN_BEAT_CONFIDENCE = 0.6f
    private const val MIN_KEY_CONFIDENCE = 0.5f
    private const val MAX_TEMPO_BRIDGE = 0.10f
    private const val SINGLE_DECK_STRETCH = 0.025f
    private const val MIN_IMPROVEMENT_MARGIN = 12.0

    fun scoreTransition(
        outgoing: PlayableTrack,
        outSig: AcousticSignature?,
        incoming: PlayableTrack,
        inSig: AcousticSignature?,
    ): Double {
        if (isAlbumSequence(outgoing, incoming)) return 100.0
        val outGrid = outSig?.outro?.grid?.takeIf { it.confidence >= MIN_BEAT_CONFIDENCE }
        val inGrid = inSig?.intro?.grid?.takeIf { it.confidence >= MIN_BEAT_CONFIDENCE }

        var total = 0.0
        if (outGrid != null && inGrid != null) {
            val bestDiff = listOf(0.5f, 1f, 2f)
                .minOf { factor -> abs(outGrid.bpm / (inGrid.bpm * factor) - 1f) }
            total += when {
                bestDiff <= SINGLE_DECK_STRETCH -> 50.0
                bestDiff <= MAX_TEMPO_BRIDGE -> 50.0 - ((bestDiff - SINGLE_DECK_STRETCH) / (MAX_TEMPO_BRIDGE - SINGLE_DECK_STRETCH)) * 22.0
                else -> 0.0
            }
        }

        val outKey = outSig?.outro?.camelotKey?.takeIf { outSig.outro.keyConfidence >= MIN_KEY_CONFIDENCE }
        val inKey = inSig?.intro?.camelotKey?.takeIf { inSig.intro.keyConfidence >= MIN_KEY_CONFIDENCE }
        if (outKey != null && inKey != null) {
            val eval = AutoMixCamelotClassifier.evaluateCompatibility(CamelotKey(outKey), CamelotKey(inKey))
            total += when (eval.tier) {
                HarmonicCompatibilityTier.PERFECT_LOCK -> 35.0
                HarmonicCompatibilityTier.ENERGY_OR_MODAL -> 22.0
                HarmonicCompatibilityTier.DISSONANT -> 0.0
            }
        } else {
            total += 10.0
        }

        if (outSig?.outro != null && inSig?.intro != null) total += 5.0
        return total
    }

    /**
     * Picks a better next track index among [candidates] (ordered as currently queued)
     * only if it beats the current immediate next candidate by at least [MIN_IMPROVEMENT_MARGIN].
     */
    fun pickBestNextIndex(
        outgoing: PlayableTrack,
        outSig: AcousticSignature?,
        candidates: List<Triple<Int, PlayableTrack, AcousticSignature?>>,
    ): Int? {
        if (candidates.size < 2 || outSig == null) return null
        val first = candidates.first()
        if (isAlbumSequence(outgoing, first.second)) return null
        val currentNextScore = scoreTransition(outgoing, outSig, first.second, first.third)
        val best = candidates.drop(1)
            .filter { it.third != null }
            .map { it.first to scoreTransition(outgoing, outSig, it.second, it.third) }
            .maxByOrNull { it.second } ?: return null
        return best.first.takeIf { best.second >= currentNextScore + MIN_IMPROVEMENT_MARGIN }
    }

    private fun isAlbumSequence(outgoing: PlayableTrack, incoming: PlayableTrack): Boolean {
        val album = outgoing.album?.trim()?.lowercase().orEmpty()
        val outNumber = outgoing.trackNumber ?: return false
        val inNumber = incoming.trackNumber ?: return false
        return album.isNotEmpty() && album == incoming.album?.trim()?.lowercase() && inNumber == outNumber + 1
    }
}
