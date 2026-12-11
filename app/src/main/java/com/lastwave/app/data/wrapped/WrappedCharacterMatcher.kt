package com.lastwave.app.data.wrapped

import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class CharacterMatchEvaluation(
    val result: WrappedCharacterMatchResult,
    val audit: WrappedCharacterAudit,
)

/**
 * Pure, deterministic 3-stage live-action character matching engine:
 * Stage A: Music Age filtering with tolerance expansion or genre+behaviour fallback.
 * Stage B: Hierarchical genre, mood-era, session intensity, time-of-day & repetition/diversity scoring
 *          with proportional weight redistribution for unavailable features.
 * Stage C: Deterministic ranking with seeded diversity tie-breaking within a tight score margin.
 */
object WrappedCharacterMatcher {

    const val MATCHER_ALGORITHM_VERSION = 1

    private const val WEIGHT_GENRE = 0.40
    private const val WEIGHT_MOOD = 0.25
    private const val WEIGHT_SESSION = 0.15
    private const val WEIGHT_TIME_OF_DAY = 0.10
    private const val WEIGHT_BEHAVIOUR = 0.10

    // Related genre family clusters so distinct regional/subgenre labels relate without flattening all genres.
    private val relatedGenreFamilies: List<Map<String, Double>> = listOf(
        mapOf("indian pop" to 1.0, "indipop" to 0.92, "bollywood" to 0.88, "hindi pop" to 0.92, "sufi" to 0.65, "pop" to 0.45),
        mapOf("pop" to 1.0, "indie pop" to 0.72, "synth-pop" to 0.70, "k-pop" to 0.78, "j-pop" to 0.75, "r&b" to 0.50),
        mapOf("rock" to 1.0, "classic rock" to 0.85, "hard rock" to 0.82, "alternative rock" to 0.82, "indie rock" to 0.78, "punk" to 0.68, "metal" to 0.60, "blues" to 0.55),
        mapOf("indie" to 1.0, "indie rock" to 0.82, "indie pop" to 0.82, "alternative" to 0.78, "folk" to 0.62, "lo-fi" to 0.60),
        mapOf("electronic" to 1.0, "synthwave" to 0.85, "synth-pop" to 0.80, "techno" to 0.88, "house" to 0.88, "ambient" to 0.65),
        mapOf("hip-hop" to 1.0, "rap" to 0.96, "r&b" to 0.65, "soul" to 0.55, "latin" to 0.48),
        mapOf("jazz" to 1.0, "blues" to 0.72, "soul" to 0.72, "classical" to 0.58, "lo-fi" to 0.55),
        mapOf("classical" to 1.0, "soundtrack" to 0.82, "ambient" to 0.65, "jazz" to 0.55),
        mapOf("folk" to 1.0, "country" to 0.75, "indie" to 0.62, "blues" to 0.58),
    )

    private val genreAliasMap = mapOf(
        "hip hop" to "hip-hop",
        "rap" to "hip-hop",
        "rnb" to "r&b",
        "indipop" to "indian pop",
        "hindi pop" to "indian pop",
        "bollywood pop" to "bollywood",
        "alt rock" to "alternative rock",
        "edm" to "electronic",
        "electronica" to "electronic",
        "synthpop" to "synth-pop",
        "kpop" to "k-pop",
        "jpop" to "j-pop",
        "lofi" to "lo-fi",
    )

    fun normalizeGenreToken(raw: String): String {
        val clean = raw.trim().lowercase(Locale.ROOT)
        return genreAliasMap[clean] ?: clean
    }

    fun genreSimilarity(userGenreRaw: String, characterGenres: Map<String, Double>): Double {
        if (characterGenres.isEmpty()) return 0.0
        val userGenre = normalizeGenreToken(userGenreRaw)
        if (userGenre.isBlank()) return 0.0
        var best = 0.0
        for ((rawCand, affinity) in characterGenres) {
            val cand = normalizeGenreToken(rawCand)
            if (cand == userGenre) {
                best = max(best, affinity.coerceIn(0.0, 1.0))
                continue
            }
            for (family in relatedGenreFamilies) {
                val wUser = family[userGenre] ?: continue
                val wCand = family[cand] ?: continue
                best = max(best, (min(wUser, wCand) * 0.85 * affinity).coerceIn(0.0, 1.0))
            }
        }
        return best
    }

