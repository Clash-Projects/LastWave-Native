package com.lastwave.app.data.wrapped

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.floor
import kotlin.random.Random

/**
 * Pure, deterministic aggregator producing a single immutable [WrappedSnapshot]
 * from normalized, deduplicated, duration-resolved annual listening events.
 */
object WrappedListeningAggregator {

    val TOP_SONG_CAPTIONS: List<String> = listOf(
        "You and this song had better chemistry than you had with her. The difference? She left. This track stayed.",
        "You gave this song more attention than most people in your life. Judging by the results, it was a wise investment.",
        "At this point, it's no longer your favourite song. It's an emotionally dependent relationship with an audio file.",
        "You memorised every second of this song, yet somehow forgot what you walked into the room for.",
        "If loyalty earned royalties, this artist would owe you a considerable amount of money.",
        "We analysed your listening history. We were looking for patterns, not unresolved feelings. Nevertheless, we found both.",
        "Most people move on. You pressed repeat.",
        "Commitment issues? Apparently, they don't apply to music.",
        "You had millions of songs to choose from. Free will is clearly overrated.",
        "We considered recommending something new. Your listening history advised against it.",
    )

    fun pickTopSongCaption(random: Random = Random.Default): String =
        TOP_SONG_CAPTIONS[random.nextInt(TOP_SONG_CAPTIONS.size)]

