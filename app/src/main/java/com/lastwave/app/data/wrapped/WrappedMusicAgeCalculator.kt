package com.lastwave.app.data.wrapped

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class MusicAgeTrackInput(
    val canonicalTrackKey: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val recordingMbid: String? = null,
    val playCount: Int,
    val totalDurationMs: Long,
    val earliestListenedYear: Int? = null,
    val metadata: WrappedTrackReleaseMetadata? = null,
    val videoId: String? = null,
    val albumBrowseId: String? = null,
)

data class MusicAgeCalculationOutput(
    val result: WrappedMusicAgeResult,
    val eligibleUniqueTracks: Int,
    val resolvedTrackCount: Int,
    val unresolvedTrackCount: Int,
    val weightedCoverage: Double,
    val postCapCoverage: Double,
    val uniqueTrackCoverage: Double,
    val qualifyingPlayCoverage: Double,
    val listeningDurationCoverage: Double,
    val highConfidenceCoverage: Double,
    val fullEligibilityRejectedReason: String? = null,
    val topTracksResolvedCount: Int = 0,
)

/**
 * Pure, deterministic Music Age engine operating on the canonical annual track population.
 * Normalizes listening influence (duration/plays/tracks), applies iterative water-filling
 * anti-dominance capping, scores rolling 5-year musical eras, and falls back to overall
 * distributed taste when no single 5-year window concentrates at least 35% of influence.
 */
object WrappedMusicAgeCalculator {

    private data class EraWindowScore(
        val start: Int,
        val end: Int,
        val score: Double,
        val distinctTracks: Int,
        val weightedYearSum: Double,
    ) {
        val midpoint: Double get() = (start + end) / 2.0
    }