    fun match(
        snapshot: WrappedSnapshot,
        catalogLoad: ValidatedCatalogLoad,
    ): CharacterMatchEvaluation {
        val startNs = System.nanoTime()
        val characters = catalogLoad.validatedCharacters
        val ageAvail = snapshot.musicAgeResult as? WrappedMusicAgeResult.Available
        val targetAge = ageAvail?.displayedMusicAge
        val ageConf = ageAvail?.confidence ?: MusicAgeConfidence.UNAVAILABLE

        if (characters.isEmpty()) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            return CharacterMatchEvaluation(
                result = WrappedCharacterMatchResult(
                    character = null,
                    matchingMethod = CharacterMatchingMethod.UNAVAILABLE,
                    confidence = CharacterMatchConfidence.UNAVAILABLE,
                    catalogVersion = catalogLoad.catalogVersion,
                    matcherAlgorithmVersion = MATCHER_ALGORITHM_VERSION,
                ),
                audit = WrappedCharacterAudit(
                    totalCatalogueEntries = catalogLoad.totalEntries,
                    validatedCatalogueEntries = 0,
                    excludedMissingAge = catalogLoad.excludedMissingAgeCount,
                    musicAgeInput = targetAge,
                    musicAgeConfidence = ageConf,
                    matchingMethod = CharacterMatchingMethod.UNAVAILABLE,
                    matchingDurationMs = elapsedMs,
                ),
            )
        }

        // Feature signals derived strictly from available snapshot statistics.
        val userGenre = snapshot.genre.topGenre?.takeIf(String::isNotBlank)
        val hasGenre = userGenre != null

        val hourly = snapshot.habits?.hourlyCounts.orEmpty()
        val totalHourly = hourly.sum()
        val nightShare = if (totalHourly > 0) {
            val nightHours = listOf(21, 22, 23, 0, 1, 2, 3)
            nightHours.sumOf { h -> hourly.getOrElse(h) { 0 } }.toDouble() / totalHourly.toDouble()
        } else null

        val hasSession = snapshot.activeDays > 0 && snapshot.totalMinutes > 0
        val sessionIntensity = if (hasSession) {
            ((snapshot.totalMinutes.toDouble() / snapshot.activeDays.toDouble()) / 120.0).coerceIn(0.0, 1.0)
        } else null

        val topPlayShare = if (snapshot.totalQualifyingPlays > 0 && snapshot.topTracks.isNotEmpty()) {
            (snapshot.topTracks.first().playCount.toDouble() / snapshot.totalQualifyingPlays.toDouble())
                .div(0.20)
                .coerceIn(0.0, 1.0)
        } else null
        val diversityRatio = if (snapshot.uniqueTracks > 0) {
            (snapshot.uniqueArtists.toDouble() / snapshot.uniqueTracks.toDouble()).coerceIn(0.0, 1.0)
        } else null
        val hasBehaviour = topPlayShare != null || diversityRatio != null

        val eraCalmIndex = if (hasGenre || targetAge != null) {
            val eraComponent = targetAge?.let { ((it - 19).toDouble() / 80.0).coerceIn(0.0, 1.0) } ?: 0.5
            eraComponent
        } else null
        val hasMood = eraCalmIndex != null

        val availableFeatures = mutableListOf<String>()
        val rawWeights = LinkedHashMap<String, Double>()
        if (hasGenre) {
            availableFeatures += "genre"
            rawWeights["genre"] = WEIGHT_GENRE
        }
        if (hasMood) {
            availableFeatures += "mood"
            rawWeights["mood"] = WEIGHT_MOOD
        }
        if (hasSession) {
            availableFeatures += "session"
            rawWeights["session"] = WEIGHT_SESSION
        }
        if (nightShare != null) {
            availableFeatures += "time_of_day"
            rawWeights["time_of_day"] = WEIGHT_TIME_OF_DAY
        }
        if (hasBehaviour) {
            availableFeatures += "behaviour"
            rawWeights["behaviour"] = WEIGHT_BEHAVIOUR
        }

        val weightSum = rawWeights.values.sum().coerceAtLeast(1e-9)
        val normWeights = rawWeights.mapValues { it.value / weightSum }

