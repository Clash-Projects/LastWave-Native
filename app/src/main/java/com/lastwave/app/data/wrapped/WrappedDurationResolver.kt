package com.lastwave.app.data.wrapped

/**
 * Applies LastWave's consistent listening duration resolution policy:
 * 1. Measured local playback duration (`DurationProvenance.MEASURED_LOCAL`).
 * 2. Track duration from event metadata or known track index (`DurationProvenance.ESTIMATED_TRACK_METADATA`).
 * 3. Documented 3.5-minute (`210_000L` ms) fallback matching HomeRepository/ListeningStatsViewModel
 *    (`DurationProvenance.ESTIMATED_FALLBACK_AVG`), while preserving unknown count separately.
 */
object WrappedDurationResolver {
    const val FALLBACK_ESTIMATED_TRACK_MS = 210_000L
    private const val MAX_SANE_TRACK_MS = 4L * 3_600_000L

    data class ResolutionOutput(
        val events: List<CanonicalWrappedEvent>,
        val totalDurationMs: Long,
        val measuredDurationMs: Long,
        val estimatedDurationMs: Long,
        val unknownDurationEventCount: Int,
    )

    fun resolveAll(
        events: List<CanonicalWrappedEvent>,
        knownTrackDurationsMs: Map<String, Long> = emptyMap(),
    ): ResolutionOutput {
        if (events.isEmpty()) {
            return ResolutionOutput(emptyList(), 0L, 0L, 0L, 0)
        }
        val catalogDurations = HashMap<String, Long>(knownTrackDurationsMs.size + events.size / 2)
        knownTrackDurationsMs.forEach { (k, v) ->
            if (v in 1L..MAX_SANE_TRACK_MS) catalogDurations.putIfAbsent(k, v)
        }
        for (ev in events) {
            val bestKnown = sanitizeDuration(maxOf(ev.trackDurationMs, ev.measuredDurationMs))
            if (bestKnown > 0L) catalogDurations.putIfAbsent(ev.metadataTrackKey, bestKnown)
        }

        var measuredSum = 0L
        var estimatedSum = 0L
        var unknownCount = 0

        val resolved = events.map { ev ->
            val measured = sanitizeDuration(ev.measuredDurationMs)
            val fromTrack = sanitizeDuration(ev.trackDurationMs).takeIf { it > 0L }
                ?: catalogDurations[ev.metadataTrackKey]?.takeIf { it > 0L }
                ?: 0L

            when {
                measured > 0L -> {
                    measuredSum += measured
                    ev.copy(
                        measuredDurationMs = measured,
                        estimatedDurationMs = 0L,
                        trackDurationMs = fromTrack.coerceAtLeast(measured),
                        durationProvenance = DurationProvenance.MEASURED_LOCAL,
                    )
                }
                fromTrack > 0L -> {
                    estimatedSum += fromTrack
                    ev.copy(
                        measuredDurationMs = 0L,
                        estimatedDurationMs = fromTrack,
                        trackDurationMs = fromTrack,
                        durationProvenance = DurationProvenance.ESTIMATED_TRACK_METADATA,
                    )
                }
                else -> {
                    unknownCount++
                    estimatedSum += FALLBACK_ESTIMATED_TRACK_MS
                    ev.copy(
                        measuredDurationMs = 0L,
                        estimatedDurationMs = FALLBACK_ESTIMATED_TRACK_MS,
                        trackDurationMs = 0L,
                        durationProvenance = DurationProvenance.ESTIMATED_FALLBACK_AVG,
                    )
                }
            }
        }

        return ResolutionOutput(
            events = resolved,
            totalDurationMs = measuredSum + estimatedSum,
            measuredDurationMs = measuredSum,
            estimatedDurationMs = estimatedSum,
            unknownDurationEventCount = unknownCount,
        )
    }

    private fun sanitizeDuration(rawMs: Long): Long =
        if (rawMs in 1L..MAX_SANE_TRACK_MS) rawMs else 0L
}
