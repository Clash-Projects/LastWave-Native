package com.lastwave.app.data.wrapped

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/**
 * Half-open annual listening period [startInclusiveMs, effectiveEndExclusiveMs)
 * anchored to [zoneId] and capped at snapshot generation time.
 */
@Serializable
data class WrappedListeningPeriod(
    val year: Int,
    val timezoneId: String,
    val startInclusiveMs: Long,
    val nominalEndExclusiveMs: Long,
    val effectiveEndExclusiveMs: Long,
    val generatedAtMs: Long,
) {
    val zoneId: ZoneId
        get() = runCatching { ZoneId.of(timezoneId) }.getOrElse { ZoneId.systemDefault() }

    val isPartialYear: Boolean
        get() = effectiveEndExclusiveMs < nominalEndExclusiveMs

    val startInclusiveEpochSec: Long
        get() = Math.floorDiv(startInclusiveMs, 1_000L)

    val effectiveEndExclusiveEpochSec: Long
        get() = (effectiveEndExclusiveMs + 999L) / 1_000L

    fun contains(timestampMs: Long): Boolean =
        timestampMs >= startInclusiveMs && timestampMs < effectiveEndExclusiveMs

    companion object {
        const val DEFAULT_WRAPPED_YEAR = 2026

        fun forYear(
            year: Int = DEFAULT_WRAPPED_YEAR,
            zoneId: ZoneId = ZoneId.systemDefault(),
            nowMs: Long = System.currentTimeMillis(),
        ): WrappedListeningPeriod {
            val startZdt = ZonedDateTime.of(year, 1, 1, 0, 0, 0, 0, zoneId)
            val endZdt = ZonedDateTime.of(year + 1, 1, 1, 0, 0, 0, 0, zoneId)
            val startMs = startZdt.toInstant().toEpochMilli()
            val nominalEndMs = endZdt.toInstant().toEpochMilli()
            val cappedEndMs = nowMs.coerceIn(startMs, nominalEndMs)
            return WrappedListeningPeriod(
                year = year,
                timezoneId = zoneId.id,
                startInclusiveMs = startMs,
                nominalEndExclusiveMs = nominalEndMs,
                effectiveEndExclusiveMs = cappedEndMs,
                generatedAtMs = nowMs,
            )
        }

        fun formatUtcIso(epochMs: Long): String = Instant.ofEpochMilli(epochMs).toString()
    }
}