    fun calculate(
        wrappedYear: Int,
        eligibleTracks: List<MusicAgeTrackInput>,
        minResolvedUniqueTracks: Int = WrappedMusicAgeConfig.MIN_RESOLVED_UNIQUE_TRACKS,
        minResolvedQualifyingPlays: Int = WrappedMusicAgeConfig.MIN_RESOLVED_QUALIFYING_PLAYS,
        minWeightedCoverage: Double = WrappedMusicAgeConfig.MIN_WEIGHTED_COVERAGE,
        maxSingleTrackInfluence: Double = WrappedMusicAgeConfig.MAX_SINGLE_TRACK_INFLUENCE,
        minDominantEraConcentration: Double = WrappedMusicAgeConfig.MIN_DOMINANT_ERA_CONCENTRATION,
        rollingWindowYears: Int = WrappedMusicAgeConfig.ROLLING_ERA_WINDOW_YEARS,
        formativeReferenceAge: Int = WrappedMusicAgeConfig.FORMATIVE_REFERENCE_AGE,
        minDisplayedAge: Int = WrappedMusicAgeConfig.MIN_DISPLAYED_AGE,
        maxDisplayedAge: Int = WrappedMusicAgeConfig.MAX_DISPLAYED_AGE,
    ): MusicAgeCalculationOutput {
        val eligible = eligibleTracks
            .filter { it.playCount > 0 || it.totalDurationMs > 0L }
            .sortedBy { it.canonicalTrackKey }

        val totalPlays = eligible.sumOf { it.playCount.coerceAtLeast(0) }
        val totalDurationMs = eligible.sumOf { it.totalDurationMs.coerceAtLeast(0L) }

        if (eligible.isEmpty() || eligible.size < minResolvedUniqueTracks || totalPlays < minResolvedQualifyingPlays) {
            val res = WrappedMusicAgeResult.InsufficientListeningHistory(
                wrappedYear = wrappedYear,
                eligibleUniqueTracks = eligible.size,
                eligibleQualifyingPlays = totalPlays,
                minRequiredUniqueTracks = minResolvedUniqueTracks,
                minRequiredQualifyingPlays = minResolvedQualifyingPlays,
            )
            return MusicAgeCalculationOutput(
                result = res,
                eligibleUniqueTracks = eligible.size,
                resolvedTrackCount = 0,
                unresolvedTrackCount = eligible.size,
                weightedCoverage = 0.0,
                postCapCoverage = 0.0,
                uniqueTrackCoverage = 0.0,
                qualifyingPlayCoverage = 0.0,
                listeningDurationCoverage = 0.0,
                highConfidenceCoverage = 0.0,
            )
        }

        val preCapWeights = computeTrackInfluenceWeights(eligible)
        val postCapEligibleWeights = applyInfluenceCap(preCapWeights, maxSingleTrackInfluence)

        val resolvedIndices = ArrayList<Int>(eligible.size)
        var resolvedPlays = 0
        var resolvedDurationMs = 0L
        var weightedCoverage = 0.0
        var postCapCoverage = 0.0

        for (i in eligible.indices) {
            val track = eligible[i]
            if (isTrackResolvedForMusicAge(track, wrappedYear)) {
                resolvedIndices += i
                resolvedPlays += track.playCount.coerceAtLeast(0)
                resolvedDurationMs += track.totalDurationMs.coerceAtLeast(0L)
                weightedCoverage += preCapWeights[i]
                postCapCoverage += postCapEligibleWeights[i]
            }
        }

        val resolvedCount = resolvedIndices.size
        val uniqueTrackCoverage = resolvedCount.toDouble() / eligible.size.toDouble()
        val qualifyingPlayCoverage = if (totalPlays > 0) resolvedPlays.toDouble() / totalPlays.toDouble() else 0.0
        val listeningDurationCoverage = if (totalDurationMs > 0L) resolvedDurationMs.toDouble() / totalDurationMs.toDouble() else 0.0

        if (resolvedCount < minResolvedUniqueTracks ||
            resolvedPlays < minResolvedQualifyingPlays ||
            weightedCoverage + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON < minWeightedCoverage
        ) {
            val res = WrappedMusicAgeResult.InsufficientReleaseYearMetadata(
                wrappedYear = wrappedYear,
                eligibleUniqueTracks = eligible.size,
                eligibleQualifyingPlays = totalPlays,
                resolvedUniqueTracks = resolvedCount,
                resolvedQualifyingPlays = resolvedPlays,
                weightedCoverage = weightedCoverage.coerceIn(0.0, 1.0),
                postCapCoverage = postCapCoverage.coerceIn(0.0, 1.0),
                uniqueTrackCoverage = uniqueTrackCoverage.coerceIn(0.0, 1.0),
                qualifyingPlayCoverage = qualifyingPlayCoverage.coerceIn(0.0, 1.0),
                listeningDurationCoverage = listeningDurationCoverage.coerceIn(0.0, 1.0),
                highConfidenceCoverage = 0.0,
                minRequiredUniqueTracks = minResolvedUniqueTracks,
                minRequiredQualifyingPlays = minResolvedQualifyingPlays,
                minRequiredWeightedCoverage = minWeightedCoverage,
            )
            return MusicAgeCalculationOutput(
                result = res,
                eligibleUniqueTracks = eligible.size,
                resolvedTrackCount = resolvedCount,
                unresolvedTrackCount = eligible.size - resolvedCount,
                weightedCoverage = weightedCoverage.coerceIn(0.0, 1.0),
                postCapCoverage = postCapCoverage.coerceIn(0.0, 1.0),
                uniqueTrackCoverage = uniqueTrackCoverage.coerceIn(0.0, 1.0),
                qualifyingPlayCoverage = qualifyingPlayCoverage.coerceIn(0.0, 1.0),
                listeningDurationCoverage = listeningDurationCoverage.coerceIn(0.0, 1.0),
                highConfidenceCoverage = 0.0,
            )
        }

        // Normalize resolved subset post-cap weights to 1.0 and re-apply cap to prevent single-track dominance after filtering.
        val resolvedRawPostCap = DoubleArray(resolvedCount) { k -> postCapEligibleWeights[resolvedIndices[k]] }
        val resolvedNorm = normalizePositiveWeights(resolvedRawPostCap)
        val finalizedResolvedWeights = applyInfluenceCap(resolvedNorm, maxSingleTrackInfluence)

        val yearWeights = HashMap<Int, Double>()
        val yearTrackCounts = HashMap<Int, Int>()
        var highConfWeightSum = 0.0
        var overallWeightedYearSum = 0.0
        var minYear = Int.MAX_VALUE
        var maxYear = Int.MIN_VALUE

        for (k in resolvedIndices.indices) {
            val track = eligible[resolvedIndices[k]]
            val meta = track.metadata!!
            val year = meta.releaseYear!!
            val w = finalizedResolvedWeights[k]
            yearWeights[year] = (yearWeights[year] ?: 0.0) + w
            yearTrackCounts[year] = (yearTrackCounts[year] ?: 0) + 1
            overallWeightedYearSum += w * year.toDouble()
            if (meta.confidence == ReleaseYearConfidence.HIGH) {
                highConfWeightSum += w
            }
            if (year < minYear) minYear = year
            if (year > maxYear) maxYear = year
        }

        val overallRepYear = overallWeightedYearSum
        val span = rollingWindowYears.coerceAtLeast(1)
        val latestAllowedStart = wrappedYear - (span - 1)
        val minWindowStart = minOf(minYear, latestAllowedStart)
        val maxWindowStart = minOf(maxYear, latestAllowedStart).coerceAtLeast(minWindowStart)

        val windows = ArrayList<EraWindowScore>((maxWindowStart - minWindowStart) + 1)
        for (start in minWindowStart..maxWindowStart) {
            val end = start + span - 1
            var score = 0.0
            var distinctTracks = 0
            var yearWeightedSum = 0.0
            for (y in start..end) {
                val yw = yearWeights[y] ?: continue
                score += yw
                distinctTracks += yearTrackCounts[y] ?: 0
                yearWeightedSum += yw * y.toDouble()
            }
            if (distinctTracks > 0 || start == minWindowStart) {
                windows += EraWindowScore(
                    start = start,
                    end = end,
                    score = score,
                    distinctTracks = distinctTracks,
                    weightedYearSum = yearWeightedSum,
                )
            }
        }

        val bestWindow = windows.maxWithOrNull { a, b ->
            val eps = WrappedMusicAgeConfig.FLOAT_TIE_EPSILON
            val scoreCmp = when {
                a.score > b.score + eps -> 1
                b.score > a.score + eps -> -1
                else -> 0
            }
            if (scoreCmp != 0) return@maxWithOrNull scoreCmp
            if (a.distinctTracks != b.distinctTracks) return@maxWithOrNull a.distinctTracks.compareTo(b.distinctTracks)
            val distA = abs(a.midpoint - overallRepYear)
            val distB = abs(b.midpoint - overallRepYear)
            val midCmp = when {
                distA + eps < distB -> 1
                distB + eps < distA -> -1
                else -> 0
            }
            if (midCmp != 0) return@maxWithOrNull midCmp
            a.start.compareTo(b.start)
        } ?: EraWindowScore(minWindowStart, minWindowStart + span - 1, 0.0, 0, 0.0)

        val method = if (bestWindow.score + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= minDominantEraConcentration) {
            MusicAgeCalculationMethod.DOMINANT_ERA
        } else {
            MusicAgeCalculationMethod.DISTRIBUTED_TASTE
        }

        val representativeYear = if (method == MusicAgeCalculationMethod.DOMINANT_ERA && bestWindow.score > 0.0) {
            bestWindow.weightedYearSum / bestWindow.score
        } else {
            overallRepYear
        }

        val rawAge = wrappedYear.toDouble() - representativeYear + formativeReferenceAge.toDouble()
        val roundedAge = rawAge.roundToInt()
        val displayedAge = roundedAge.coerceIn(minDisplayedAge, maxDisplayedAge)
        val isClamped = displayedAge != roundedAge

        val highConfCov = highConfWeightSum.coerceIn(0.0, 1.0)
        val eraConc = bestWindow.score.coerceIn(0.0, 1.0)
        val normWeightedCov = weightedCoverage.coerceIn(0.0, 1.0)

        val confidence = when {
            method == MusicAgeCalculationMethod.DOMINANT_ERA &&
                normWeightedCov + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.HIGH_CONF_MIN_COVERAGE &&
                highConfCov + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.HIGH_CONF_MIN_HIGH_METADATA &&
                eraConc + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.HIGH_CONF_MIN_ERA_CONCENTRATION ->
                MusicAgeConfidence.HIGH

            method == MusicAgeCalculationMethod.DOMINANT_ERA &&
                normWeightedCov + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.MEDIUM_CONF_MIN_COVERAGE &&
                highConfCov + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.MEDIUM_CONF_MIN_HIGH_METADATA &&
                eraConc + WrappedMusicAgeConfig.FLOAT_TIE_EPSILON >= WrappedMusicAgeConfig.MEDIUM_CONF_MIN_ERA_CONCENTRATION ->
                MusicAgeConfidence.MEDIUM

            else -> MusicAgeConfidence.LOW
        }

        val result = WrappedMusicAgeResult.Available(
            displayedMusicAge = displayedAge,
            rawMusicAge = rawAge,
            isClamped = isClamped,
            wrappedYear = wrappedYear,
            formativeReferenceAge = formativeReferenceAge,
            representativeReleaseYear = representativeYear,
            dominantEraStart = bestWindow.start,
            dominantEraEnd = bestWindow.end,
            dominantEraConcentration = eraConc,
            calculationMethod = method,
            weightedCoverage = normWeightedCov,
            postCapCoverage = postCapCoverage.coerceIn(0.0, 1.0),
            uniqueTrackCoverage = uniqueTrackCoverage.coerceIn(0.0, 1.0),
            qualifyingPlayCoverage = qualifyingPlayCoverage.coerceIn(0.0, 1.0),
            listeningDurationCoverage = listeningDurationCoverage.coerceIn(0.0, 1.0),
            highConfidenceCoverage = highConfCov,
            resolvedUniqueTracks = resolvedCount,
            resolvedQualifyingPlays = resolvedPlays,
            confidence = confidence,
            resultTier = MusicAgeResultTier.FULL_ANALYSIS,
            metadataProvenance = summarizeProvenance(resolvedIndices.map { eligible[it] }),
        )

        return MusicAgeCalculationOutput(
            result = result,
            eligibleUniqueTracks = eligible.size,
            resolvedTrackCount = resolvedCount,
            unresolvedTrackCount = eligible.size - resolvedCount,
            weightedCoverage = normWeightedCov,
            postCapCoverage = postCapCoverage.coerceIn(0.0, 1.0),
            uniqueTrackCoverage = uniqueTrackCoverage.coerceIn(0.0, 1.0),
            qualifyingPlayCoverage = qualifyingPlayCoverage.coerceIn(0.0, 1.0),
            listeningDurationCoverage = listeningDurationCoverage.coerceIn(0.0, 1.0),
            highConfidenceCoverage = highConfCov,
            topTracksResolvedCount = countTopTracksResolved(eligible, wrappedYear),
        )
    }