        // Stage A: Candidate selection by Music Age tolerance expansion or fallback.
        val credibleAgePool = characters.filter { it.age.isCredible }
        val matchingMethod: CharacterMatchingMethod
        var ageToleranceUsed = 0
        var initialCandidateCount = 0
        var expandedCandidateCount = 0

        val candidates: List<WrappedCharacterProfile> = if (targetAge != null && credibleAgePool.isNotEmpty()) {
            matchingMethod = CharacterMatchingMethod.MUSIC_AGE_AND_AFFINITY
            val baseTol = when {
                ageAvail.isEstimate || ageConf == MusicAgeConfidence.LOW -> 6
                ageConf == MusicAgeConfidence.MEDIUM -> 5
                else -> 3
            }
            val tolerances = listOf(baseTol, max(baseTol, 5), max(baseTol + 2, 8)).distinct().sorted()
            val minPool = min(4, credibleAgePool.size)
            val initialMatches = credibleAgePool.filter { it.age.distanceTo(targetAge) <= tolerances.first() }
            initialCandidateCount = initialMatches.size

            var chosen = initialMatches
            ageToleranceUsed = tolerances.first()
            if (chosen.size < minPool) {
                for (tol in tolerances.drop(1)) {
                    val widened = credibleAgePool.filter { it.age.distanceTo(targetAge) <= tol }
                    ageToleranceUsed = tol
                    if (widened.size >= minPool || widened.size > chosen.size) {
                        chosen = widened
                    }
                    if (chosen.size >= minPool) break
                }
            }
            if (chosen.isEmpty()) {
                val minDist = credibleAgePool.minOf { it.age.distanceTo(targetAge) }
                ageToleranceUsed = minDist
                chosen = credibleAgePool.filter { it.age.distanceTo(targetAge) <= minDist + 3 }
                    .ifEmpty { credibleAgePool }
            }
            expandedCandidateCount = chosen.size
            chosen
        } else {
            matchingMethod = CharacterMatchingMethod.GENRE_BEHAVIOUR_FALLBACK
            initialCandidateCount = characters.size
            expandedCandidateCount = characters.size
            characters
        }

        // Stage B + C: Affinity + Age + Confidence scoring & deterministic tie-breaking.
        val seedKey = buildString {
            append(snapshot.period.year).append('|')
            append(snapshot.totalQualifyingPlays).append('|')
            append(snapshot.uniqueTracks).append('|')
            append(snapshot.topTracks.firstOrNull()?.canonicalTrackKey.orEmpty()).append('|')
            append(userGenre.orEmpty())
        }

        data class ScoredCandidate(
            val profile: WrappedCharacterProfile,
            val contribution: WrappedCharacterScoreContribution,
            val seedTie: String,
        )