    fun aggregate(
        period: WrappedListeningPeriod,
        rawCountsBySource: Map<WrappedSourceId, Int>,
        duplicatesRemoved: Int,
        resolvedEvents: List<CanonicalWrappedEvent>,
        sourceCoverage: List<WrappedSourceCoverage>,
        genreResult: WrappedGenreResult,
        accountSignature: String = "",
        localDataRevision: String = "",
        topSongCaption: String = pickTopSongCaption(),
    ): WrappedSnapshot {
        val eligible = resolvedEvents.filter { it.qualifiedPlay && period.contains(it.listenedAtMillis) }
        val zone = period.zoneId

        var totalDurationMs = 0L
        var measuredDurationMs = 0L
        var estimatedDurationMs = 0L
        var unknownDurationEventCount = 0

        data class TrackAccum(
            val canonicalKey: String,
            val artistKey: String,
            val title: String,
            val artist: String,
            var album: String,
            var playCount: Int = 0,
            var totalDurationMs: Long = 0L,
            var artworkUrl: String? = null,
            var recordingMbid: String? = null,
            var videoId: String? = null,
            var earliestListenedYear: Int? = null,
            var trackDurationMs: Long = 0L,
        )

        data class ArtistAccum(
            val canonicalKey: String,
            val name: String,
            var playCount: Int = 0,
            var totalDurationMs: Long = 0L,
            var mbid: String? = null,
        )

        val tracksMap = LinkedHashMap<String, TrackAccum>(eligible.size / 2 + 16)
        val artistsMap = LinkedHashMap<String, ArtistAccum>(eligible.size / 4 + 16)
        val activeDates = HashSet<LocalDate>(366)
        val hourlyCounts = IntArray(24)
        val monthCounts = IntArray(13) // 1..12

        for (ev in eligible) {
            val durMs = ev.resolvedDurationMs.coerceAtLeast(0L)
            totalDurationMs += durMs
            when (ev.durationProvenance) {
                DurationProvenance.MEASURED_LOCAL -> measuredDurationMs += ev.measuredDurationMs.coerceAtLeast(0L)
                DurationProvenance.ESTIMATED_TRACK_METADATA -> estimatedDurationMs += ev.estimatedDurationMs.coerceAtLeast(0L)
                DurationProvenance.ESTIMATED_FALLBACK_AVG -> {
                    estimatedDurationMs += ev.estimatedDurationMs.coerceAtLeast(0L)
                    unknownDurationEventCount++
                }
                DurationProvenance.UNKNOWN -> unknownDurationEventCount++
            }

            val artistKey = ev.canonicalArtistKey.ifBlank { ev.primaryArtist.lowercase(Locale.ROOT) }
            val trackAcc = tracksMap.getOrPut(ev.canonicalTrackKey) {
                TrackAccum(
                    canonicalKey = ev.canonicalTrackKey,
                    artistKey = artistKey,
                    title = ev.title,
                    artist = ev.artist,
                    album = ev.album,
                    artworkUrl = ev.artworkUrl,
                    recordingMbid = ev.recordingMbid,
                    videoId = ev.videoId,
                )
            }
            trackAcc.playCount++
            trackAcc.totalDurationMs += durMs
            trackAcc.trackDurationMs = maxOf(trackAcc.trackDurationMs, ev.trackDurationMs)
            if (trackAcc.album.isBlank() && ev.album.isNotBlank()) trackAcc.album = ev.album
            if (trackAcc.artworkUrl.isNullOrBlank() && !ev.artworkUrl.isNullOrBlank()) trackAcc.artworkUrl = ev.artworkUrl
            if (trackAcc.recordingMbid == null && ev.recordingMbid != null) trackAcc.recordingMbid = ev.recordingMbid
            if (trackAcc.videoId == null && ev.videoId != null) trackAcc.videoId = ev.videoId

            if (artistKey.isNotBlank()) {
                val artistAcc = artistsMap.getOrPut(artistKey) {
                    ArtistAccum(
                        canonicalKey = artistKey,
                        name = ev.primaryArtist.ifBlank { ev.artist },
                        mbid = ev.artistMbid,
                    )
                }
                artistAcc.playCount++
                artistAcc.totalDurationMs += durMs
                if (artistAcc.mbid == null && ev.artistMbid != null) artistAcc.mbid = ev.artistMbid
            }

            val zdt = Instant.ofEpochMilli(ev.listenedAtMillis).atZone(zone)
            if (trackAcc.earliestListenedYear == null || zdt.year < trackAcc.earliestListenedYear!!) {
                trackAcc.earliestListenedYear = zdt.year
            }
            activeDates += zdt.toLocalDate()
            hourlyCounts[zdt.hour]++
            monthCounts[zdt.monthValue]++
        }

        val topTrackRankByArtist = HashMap<String, Int>(artistsMap.size)
        val rankedTracks = tracksMap.values
            .sortedWith(
                compareByDescending<TrackAccum> { it.playCount }
                    .thenByDescending { it.totalDurationMs }
                    .thenBy { it.canonicalKey },
            )
            .mapIndexed { idx, acc ->
                topTrackRankByArtist.putIfAbsent(acc.artistKey, idx + 1)
                WrappedRankedTrack(
                    rank = idx + 1,
                    canonicalTrackKey = acc.canonicalKey,
                    title = acc.title,
                    artist = acc.artist,
                    album = acc.album,
                    playCount = acc.playCount,
                    totalDurationMs = acc.totalDurationMs,
                    artworkUrl = acc.artworkUrl,
                    recordingMbid = acc.recordingMbid,
                    videoId = acc.videoId,
                    earliestListenedYear = acc.earliestListenedYear,
                    trackDurationMs = acc.trackDurationMs,
                )
            }

        val totalDurDouble = totalDurationMs.toDouble()
        val rankedArtists = artistsMap.values
            .sortedWith(
                compareByDescending<ArtistAccum> { it.playCount }
                    .thenByDescending { it.totalDurationMs }
                    .thenBy { it.canonicalKey },
            )
            .mapIndexed { idx, acc ->
                val share = if (totalDurDouble > 0.0) {
                    ((acc.totalDurationMs.toDouble() / totalDurDouble) * 100.0).coerceIn(0.0, 100.0)
                } else {
                    0.0
                }
                WrappedRankedArtist(
                    rank = idx + 1,
                    canonicalArtistKey = acc.canonicalKey,
                    name = acc.name,
                    playCount = acc.playCount,
                    totalDurationMs = acc.totalDurationMs,
                    sharePercent = share,
                    mbid = acc.mbid,
                    topTrackRank = topTrackRankByArtist[acc.canonicalKey],
                )
            }

        val totalMinutes = if (totalDurationMs <= 0L) 0 else ((totalDurationMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        val equivalentDays = totalDurationMs.toDouble() / 86_400_000.0
        val daysEquivText = formatDurationImmersionLine(totalDurationMs, totalMinutes, equivalentDays)

        val longestStreak = computeLongestStreak(activeDates)
        val habits = if (eligible.isNotEmpty()) {
            val peakHour = hourlyCounts.indices.maxWithOrNull(
                compareBy<Int> { hourlyCounts[it] }.thenByDescending { it },
            ) ?: 0
            val peakMonthNum = (1..12).maxWithOrNull(
                compareBy<Int> { monthCounts[it] }.thenByDescending { it },
            ) ?: 1
            val monthName = Month.of(peakMonthNum).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            WrappedHabitsSummary(
                peakHour24 = peakHour,
                peakHourLabel = formatHour12(peakHour),
                headline = dynamicHabitsHeadline(peakHour),
                activeMonth = monthName,
                longestStreakDays = longestStreak,
                longestStreakLabel = if (longestStreak == 1) "1 day" else "$longestStreak days",
                hourlyCounts = hourlyCounts.toList(),
            )
        } else null

        val top5Tracks = rankedTracks.take(5)
        val top5Artists = rankedArtists.take(5)
        val audit = WrappedAuditReport(
            year = period.year,
            timezoneId = period.timezoneId,
            periodStartIso = WrappedListeningPeriod.formatUtcIso(period.startInclusiveMs),
            periodEndCutoffIso = WrappedListeningPeriod.formatUtcIso(period.effectiveEndExclusiveMs),
            rawLocalCount = rawCountsBySource[WrappedSourceId.LOCAL] ?: 0,
            rawLastFmCount = rawCountsBySource[WrappedSourceId.LASTFM] ?: 0,
            rawListenBrainzCount = rawCountsBySource[WrappedSourceId.LISTENBRAINZ] ?: 0,
            rawLibreFmCount = rawCountsBySource[WrappedSourceId.LIBREFM] ?: 0,
            duplicatesRemovedCount = duplicatesRemoved,
            finalCanonicalEventCount = resolvedEvents.size,
            finalQualifyingPlayCount = eligible.size,
            totalListeningDurationMs = totalDurationMs,
            measuredDurationMs = measuredDurationMs,
            estimatedDurationMs = estimatedDurationMs,
            unknownDurationEventCount = unknownDurationEventCount,
            uniqueTracks = rankedTracks.size,
            uniqueArtists = rankedArtists.size,
            activeDays = activeDates.size,
            peakHour24 = habits?.peakHour24 ?: 0,
            peakMonth = habits?.activeMonth ?: "—",
            longestStreakDays = longestStreak,
            topGenre = genreResult.topGenre,
            genreEventCoverage = genreResult.weightedEventCoverage,
            artworkResolvedTracks = top5Tracks.count { !it.artworkUrl.isNullOrBlank() },
            artworkTotalTracks = top5Tracks.size,
            portraitResolvedArtists = top5Artists.count { !it.portraitUrl.isNullOrBlank() },
            portraitTotalArtists = top5Artists.size,
            sourceCoverage = sourceCoverage,
        )

        return WrappedSnapshot(
            period = period,
            totalQualifyingPlays = eligible.size,
            totalListeningDurationMs = totalDurationMs,
            measuredDurationMs = measuredDurationMs,
            estimatedDurationMs = estimatedDurationMs,
            unknownDurationEventCount = unknownDurationEventCount,
            totalMinutes = totalMinutes,
            equivalentDays = equivalentDays,
            daysEquivText = daysEquivText,
            uniqueTracks = rankedTracks.size,
            uniqueArtists = rankedArtists.size,
            activeDays = activeDates.size,
            topTracks = rankedTracks,
            topArtists = rankedArtists,
            habits = habits,
            genre = genreResult,
            sourceCoverage = sourceCoverage,
            audit = audit,
            accountSignature = accountSignature,
            localDataRevision = localDataRevision,
            topSongCaption = topSongCaption,
        )
    }

    fun computeLongestStreak(activeDates: Set<LocalDate>): Int {
        if (activeDates.isEmpty()) return 0
        val sorted = activeDates.sorted()
        var best = 1
        var run = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                run++
                if (run > best) best = run
            } else {
                run = 1
            }
        }
        return best
    }