    /**
     * Preserves Phase 5C full analysis when eligible, falling back sequentially to Top 25 (>=5),
     * Top 10 (>=3), and any credible annual track metadata (>=1) before returning unavailable.
     */
    fun calculateWithFallbacks(
        wrappedYear: Int,
        eligibleTracks: List<MusicAgeTrackInput>,
    ): MusicAgeCalculationOutput {
        val full = calculate(wrappedYear, eligibleTracks)
        if (full.result is WrappedMusicAgeResult.Available) return full

        val rejectionReason = when (val res = full.result) {
            is WrappedMusicAgeResult.InsufficientListeningHistory ->
                "InsufficientListeningHistory(tracks=${res.eligibleUniqueTracks}/${res.minRequiredUniqueTracks}, plays=${res.eligibleQualifyingPlays}/${res.minRequiredQualifyingPlays})"
            is WrappedMusicAgeResult.InsufficientReleaseYearMetadata ->
                "InsufficientReleaseYearMetadata(tracks=${res.resolvedUniqueTracks}/${res.minRequiredUniqueTracks}, plays=${res.resolvedQualifyingPlays}/${res.minRequiredQualifyingPlays}, cov=${"%.2f".format(res.weightedCoverage)}/${res.minRequiredWeightedCoverage})"
            is WrappedMusicAgeResult.Available -> null
        }

        val activeTracks = eligibleTracks.filter { it.playCount > 0 || it.totalDurationMs > 0L }
        if (activeTracks.isEmpty()) {
            return full.copy(fullEligibilityRejectedReason = rejectionReason, topTracksResolvedCount = 0)
        }

        val ranked = activeTracks.sortedWith(
            compareByDescending<MusicAgeTrackInput> { it.playCount }
                .thenByDescending { it.totalDurationMs }
                .thenBy { it.canonicalTrackKey },
        )
        val top25 = ranked.take(WrappedMusicAgeConfig.FALLBACK_TOP_25_LIMIT)
        val top25Dated = top25.filter { isTrackResolvedForMusicAge(it, wrappedYear) }
        val top10Dated = ranked.take(WrappedMusicAgeConfig.FALLBACK_TOP_10_LIMIT)
            .filter { isTrackResolvedForMusicAge(it, wrappedYear) }
        val allDated = ranked.filter { isTrackResolvedForMusicAge(it, wrappedYear) }

        return when {
            top25Dated.size >= WrappedMusicAgeConfig.FALLBACK_TOP_25_MIN_TRACKS -> buildFallbackOutput(
                wrappedYear = wrappedYear,
                allTracks = ranked,
                subsetDated = top25Dated,
                tier = MusicAgeResultTier.TOP_TRACKS_ESTIMATE,
                top25ResolvedCount = top25Dated.size,
                rejectionReason = rejectionReason,
            )
            top10Dated.size >= WrappedMusicAgeConfig.FALLBACK_TOP_10_MIN_TRACKS -> buildFallbackOutput(
                wrappedYear = wrappedYear,
                allTracks = ranked,
                subsetDated = top10Dated,
                tier = MusicAgeResultTier.LIMITED_DATA_ESTIMATE,
                top25ResolvedCount = top25Dated.size,
                rejectionReason = rejectionReason,
            )
            allDated.size >= WrappedMusicAgeConfig.FALLBACK_LIMITED_MIN_TRACKS -> buildFallbackOutput(
                wrappedYear = wrappedYear,
                allTracks = ranked,
                subsetDated = allDated,
                tier = MusicAgeResultTier.LIMITED_DATA_ESTIMATE,
                top25ResolvedCount = top25Dated.size,
                rejectionReason = rejectionReason,
            )
            else -> full.copy(
                fullEligibilityRejectedReason = rejectionReason,
                topTracksResolvedCount = top25Dated.size,
            )
        }
    }