        val scored = candidates.map { char ->
            val genreScore = if (userGenre != null) genreSimilarity(userGenre, char.genreAffinities) else 0.0
            val moodScore = if (eraCalmIndex != null) {
                val charClassicTilt = if (char.age.isCredible) {
                    val mid = (((char.age.min ?: 30) + (char.age.max ?: 30)) / 2.0 - 19.0) / 80.0
                    mid.coerceIn(0.0, 1.0)
                } else 0.5
                (1.0 - abs(eraCalmIndex - charClassicTilt)).coerceIn(0.0, 1.0)
            } else 0.0
            val sessionScore = if (sessionIntensity != null) {
                (1.0 - abs(sessionIntensity - char.behaviourAffinities.intensity)).coerceIn(0.0, 1.0)
            } else 0.0
            val timeScore = if (nightShare != null) {
                (1.0 - abs((nightShare * 1.8).coerceIn(0.0, 1.0) - char.behaviourAffinities.nightActivity)).coerceIn(0.0, 1.0)
            } else 0.0
            val behaviourScore = if (hasBehaviour) {
                val repScore = topPlayShare?.let { 1.0 - abs(it - char.behaviourAffinities.repetition) }
                val divScore = diversityRatio?.let { 1.0 - abs(it - char.behaviourAffinities.diversity) }
                listOfNotNull(repScore, divScore).average().coerceIn(0.0, 1.0)
            } else 0.0

            val weightedMusical =
                (normWeights["genre"] ?: 0.0) * genreScore +
                    (normWeights["mood"] ?: 0.0) * moodScore +
                    (normWeights["session"] ?: 0.0) * sessionScore +
                    (normWeights["time_of_day"] ?: 0.0) * timeScore +
                    (normWeights["behaviour"] ?: 0.0) * behaviourScore

            val ageProximityScore = if (targetAge != null && char.age.isCredible) {
                val dist = char.age.distanceTo(targetAge)
                (1.0 - (dist.toDouble() / 20.0)).coerceIn(0.0, 1.0)
            } else 0.5

            val confBonus = when {
                char.age.confidence == CharacterAgeConfidence.CANONICAL && char.provenance.wikidataId != null -> 1.0
                char.provenance.wikidataId != null || char.age.confidence == CharacterAgeConfidence.ESTIMATED -> 0.75
                else -> 0.45
            }

            val finalScore = if (matchingMethod == CharacterMatchingMethod.MUSIC_AGE_AND_AFFINITY) {
                0.75 * weightedMusical + 0.20 * ageProximityScore + 0.05 * confBonus
            } else {
                0.90 * weightedMusical + 0.10 * confBonus
            }

            ScoredCandidate(
                profile = char,
                contribution = WrappedCharacterScoreContribution(
                    genreScore = genreScore,
                    moodScore = moodScore,
                    sessionScore = sessionScore,
                    timeOfDayScore = timeScore,
                    behaviourScore = behaviourScore,
                    ageProximityScore = ageProximityScore,
                    confidenceBonus = confBonus,
                    finalScore = finalScore,
                ),
                seedTie = sha256Hex("$seedKey|${char.id}"),
            )
        }.sortedWith(
            compareByDescending<ScoredCandidate> { it.contribution.finalScore }
                .thenBy { it.seedTie }
                .thenBy { it.profile.id },
        )

        val topScore = scored.first().contribution.finalScore
        // Spread closely tied top matches deterministically via seeded hash so similar users aren't pinned to 1 character.
        val nearTopBand = scored.filter { topScore - it.contribution.finalScore <= 0.015 }
        val winner = nearTopBand.minWithOrNull(
            compareBy<ScoredCandidate> { it.seedTie }.thenBy { it.profile.id },
        ) ?: scored.first()

        val matchConf = when {
            matchingMethod == CharacterMatchingMethod.GENRE_BEHAVIOUR_FALLBACK -> CharacterMatchConfidence.LOW
            ageConf == MusicAgeConfidence.HIGH && hasGenre && ageToleranceUsed <= 5 -> CharacterMatchConfidence.HIGH
            hasGenre || targetAge != null -> CharacterMatchConfidence.MEDIUM
            else -> CharacterMatchConfidence.LOW
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        val result = WrappedCharacterMatchResult(
            character = winner.profile,
            matchingMethod = matchingMethod,
            confidence = matchConf,
            catalogVersion = catalogLoad.catalogVersion,
            matcherAlgorithmVersion = MATCHER_ALGORITHM_VERSION,
            scoreContribution = winner.contribution,
            ageFilterToleranceUsed = ageToleranceUsed,
        )
        val audit = WrappedCharacterAudit(
            totalCatalogueEntries = catalogLoad.totalEntries,
            validatedCatalogueEntries = characters.size,
            excludedMissingAge = catalogLoad.excludedMissingAgeCount,
            musicAgeInput = targetAge,
            musicAgeConfidence = ageConf,
            ageFilterTolerance = ageToleranceUsed,
            initialCandidateCount = initialCandidateCount,
            expandedCandidateCount = expandedCandidateCount,
            availableFeatures = availableFeatures,
            redistributedWeights = normWeights,
            topCandidateScores = scored.take(3).map {
                "${it.profile.id}:${"%.3f".format(Locale.US, it.contribution.finalScore)}"
            },
            selectedCharacterId = winner.profile.id,
            selectedCharacterName = winner.profile.name,
            matchingMethod = matchingMethod,
            genreAffinityContribution = (normWeights["genre"] ?: 0.0) * winner.contribution.genreScore,
            matchingDurationMs = elapsedMs,
        )
        return CharacterMatchEvaluation(result = result, audit = audit)
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