    fun formatHour12(hour24: Int): String {
        val h = ((hour24 % 24) + 24) % 24
        return when (h) {
            0 -> "12 AM"
            in 1..11 -> "$h AM"
            12 -> "12 PM"
            else -> "${h - 12} PM"
        }
    }

    fun dynamicHabitsHeadline(peakHour24: Int): String {
        val h = ((peakHour24 % 24) + 24) % 24
        return when (h) {
            in 5..11 -> "Morning light moves your queue."
            in 12..16 -> "Afternoons carry your brightest rotation."
            in 17..20 -> "Evenings set the pace for your year."
            else -> "Your music lives after dark."
        }
    }

    fun formatDurationImmersionLine(durationMs: Long, totalMinutes: Int, equivalentDays: Double): String {
        if (durationMs <= 0L || totalMinutes <= 0) return "YOUR YEAR IN SOUND STARTS HERE."
        if (durationMs < 3_600_000L) {
            val unit = if (totalMinutes == 1) "MINUTE" else "MINUTES"
            return "$totalMinutes $unit IMMERSED IN SOUND."
        }
        if (durationMs < 86_400_000L) {
            val hours = ((durationMs + 1_800_000L) / 3_600_000L).toInt().coerceAtLeast(1)
            val unit = if (hours == 1) "HOUR" else "HOURS"
            return "$hours $unit IMMERSED IN SOUND."
        }
        val wholeDays = floor(equivalentDays).toInt().coerceAtLeast(1)
        val unit = if (wholeDays == 1) "DAY" else "DAYS"
        return "OVER $wholeDays $unit IMMERSED IN SOUND."
    }

    fun toMusicAgeInputs(tracks: List<WrappedRankedTrack>): List<MusicAgeTrackInput> =
        tracks.map { track ->
            MusicAgeTrackInput(
                canonicalTrackKey = track.canonicalTrackKey,
                title = track.title,
                artist = track.artist,
                album = track.album,
                recordingMbid = track.recordingMbid,
                playCount = track.playCount,
                totalDurationMs = track.totalDurationMs,
                earliestListenedYear = track.earliestListenedYear,
                videoId = track.videoId,
            )
        }
}