    private fun buildFallbackOutput(
        wrappedYear: Int,
        allTracks: List<MusicAgeTrackInput>,
        subsetDated: List<MusicAgeTrackInput>,
        tier: MusicAgeResultTier,
        top25ResolvedCount: Int,
        rejectionReason: String?,
    ): MusicAgeCalculationOutput {
        val totalPlays = allTracks.sumOf { it.playCount.coerceAtLeast(0) }
        val totalDur = allTracks.sumOf { it.totalDurationMs.coerceAtLeast(0L) }
        val fullWeights = computeTrackInfluenceWeights(allTracks)
        val postCapWeights = applyInfluenceCap(fullWeights)
        val indexByKey = allTracks.mapIndexed { idx, t -> t.canonicalTrackKey to idx }.toMap()

        var weightedYearSum = 0.0
        var weightSum = 0.0
        var subsetPlays = 0
        var subsetDur = 0L
        var annualWeightedCov = 0.0
        var annualPostCapCov = 0.0
        var highConfWeightSum = 0.0
        val yearWeights = HashMap<Int, Double>()
        var minYear = Int.MAX_VALUE
        var maxYear = Int.MIN_VALUE

        for (track in subsetDated) {
            val year = track.metadata!!.releaseYear!!
            val w = sqrt(max(track.playCount, 1).toDouble())
            weightedYearSum += year.toDouble() * w
            weightSum += w
            yearWeights[year] = (yearWeights[year] ?: 0.0) + w
            if (track.metadata.confidence == ReleaseYearConfidence.HIGH) {
                highConfWeightSum += w
            }
            if (year < minYear) minYear = year
            if (year > maxYear) maxYear = year
            subsetPlays += track.playCount.coerceAtLeast(0)
            subsetDur += track.totalDurationMs.coerceAtLeast(0L)
            indexByKey[track.canonicalTrackKey]?.let { idx ->
                annualWeightedCov += fullWeights[idx]
                annualPostCapCov += postCapWeights[idx]
            }
        }

        val repYear = (weightedYearSum / weightSum.coerceAtLeast(WrappedMusicAgeConfig.FLOAT_TIE_EPSILON))
        val rawAge = wrappedYear.toDouble() - repYear + WrappedMusicAgeConfig.FORMATIVE_REFERENCE_AGE.toDouble()
        val roundedAge = rawAge.roundToInt()
        val displayedAge = roundedAge.coerceIn(WrappedMusicAgeConfig.MIN_DISPLAYED_AGE, WrappedMusicAgeConfig.MAX_DISPLAYED_AGE)
        val highConfCov = (highConfWeightSum / weightSum.coerceAtLeast(WrappedMusicAgeConfig.FLOAT_TIE_EPSILON)).coerceIn(0.0, 1.0)

        val uniqueCov = (subsetDated.size.toDouble() / allTracks.size.toDouble()).coerceIn(0.0, 1.0)
        val playCov = if (totalPlays > 0) (subsetPlays.toDouble() / totalPlays.toDouble()).coerceIn(0.0, 1.0) else 0.0
        val durCov = if (totalDur > 0L) (subsetDur.toDouble() / totalDur.toDouble()).coerceIn(0.0, 1.0) else 0.0

        val repYearRounded = repYear.roundToInt().coerceIn(minYear, minOf(maxYear, wrappedYear))
        val eraStart = (repYearRounded - 2).coerceAtLeast(WrappedMusicAgeConfig.MIN_VALID_RELEASE_YEAR)
        val eraEnd = (eraStart + WrappedMusicAgeConfig.ROLLING_ERA_WINDOW_YEARS - 1).coerceAtMost(wrappedYear)
        var eraScore = 0.0
        for (y in eraStart..eraEnd) {
            eraScore += (yearWeights[y] ?: 0.0) / weightSum.coerceAtLeast(WrappedMusicAgeConfig.FLOAT_TIE_EPSILON)
        }

        val confidence = when {
            tier == MusicAgeResultTier.TOP_TRACKS_ESTIMATE &&
                subsetDated.size >= WrappedMusicAgeConfig.FALLBACK_TOP_25_MIN_TRACKS &&
                highConfCov >= 0.50 -> MusicAgeConfidence.MEDIUM
            else -> MusicAgeConfidence.LOW
        }

        val res = WrappedMusicAgeResult.Available(
            displayedMusicAge = displayedAge,
            rawMusicAge = rawAge,
            isClamped = displayedAge != roundedAge,
            wrappedYear = wrappedYear,
            formativeReferenceAge = WrappedMusicAgeConfig.FORMATIVE_REFERENCE_AGE,
            representativeReleaseYear = repYear,
            dominantEraStart = eraStart,
            dominantEraEnd = eraEnd,
            dominantEraConcentration = eraScore.coerceIn(0.0, 1.0),
            calculationMethod = MusicAgeCalculationMethod.DISTRIBUTED_TASTE,
            weightedCoverage = annualWeightedCov.coerceIn(0.0, 1.0),
            postCapCoverage = annualPostCapCov.coerceIn(0.0, 1.0),
            uniqueTrackCoverage = uniqueCov,
            qualifyingPlayCoverage = playCov,
            listeningDurationCoverage = durCov,
            highConfidenceCoverage = highConfCov,
            resolvedUniqueTracks = subsetDated.size,
            resolvedQualifyingPlays = subsetPlays,
            confidence = confidence,
            resultTier = tier,
            metadataProvenance = summarizeProvenance(subsetDated),
        )

        return MusicAgeCalculationOutput(
            result = res,
            eligibleUniqueTracks = allTracks.size,
            resolvedTrackCount = subsetDated.size,
            unresolvedTrackCount = (allTracks.size - subsetDated.size).coerceAtLeast(0),
            weightedCoverage = res.weightedCoverage,
            postCapCoverage = res.postCapCoverage,
            uniqueTrackCoverage = uniqueCov,
            qualifyingPlayCoverage = playCov,
            listeningDurationCoverage = durCov,
            highConfidenceCoverage = highConfCov,
            fullEligibilityRejectedReason = rejectionReason,
            topTracksResolvedCount = top25ResolvedCount,
        )
    }

    private fun isTrackResolvedForMusicAge(track: MusicAgeTrackInput, wrappedYear: Int): Boolean {
        val meta = track.metadata ?: return false
        val year = meta.releaseYear ?: return false
        return meta.isEligibleForMusicAge &&
            year in WrappedMusicAgeConfig.MIN_VALID_RELEASE_YEAR..wrappedYear &&
            (track.earliestListenedYear == null || year <= track.earliestListenedYear)
    }

    private fun countTopTracksResolved(tracks: List<MusicAgeTrackInput>, wrappedYear: Int): Int =
        tracks.sortedWith(
            compareByDescending<MusicAgeTrackInput> { it.playCount }
                .thenByDescending { it.totalDurationMs }
                .thenBy { it.canonicalTrackKey },
        ).take(WrappedMusicAgeConfig.FALLBACK_TOP_25_LIMIT)
            .count { isTrackResolvedForMusicAge(it, wrappedYear) }

    private fun summarizeProvenance(tracks: List<MusicAgeTrackInput>): String =
        tracks.mapNotNull { it.metadata?.source?.name }
            .distinct()
            .sorted()
            .joinToString(",")

    /**
     * Computes pre-cap influence weights (50% duration / 30% plays / 20% unique tracks),
     * redistributing zero-denominator component weights across valid components.
     */
    fun computeTrackInfluenceWeights(tracks: List<MusicAgeTrackInput>): DoubleArray {
        val n = tracks.size
        if (n == 0) return DoubleArray(0)
        val totalDur = tracks.sumOf { it.totalDurationMs.coerceAtLeast(0L) }.toDouble()
        val totalPlays = tracks.sumOf { it.playCount.coerceAtLeast(0) }.toDouble()

        val rawDurW = if (totalDur > 0.0) WrappedMusicAgeConfig.DURATION_WEIGHT else 0.0
        val rawPlayW = if (totalPlays > 0.0) WrappedMusicAgeConfig.PLAY_COUNT_WEIGHT else 0.0
        val rawUniqueW = WrappedMusicAgeConfig.UNIQUE_TRACK_WEIGHT
        val activeSum = (rawDurW + rawPlayW + rawUniqueW).coerceAtLeast(WrappedMusicAgeConfig.FLOAT_TIE_EPSILON)

        val wDur = rawDurW / activeSum
        val wPlay = rawPlayW / activeSum
        val wUnique = rawUniqueW / activeSum
        val uComponent = 1.0 / n.toDouble()

        val out = DoubleArray(n) { i ->
            val dComponent = if (totalDur > 0.0) tracks[i].totalDurationMs.coerceAtLeast(0L).toDouble() / totalDur else 0.0
            val pComponent = if (totalPlays > 0.0) tracks[i].playCount.coerceAtLeast(0).toDouble() / totalPlays else 0.0
            wDur * dComponent + wPlay * pComponent + wUnique * uComponent
        }
        return normalizePositiveWeights(out)
    }

    /**
     * Iterative water-filling influence cap preventing any track from exceeding [maxInfluence]
     * while guaranteeing final normalized weights sum to 1.0.
     */
    fun applyInfluenceCap(
        weights: DoubleArray,
        maxInfluence: Double = WrappedMusicAgeConfig.MAX_SINGLE_TRACK_INFLUENCE,
        epsilon: Double = WrappedMusicAgeConfig.FLOAT_TIE_EPSILON,
    ): DoubleArray {
        val n = weights.size
        if (n == 0) return DoubleArray(0)
        val cap = max(maxInfluence, 0.0)
        if (cap <= 0.0 || n.toDouble() * cap <= 1.0 + epsilon) {
            return DoubleArray(n) { 1.0 / n.toDouble() }
        }

        val w = normalizePositiveWeights(weights)
        val capped = BooleanArray(n)
        var cappedCount = 0

        repeat(n + 1) {
            var newCaps = false
            for (i in 0 until n) {
                if (!capped[i] && w[i] > cap + epsilon) {
                    capped[i] = true
                    w[i] = cap
                    cappedCount++
                    newCaps = true
                }
            }
            if (!newCaps) return@repeat
            val remainingTarget = (1.0 - cappedCount.toDouble() * cap).coerceAtLeast(0.0)
            var uncappedSum = 0.0
            var uncappedCount = 0
            for (i in 0 until n) {
                if (!capped[i]) {
                    uncappedSum += w[i]
                    uncappedCount++
                }
            }
            if (uncappedCount == 0) return@repeat
            if (uncappedSum <= epsilon) {
                val share = remainingTarget / uncappedCount.toDouble()
                for (i in 0 until n) if (!capped[i]) w[i] = share
            } else {
                val factor = remainingTarget / uncappedSum
                for (i in 0 until n) if (!capped[i]) w[i] *= factor
            }
        }
        return w
    }

    private fun normalizePositiveWeights(weights: DoubleArray): DoubleArray {
        if (weights.isEmpty()) return DoubleArray(0)
        val out = DoubleArray(weights.size) { weights[it].takeIf { v -> v.isFinite() && v > 0.0 } ?: 0.0 }
        val sum = out.sum()
        if (sum <= 0.0) {
            val uniform = 1.0 / out.size.toDouble()
            for (i in out.indices) out[i] = uniform
            return out
        }
        for (i in out.indices) out[i] /= sum
        return out
    }
}
